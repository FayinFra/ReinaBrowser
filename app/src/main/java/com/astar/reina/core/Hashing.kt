package com.astar.reina.core

import java.security.MessageDigest

object Hashing {
    fun sha256Hex(value: String): String = sha256Hex(value.toByteArray(Charsets.UTF_8))

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = "0123456789abcdef"
        val out = CharArray(digest.size * 2)
        digest.forEachIndexed { i, b ->
            out[i * 2] = hex[(b.toInt() shr 4) and 0xF]
            out[i * 2 + 1] = hex[b.toInt() and 0xF]
        }
        return String(out)
    }

    /** Clave de caché de traducciones: hash(textoNormalizado + idiomaDestino). */
    fun translationKey(normalizedText: String, targetLang: String): String =
        sha256Hex(normalizedText + '\u0000' + targetLang)
}
