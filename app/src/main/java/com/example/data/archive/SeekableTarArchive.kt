package com.example.data.archive

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.charset.StandardCharsets

/**
 * Zero-dependency random-access TAR/CBT reader over a [SeekableByteChannel].
 * Indexes 512-byte POSIX/USTAR/GNU headers once, then seeks directly to any entry on demand.
 */
class SeekableTarArchive(private val channel: SeekableByteChannel) : Closeable {

    data class TarEntryMeta(
        val name: String,
        val dataOffset: Long,
        val size: Long
    )

    val entries: List<TarEntryMeta>
    private val entriesMap: Map<String, TarEntryMeta>

    init {
        val parsed = indexEntries()
        entries = parsed
        entriesMap = parsed.associateBy { it.name }
    }

    fun getEntryBytes(entryName: String): ByteArray {
        val meta = entriesMap[entryName] ?: throw IOException("TAR entry not found: $entryName")
        synchronized(channel) {
            val len = meta.size.toInt()
            if (len <= 0) return ByteArray(0)
            val buf = ByteBuffer.allocate(len)
            channel.position(meta.dataOffset)
            while (buf.hasRemaining()) {
                val read = channel.read(buf)
                if (read < 0) throw IOException("Unexpected EOF in TAR entry $entryName")
            }
            return buf.array()
        }
    }

    fun getEntryPrefixBytes(entryName: String, maxBytes: Int): ByteArray {
        val meta = entriesMap[entryName] ?: return ByteArray(0)
        val len = minOf(meta.size, maxBytes.toLong()).toInt()
        if (len <= 0) return ByteArray(0)
        synchronized(channel) {
            val buf = ByteBuffer.allocate(len)
            channel.position(meta.dataOffset)
            while (buf.hasRemaining()) {
                val read = channel.read(buf)
                if (read < 0) break
            }
            val pos = buf.position()
            return if (pos == len) buf.array() else buf.array().copyOf(pos)
        }
    }

    private fun indexEntries(): List<TarEntryMeta> {
        val fileSize = channel.size()
        val result = ArrayList<TarEntryMeta>(64)
        val header = ByteArray(512)
        val headerBuf = ByteBuffer.wrap(header)
        var offset = 0L
        var pendingLongName: String? = null

        while (offset + 512L <= fileSize) {
            headerBuf.clear()
            channel.position(offset)
            var totalRead = 0
            while (totalRead < 512) {
                val r = channel.read(headerBuf)
                if (r < 0) break
                totalRead += r
            }
            if (totalRead < 512 || header.all { it == 0.toByte() }) break

            val rawName = readNullTerminated(header, 0, 100)
            val sizeStr = readNullTerminated(header, 124, 12).trim()
            val entrySize = parseOctalOrBase256(header, 124, 12, sizeStr)
            val typeFlag = header[156].toInt().toChar()
            val prefix = readNullTerminated(header, 345, 155)

            val dataOffset = offset + 512L
            val paddedSize = ((entrySize + 511L) / 512L) * 512L

            if (typeFlag == 'L') {
                // GNU long filename block
                if (entrySize in 1L..65536L && dataOffset + entrySize <= fileSize) {
                    val longBuf = ByteBuffer.allocate(entrySize.toInt())
                    channel.position(dataOffset)
                    while (longBuf.hasRemaining() && channel.read(longBuf) >= 0) {
                        // read full
                    }
                    pendingLongName = String(longBuf.array(), StandardCharsets.UTF_8)
                        .trimEnd('\u0000')
                }
            } else {
                val fullName = pendingLongName ?: if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
                pendingLongName = null
                if ((typeFlag == '0' || typeFlag == '\u0000') && entrySize > 0L && fullName.isNotBlank()) {
                    result.add(TarEntryMeta(name = fullName, dataOffset = dataOffset, size = entrySize))
                }
            }

            offset = dataOffset + paddedSize
        }
        return result
    }

    private fun readNullTerminated(data: ByteArray, start: Int, maxLen: Int): String {
        var end = start
        val limit = (start + maxLen).coerceAtMost(data.size)
        while (end < limit && data[end] != 0.toByte()) end++
        return String(data, start, end - start, StandardCharsets.UTF_8)
    }

    private fun parseOctalOrBase256(data: ByteArray, start: Int, len: Int, fallback: String): Long {
        if (data[start].toInt() and 0x80 != 0) {
            var value = 0L
            for (i in 1 until len) {
                value = (value shl 8) or (data[start + i].toLong() and 0xFFL)
            }
            return value
        }
        return fallback.toLongOrNull(8) ?: 0L
    }

    override fun close() {
        runCatching { channel.close() }
    }
}
