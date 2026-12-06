package com.astar.reina.data.image

import android.util.LruCache

/** Bytes de imágenes capturados al cargarse en la WebView, por URL (en memoria, acotado). */
class ImageBytesCache(maxBytes: Int = 48 * 1024 * 1024) {
    private val cache = object : LruCache<String, ByteArray>(maxBytes) {
        override fun sizeOf(key: String, value: ByteArray) = value.size
    }

    fun get(url: String): ByteArray? = cache.get(normalize(url))

    fun put(url: String, bytes: ByteArray) {
        if (bytes.isNotEmpty()) cache.put(normalize(url), bytes)
    }

    private fun normalize(url: String) = url.substringBefore('#')
}
