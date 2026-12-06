package com.astar.reina.data.image

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageFormatTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun ascii(s: String) = s.toByteArray(Charsets.US_ASCII)

    private fun gif(frames: Int): ByteArray {
        val header = ascii("GIF89a") + bytes(1, 0, 1, 0, 0, 0, 0) // 1x1, sin tabla global
        val frame = bytes(0x2C, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0x02, 0x02, 0x44, 0x01, 0x00)
        var out = header
        repeat(frames) { out += frame }
        return out + bytes(0x3B)
    }

    @Test fun detectsAnimatedGif() {
        assertTrue(ImageFormat.isAnimated(gif(3)))
        assertFalse(ImageFormat.isAnimated(gif(1)))
    }

    @Test fun detectsAnimatedWebp() {
        fun webp(flags: Int) = ascii("RIFF") + bytes(0, 0, 0, 0) + ascii("WEBPVP8X") + bytes(10, 0, 0, 0, flags, 0, 0, 0)
        assertTrue(ImageFormat.isAnimated(webp(0x02)))
        assertFalse(ImageFormat.isAnimated(webp(0x10)))
    }

    @Test fun detectsApng() {
        val png = bytes(0x89) + ascii("PNG") + bytes(0x0D, 0x0A, 0x1A, 0x0A)
        assertTrue(ImageFormat.isAnimated(png + ascii("....IHDR....acTL")))
        assertFalse(ImageFormat.isAnimated(png + ascii("....IHDR....IDAT")))
    }

    @Test fun jpegIsNotAnimatedAndSvgIsDetected() {
        assertFalse(ImageFormat.isAnimated(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0, 0, 0, 0, 0)))
        assertTrue(ImageFormat.isSvg(ascii("<?xml version=\"1.0\"?><svg xmlns=\"\"/>")))
    }
}
