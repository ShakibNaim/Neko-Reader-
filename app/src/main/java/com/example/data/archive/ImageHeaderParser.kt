package com.example.data.archive

/**
 * Lightweight zero-bitmap header parser for PNG, WebP, GIF, and JPEG dimensions.
 * Reads only a small prefix byte array so comic page aspect ratios can be locked
 * before scrolling without decoding full image bitmaps.
 */
object ImageHeaderParser {

    fun parseAspectRatio(bytes: ByteArray): Float? {
        val dims = parseDimensions(bytes) ?: return null
        val (w, h) = dims
        if (w <= 0 || h <= 0) return null
        return (w.toFloat() / h.toFloat()).coerceIn(0.25f, 3.0f)
    }

    fun parseDimensions(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 12) return null

        // PNG: 89 50 4E 47 0D 0A 1A 0A, IHDR width/height at offsets 16..23 (big-endian)
        if (bytes.size >= 24 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        ) {
            val w = readIntBE(bytes, 16)
            val h = readIntBE(bytes, 20)
            return if (w > 0 && h > 0) w to h else null
        }

        // GIF: "GIF87a" or "GIF89a", width/height at offsets 6..9 (little-endian)
        if (bytes.size >= 10 &&
            bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte()
        ) {
            val w = readShortLE(bytes, 6)
            val h = readShortLE(bytes, 8)
            return if (w > 0 && h > 0) w to h else null
        }

        // WebP: "RIFF"...."WEBP"
        if (bytes.size >= 30 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) {
            val c0 = bytes[12].toInt().toChar()
            val c1 = bytes[13].toInt().toChar()
            val c2 = bytes[14].toInt().toChar()
            val c3 = bytes[15].toInt().toChar()
            when ("$c0$c1$c2$c3") {
                "VP8X" -> {
                    if (bytes.size >= 30) {
                        val w = readUInt24LE(bytes, 24) + 1
                        val h = readUInt24LE(bytes, 27) + 1
                        return if (w > 0 && h > 0) w to h else null
                    }
                }
                "VP8 " -> {
                    if (bytes.size >= 30 &&
                        bytes[23] == 0x9D.toByte() && bytes[24] == 0x01.toByte() && bytes[25] == 0x2A.toByte()
                    ) {
                        val w = readShortLE(bytes, 26) and 0x3FFF
                        val h = readShortLE(bytes, 28) and 0x3FFF
                        return if (w > 0 && h > 0) w to h else null
                    }
                }
                "VP8L" -> {
                    if (bytes.size >= 25 && bytes[20] == 0x2F.toByte()) {
                        val bits = readIntLE(bytes, 21)
                        val w = (bits and 0x3FFF) + 1
                        val h = ((bits ushr 14) and 0x3FFF) + 1
                        return if (w > 0 && h > 0) w to h else null
                    }
                }
            }
            return null
        }

        // JPEG: FF D8 ... scan for SOF0..SOF3, SOF5..SOF7, SOF9..SOF11, SOF13..SOF15
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
            var pos = 2
            while (pos + 4 < bytes.size) {
                while (pos < bytes.size && bytes[pos] != 0xFF.toByte()) pos++
                while (pos < bytes.size && bytes[pos] == 0xFF.toByte()) pos++
                if (pos >= bytes.size) return null
                val marker = bytes[pos].toInt() and 0xFF
                pos++

                if (marker == 0xD9 || marker == 0xDA) return null // EOI or SOS (past headers)
                if (marker == 0x01 || marker in 0xD0..0xD7) continue // standalone markers
                if (pos + 2 > bytes.size) return null
                val segmentLen = readShortBE(bytes, pos)
                if (segmentLen < 2) return null

                val isSof = marker in 0xC0..0xCF &&
                    marker != 0xC4 && marker != 0xC8 && marker != 0xCC
                if (isSof) {
                    if (pos + 7 > bytes.size) return null
                    val h = readShortBE(bytes, pos + 3)
                    val w = readShortBE(bytes, pos + 5)
                    return if (w > 0 && h > 0) w to h else null
                }
                pos += segmentLen
            }
        }

        return null
    }

    private fun readShortBE(b: ByteArray, offset: Int): Int {
        return ((b[offset].toInt() and 0xFF) shl 8) or (b[offset + 1].toInt() and 0xFF)
    }

    private fun readShortLE(b: ByteArray, offset: Int): Int {
        return (b[offset].toInt() and 0xFF) or ((b[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun readUInt24LE(b: ByteArray, offset: Int): Int {
        return (b[offset].toInt() and 0xFF) or
            ((b[offset + 1].toInt() and 0xFF) shl 8) or
            ((b[offset + 2].toInt() and 0xFF) shl 16)
    }

    private fun readIntBE(b: ByteArray, offset: Int): Int {
        return ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)
    }

    private fun readIntLE(b: ByteArray, offset: Int): Int {
        return (b[offset].toInt() and 0xFF) or
            ((b[offset + 1].toInt() and 0xFF) shl 8) or
            ((b[offset + 2].toInt() and 0xFF) shl 16) or
            ((b[offset + 3].toInt() and 0xFF) shl 24)
    }
}
