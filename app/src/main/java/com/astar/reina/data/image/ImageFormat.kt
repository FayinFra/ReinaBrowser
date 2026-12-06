package com.astar.reina.data.image

/** Detección por cabecera de formatos animados (se omiten: traducir un cuadro detendría la animación). */
object ImageFormat {

    fun isAnimated(bytes: ByteArray): Boolean = when {
        isGif(bytes) -> gifFrameCount(bytes) > 1
        isWebp(bytes) -> webpAnimated(bytes)
        isPng(bytes) -> containsAscii(bytes, "acTL", limit = 4096)
        else -> false
    }

    fun isSvg(bytes: ByteArray): Boolean {
        val head = String(bytes, 0, minOf(bytes.size, 512), Charsets.UTF_8).trimStart()
        return head.startsWith("<svg") || (head.startsWith("<?xml") && head.contains("<svg"))
    }

    private fun isGif(b: ByteArray) = b.size > 6 && b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte()

    private fun isPng(b: ByteArray) = b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte()

    private fun isWebp(b: ByteArray) = b.size > 16 && ascii(b, 0, 4) == "RIFF" && ascii(b, 8, 4) == "WEBP"

    private fun webpAnimated(b: ByteArray): Boolean {
        // VP8X: el bit 1 del byte de flags indica animación.
        if (ascii(b, 12, 4) == "VP8X" && b.size > 20) return (b[20].toInt() and 0x02) != 0
        return false
    }

    /** Cuenta descriptores de imagen (0x2C) recorriendo los bloques del GIF. */
    private fun gifFrameCount(b: ByteArray): Int {
        var i = 13
        val flags = b[10].toInt() and 0xFF
        if (flags and 0x80 != 0) i += 3 * (1 shl ((flags and 0x07) + 1)) // tabla de color global
        var frames = 0
        while (i < b.size) {
            when (b[i].toInt() and 0xFF) {
                0x2C -> { // descriptor de imagen
                    frames++
                    if (frames > 1) return frames
                    if (i + 9 >= b.size) return frames
                    val lf = b[i + 9].toInt() and 0xFF
                    i += 10
                    if (lf and 0x80 != 0) i += 3 * (1 shl ((lf and 0x07) + 1))
                    i++ // tamaño mínimo LZW
                    i = skipSubBlocks(b, i)
                }
                0x21 -> i = skipSubBlocks(b, i + 2) // extensión
                0x3B -> return frames // fin
                else -> return frames
            }
        }
        return frames
    }

    private fun skipSubBlocks(b: ByteArray, start: Int): Int {
        var i = start
        while (i < b.size) {
            val size = b[i].toInt() and 0xFF
            i += 1
            if (size == 0) break
            i += size
        }
        return i
    }

    private fun ascii(b: ByteArray, offset: Int, len: Int): String =
        if (offset + len > b.size) "" else String(b, offset, len, Charsets.US_ASCII)

    private fun containsAscii(b: ByteArray, token: String, limit: Int): Boolean {
        val t = token.toByteArray(Charsets.US_ASCII)
        val end = minOf(b.size, limit) - t.size
        outer@ for (i in 0..end) {
            for (k in t.indices) if (b[i + k] != t[k]) continue@outer
            return true
        }
        return false
    }
}
