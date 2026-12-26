package com.astar.reina.data.webbridge

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.astar.reina.data.image.DiskRenderedImageStore
import java.io.FileInputStream
import java.security.SecureRandom

/**
 * Sirve las imágenes traducidas en https://reina.invalid/img/<token>/<clave>.img
 * (.invalid nunca resuelve en DNS; la petición se atiende en shouldInterceptRequest).
 * El token cambia en cada sesión: la página no puede sondear la caché.
 */
class RenderedImageServer(private val store: DiskRenderedImageStore) {
    private val token = ByteArray(12).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun urlFor(key: String) = "https://$HOST/img/$token/$key.img"

    /** Clave de una dirección creada con [urlFor] en esta sesión, o null. */
    fun keyOf(url: String): String? {
        val prefix = "https://$HOST/img/$token/"
        return if (url.startsWith(prefix)) url.removePrefix(prefix).removeSuffix(".img") else null
    }

    fun handles(request: WebResourceRequest) = request.url.host == HOST

    fun serve(request: WebResourceRequest): WebResourceResponse {
        val segments = request.url.pathSegments
        val file = if (segments.size == 3 && segments[0] == "img" && segments[1] == token) {
            store.open(segments[2].removeSuffix(".img"))
        } else null
        val headers = mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "private, max-age=86400")
        return if (file != null) {
            WebResourceResponse(DiskRenderedImageStore.mimeOf(file), null, 200, "OK", headers, FileInputStream(file))
        } else {
            WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers, "".byteInputStream())
        }
    }

    companion object {
        const val HOST = "reina.invalid"
    }
}
