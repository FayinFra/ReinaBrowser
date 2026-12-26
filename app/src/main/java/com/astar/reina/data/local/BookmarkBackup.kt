package com.astar.reina.data.local

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/** Favorito dentro de un archivo de respaldo. */
class BackupBookmark(val title: String, val url: String, val iconPng: ByteArray?)

/** Respaldo de favoritos en JSON: nombre, dirección, icono y orden (el del archivo). */
object BookmarkBackup {
    const val MAX_BYTES = 10 * 1024 * 1024
    private const val TYPE = "reina-favoritos"
    private const val VERSION = 1
    private const val MAX_ITEMS = 2_000
    private const val MAX_TITLE = 300
    private const val MAX_URL = 4_096
    private const val MAX_ICON_BYTES = 64 * 1024
    private val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())

    fun encode(bookmarks: List<BackupBookmark>): String = JSONObject()
        .put("type", TYPE)
        .put("version", VERSION)
        .put("bookmarks", JSONArray().apply {
            bookmarks.forEach { b ->
                val item = JSONObject().put("title", b.title).put("url", b.url)
                b.iconPng?.let { item.put("icon", Base64.getEncoder().encodeToString(it)) }
                put(item)
            }
        })
        .toString(2)

    /** Null si no es un respaldo de Reina legible. Las direcciones que no son web se descartan. */
    fun decode(text: String): List<BackupBookmark>? {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (json.optString("type") != TYPE || json.optInt("version") !in 1..VERSION) return null
        val items = json.optJSONArray("bookmarks") ?: return null
        return (0 until minOf(items.length(), MAX_ITEMS)).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val url = item.optString("url").trim()
            val isWeb = url.startsWith("https://", true) || url.startsWith("http://", true)
            if (!isWeb || url.length > MAX_URL) return@mapNotNull null
            BackupBookmark(item.optString("title").trim().take(MAX_TITLE).ifBlank { url }, url, icon(item.optString("icon")))
        }.distinctBy { it.url }
    }

    private fun icon(base64: String): ByteArray? {
        if (base64.isEmpty() || base64.length > MAX_ICON_BYTES * 2) return null
        val bytes = runCatching { Base64.getDecoder().decode(base64) }.getOrNull() ?: return null
        return bytes.takeIf { it.size in PNG.size..MAX_ICON_BYTES && it.copyOf(PNG.size).contentEquals(PNG) }
    }
}
