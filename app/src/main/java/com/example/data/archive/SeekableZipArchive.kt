package com.example.data.archive

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

/**
 * Ultra-fast random-access ZIP/CBZ reader over a [SeekableByteChannel] (typically backed by a
 * ParcelFileDescriptor FileChannel). Reads only the End-of-Central-Directory and Central Directory
 * headers, then seeks directly to individual page entries with ZERO temp file copying.
 */
class SeekableZipArchive(private val channel: SeekableByteChannel) : Closeable {

    data class ZipEntryMeta(
        val name: String,
        val method: Int,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long
    )

    private val entriesMap: Map<String, ZipEntryMeta>
    val entries: List<ZipEntryMeta>

    init {
        val parsed = readCentralDirectory()
        entries = parsed
        entriesMap = parsed.associateBy { it.name }
    }

    fun getEntryBytes(entryName: String): ByteArray {
        val meta = entriesMap[entryName]
            ?: throw IOException("ZIP entry not found: $entryName")
        synchronized(channel) {
            return readEntryData(meta)
        }
    }

    /**
     * Reads at most [maxBytes] of the uncompressed entry payload without inflating the whole file.
     * Ideal for fast JPEG/PNG/WebP header dimension scanning.
     */
    fun getEntryPrefixBytes(entryName: String, maxBytes: Int): ByteArray {
        val meta = entriesMap[entryName] ?: return ByteArray(0)
        if (maxBytes <= 0) return ByteArray(0)
        synchronized(channel) {
            val localHeader = ByteBuffer.wrap(readExact(meta.localHeaderOffset, 30)).order(ByteOrder.LITTLE_ENDIAN)
            if (localHeader.getInt(0) != LOCAL_FILE_HEADER_SIGNATURE) return ByteArray(0)
            val nameLen = localHeader.getShort(26).toInt() and 0xFFFF
            val extraLen = localHeader.getShort(28).toInt() and 0xFFFF
            val dataOffset = meta.localHeaderOffset + 30L + nameLen + extraLen

            val compLimit = meta.compressedSize.coerceAtLeast(0L)
            if (compLimit == 0L) return ByteArray(0)

            return when (meta.method) {
                METHOD_STORED -> {
                    val toRead = minOf(compLimit, maxBytes.toLong()).toInt()
                    readExact(dataOffset, toRead)
                }
                METHOD_DEFLATED -> {
                    val compToRead = minOf(compLimit, maxOf(maxBytes, 32 * 1024).toLong()).toInt()
                    val compressed = readExact(dataOffset, compToRead)
                    val inflater = Inflater(true)
                    try {
                        inflater.setInput(compressed)
                        val out = ByteArray(maxBytes)
                        var filled = 0
                        while (filled < maxBytes && !inflater.finished()) {
                            val count = inflater.inflate(out, filled, maxBytes - filled)
                            if (count > 0) {
                                filled += count
                            } else if (inflater.needsInput() || inflater.needsDictionary()) {
                                break
                            }
                        }
                        if (filled == out.size) out else out.copyOf(filled)
                    } finally {
                        inflater.end()
                    }
                }
                else -> ByteArray(0)
            }
        }
    }

    private fun readCentralDirectory(): List<ZipEntryMeta> {
        val fileSize = channel.size()
        if (fileSize < 22L) throw IOException("Invalid ZIP archive (too small)")

        // Search backwards in the last 65,557 bytes for EOCD signature 0x06054b50
        val maxCommentSearch = minOf(fileSize, 65557L).toInt()
        val tailOffset = fileSize - maxCommentSearch
        val tailBytes = readExact(tailOffset, maxCommentSearch)
        val tailBuf = ByteBuffer.wrap(tailBytes).order(ByteOrder.LITTLE_ENDIAN)

        var eocdPos = -1
        for (i in maxCommentSearch - 22 downTo 0) {
            if (tailBuf.getInt(i) == EOCD_SIGNATURE) {
                eocdPos = i
                break
            }
        }
        if (eocdPos < 0) throw IOException("ZIP End-of-Central-Directory not found")

        var cdSize = tailBuf.getInt(eocdPos + 12).toLong() and 0xFFFFFFFFL
        var cdOffset = tailBuf.getInt(eocdPos + 16).toLong() and 0xFFFFFFFFL

        // Handle ZIP64 EOCD Locator if present right before EOCD
        if (eocdPos >= 20 && tailBuf.getInt(eocdPos - 20) == ZIP64_LOCATOR_SIGNATURE) {
            val zip64EocdOffset = tailBuf.getLong(eocdPos - 12)
            if (zip64EocdOffset in 0L until fileSize - 56L) {
                val z64 = ByteBuffer.wrap(readExact(zip64EocdOffset, 56)).order(ByteOrder.LITTLE_ENDIAN)
                if (z64.getInt(0) == ZIP64_EOCD_SIGNATURE) {
                    cdSize = z64.getLong(40)
                    cdOffset = z64.getLong(48)
                }
            }
        }

        if (cdOffset < 0L || cdSize < 0L || cdOffset + cdSize > fileSize) {
            throw IOException("Corrupt ZIP Central Directory bounds")
        }

        val cdBytes = readExact(cdOffset, cdSize.toInt())
        val cdBuf = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)

        val result = ArrayList<ZipEntryMeta>(64)
        var pos = 0
        while (pos + 46 <= cdBytes.size) {
            if (cdBuf.getInt(pos) != CD_FILE_HEADER_SIGNATURE) break

            val method = cdBuf.getShort(pos + 10).toInt() and 0xFFFF
            var compressedSize = cdBuf.getInt(pos + 20).toLong() and 0xFFFFFFFFL
            var uncompressedSize = cdBuf.getInt(pos + 24).toLong() and 0xFFFFFFFFL
            val nameLen = cdBuf.getShort(pos + 28).toInt() and 0xFFFF
            val extraLen = cdBuf.getShort(pos + 30).toInt() and 0xFFFF
            val commentLen = cdBuf.getShort(pos + 32).toInt() and 0xFFFF
            var localHeaderOffset = cdBuf.getInt(pos + 42).toLong() and 0xFFFFFFFFL

            val nameStart = pos + 46
            val extraStart = nameStart + nameLen
            val nextPos = extraStart + extraLen + commentLen
            if (nextPos > cdBytes.size) break

            val name = String(cdBytes, nameStart, nameLen, StandardCharsets.UTF_8)

            // Parse ZIP64 extended extra field if any 32-bit field overflowed to 0xFFFFFFFF
            if (extraLen > 0 && (uncompressedSize == 0xFFFFFFFFL || compressedSize == 0xFFFFFFFFL || localHeaderOffset == 0xFFFFFFFFL)) {
                var ep = extraStart
                val extraEnd = extraStart + extraLen
                while (ep + 4 <= extraEnd) {
                    val headerId = cdBuf.getShort(ep).toInt() and 0xFFFF
                    val dataSize = cdBuf.getShort(ep + 2).toInt() and 0xFFFF
                    ep += 4
                    if (headerId == 0x0001 && ep + dataSize <= extraEnd) {
                        var cursor = ep
                        if (uncompressedSize == 0xFFFFFFFFL && cursor + 8 <= ep + dataSize) {
                            uncompressedSize = cdBuf.getLong(cursor)
                            cursor += 8
                        }
                        if (compressedSize == 0xFFFFFFFFL && cursor + 8 <= ep + dataSize) {
                            compressedSize = cdBuf.getLong(cursor)
                            cursor += 8
                        }
                        if (localHeaderOffset == 0xFFFFFFFFL && cursor + 8 <= ep + dataSize) {
                            localHeaderOffset = cdBuf.getLong(cursor)
                        }
                        break
                    }
                    ep += dataSize
                }
            }

            result.add(
                ZipEntryMeta(
                    name = name,
                    method = method,
                    compressedSize = compressedSize,
                    uncompressedSize = uncompressedSize,
                    localHeaderOffset = localHeaderOffset
                )
            )
            pos = nextPos
        }
        return result
    }

    private fun readEntryData(meta: ZipEntryMeta): ByteArray {
        val localHeader = ByteBuffer.wrap(readExact(meta.localHeaderOffset, 30)).order(ByteOrder.LITTLE_ENDIAN)
        if (localHeader.getInt(0) != LOCAL_FILE_HEADER_SIGNATURE) {
            throw IOException("Invalid ZIP local file header for ${meta.name}")
        }
        val nameLen = localHeader.getShort(26).toInt() and 0xFFFF
        val extraLen = localHeader.getShort(28).toInt() and 0xFFFF
        val dataOffset = meta.localHeaderOffset + 30L + nameLen + extraLen

        val compLen = meta.compressedSize.toInt()
        if (compLen <= 0 && meta.uncompressedSize <= 0L) return ByteArray(0)
        val compressed = readExact(dataOffset, compLen)

        return when (meta.method) {
            METHOD_STORED -> compressed
            METHOD_DEFLATED -> inflateRaw(compressed, meta.uncompressedSize.toInt().coerceAtLeast(1024))
            else -> throw IOException("Unsupported ZIP compression method ${meta.method} in ${meta.name}")
        }
    }

    private fun inflateRaw(compressed: ByteArray, estimatedSize: Int): ByteArray {
        val inflater = Inflater(true) // nowrap = true for raw DEFLATE
        try {
            inflater.setInput(compressed)
            if (estimatedSize in 1..(24 * 1024 * 1024)) {
                val direct = ByteArray(estimatedSize)
                var total = 0
                while (!inflater.finished() && total < direct.size) {
                    val count = inflater.inflate(direct, total, direct.size - total)
                    if (count > 0) {
                        total += count
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break
                    }
                }
                if (inflater.finished() || inflater.needsInput() || inflater.needsDictionary()) {
                    return if (total == direct.size) direct else direct.copyOf(total)
                }
                // Rare case where ZIP header understated uncompressed size: drain remainder
                val overflow = ByteArrayOutputStream(estimatedSize + 64 * 1024)
                overflow.write(direct, 0, total)
                val scratch = ByteArray(16 * 1024)
                while (!inflater.finished()) {
                    val count = inflater.inflate(scratch)
                    if (count > 0) {
                        overflow.write(scratch, 0, count)
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break
                    }
                }
                return overflow.toByteArray()
            }

            val output = ByteArrayOutputStream(estimatedSize.coerceIn(1024, 8 * 1024 * 1024))
            val buffer = ByteArray(16 * 1024)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count > 0) {
                    output.write(buffer, 0, count)
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    break
                }
            }
            return output.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun readExact(position: Long, length: Int): ByteArray {
        if (length <= 0) return ByteArray(0)
        val buf = ByteBuffer.allocate(length)
        channel.position(position)
        while (buf.hasRemaining()) {
            val read = channel.read(buf)
            if (read < 0) throw IOException("Unexpected EOF reading ZIP at $position")
        }
        return buf.array()
    }

    override fun close() {
        runCatching { channel.close() }
    }

    companion object {
        private const val EOCD_SIGNATURE = 0x06054b50
        private const val ZIP64_LOCATOR_SIGNATURE = 0x07064b50
        private const val ZIP64_EOCD_SIGNATURE = 0x06064b50
        private const val CD_FILE_HEADER_SIGNATURE = 0x02014b50
        private const val LOCAL_FILE_HEADER_SIGNATURE = 0x04034b50
        private const val METHOD_STORED = 0
        private const val METHOD_DEFLATED = 8
    }
}
