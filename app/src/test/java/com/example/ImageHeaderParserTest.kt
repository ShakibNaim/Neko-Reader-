package com.example

import com.example.data.archive.ImageHeaderParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageHeaderParserTest {

    @Test
    fun parsesPngDimensions() {
        val bytes = ByteArray(24)
        bytes[0] = 0x89.toByte()
        bytes[1] = 0x50.toByte()
        bytes[2] = 0x4E.toByte()
        bytes[3] = 0x47.toByte()
        // width = 800 (0x00000320)
        bytes[18] = 0x03.toByte()
        bytes[19] = 0x20.toByte()
        // height = 1200 (0x000004B0)
        bytes[22] = 0x04.toByte()
        bytes[23] = 0xB0.toByte()

        assertEquals(800 to 1200, ImageHeaderParser.parseDimensions(bytes))
        assertEquals(800f / 1200f, ImageHeaderParser.parseAspectRatio(bytes)!!, 0.001f)
    }

    @Test
    fun parsesJpegSof0Dimensions() {
        val bytes = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), // SOI
            0xFF.toByte(), 0xE0.toByte(), 0x00, 0x04, 0x00, 0x00, // APP0 len=4
            0xFF.toByte(), 0xC0.toByte(), 0x00, 0x11, 0x08, // SOF0
            0x05, 0x00, // height = 1280
            0x03, 0x84.toByte() // width = 900
        )

        assertEquals(900 to 1280, ImageHeaderParser.parseDimensions(bytes))
    }

    @Test
    fun parsesGifDimensions() {
        val bytes = byteArrayOf(
            'G'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(),
            '8'.code.toByte(), '9'.code.toByte(), 'a'.code.toByte(),
            0xE0.toByte(), 0x01, // width = 480 LE
            0xD0.toByte(), 0x02, // height = 720 LE
            0x00, 0x00
        )

        assertEquals(480 to 720, ImageHeaderParser.parseDimensions(bytes))
    }

    @Test
    fun returnsNullOnTruncatedOrUnknownBytes() {
        assertNull(ImageHeaderParser.parseDimensions(byteArrayOf(1, 2, 3)))
        assertNull(ImageHeaderParser.parseAspectRatio(ByteArray(32)))
    }
}
