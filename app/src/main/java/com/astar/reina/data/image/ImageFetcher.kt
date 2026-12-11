package com.astar.reina.data.image

import android.content.Context
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import com.astar.reina.core.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Descarga de imágenes con OkHttp.
 * - [intercept]: desde shouldInterceptRequest, mientras "Traducir imágenes" está activo. La WebView
 *   recibe los bytes en streaming y a la vez se guardan en [ImageBytesCache] (sin doble descarga).
 * - [fetch]: respaldo bajo demanda (con cookies y Referer) si la imagen no se capturó.
 * Si el sitio rechaza a OkHttp, [policy] devuelve la imagen a la WebView (ver [InterceptPolicy]).
 */
class ImageFetcher(
    context: Context,
    private val bytesCache: ImageBytesCache,
    private val policy: InterceptPolicy = InterceptPolicy(),
) {
    private val appContext = context.applicationContext

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cache(Cache(File(appContext.cacheDir, "http-images"), 100L * 1024 * 1024))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val defaultUserAgent: String by lazy { WebSettings.getDefaultUserAgent(appContext) }

    @Volatile
    var interceptEnabled: Boolean = false

    /** Llamado en un hilo de la WebView. Null = que la WebView cargue el recurso por su cuenta. */
    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        if (!interceptEnabled || request.isForMainFrame || request.method != "GET") return null
        val url = request.url.toString()
        val scheme = request.url.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val headers = request.requestHeaders.orEmpty()
        val accept = headers.entries.firstOrNull { it.key.equals("Accept", true) }?.value.orEmpty()
        if (!accept.startsWith("image/")) return null
        if (headers.keys.any { it.equals("Range", true) }) return null
        if (request.url.path?.endsWith(".svg", ignoreCase = true) == true) return null
        val host = request.url.host
        if (!policy.shouldIntercept(host)) return null

        val response = try {
            client.newCall(buildRequest(url, headers)).execute()
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }
        val verdict = policy.judge(host, response.code, response.header("Content-Type"))
        if (verdict != InterceptPolicy.Verdict.USE) {
            storeCookies(url, response)
            response.close()
            if (verdict == InterceptPolicy.Verdict.NATIVE_HOST) {
                DebugLog.d("Imágenes de $host rechazadas a OkHttp (${response.code}); las carga la WebView")
            }
            return null
        }
        return try {
            toWebResponse(url, response)
        } catch (e: Exception) {
            response.close()
            null
        }
    }

    suspend fun fetch(url: String, referer: String?): ByteArray? = withContext(Dispatchers.IO) {
        bytesCache.get(url)?.let { return@withContext it }
        // El sitio ya rechazó a OkHttp: no hay forma de obtener los bytes sin que nos bloquee.
        if (!policy.shouldIntercept(Uri.parse(url).host)) return@withContext null
        val headers = buildMap {
            put("Accept", acceptHeader())
            put("User-Agent", defaultUserAgent)
            if (referer != null) put("Referer", referer)
        }
        try {
            client.newCall(buildRequest(url, headers)).execute().use { response ->
                storeCookies(url, response)
                if (policy.judge(Uri.parse(url).host, response.code, response.header("Content-Type")) !=
                    InterceptPolicy.Verdict.USE
                ) return@withContext null
                val body = response.body
                if (body.contentLength() > MAX_CAPTURE) return@withContext null
                val bytes = readLimited(body.byteStream()) ?: return@withContext null
                bytesCache.put(url, bytes)
                bytes
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun buildRequest(url: String, headers: Map<String, String>): Request {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) ->
            when {
                name.equals("Accept", true) -> builder.header("Accept", adjustAccept(value))
                // OkHttp gestiona compresión, conexión y cookies por su cuenta.
                HOP_HEADERS.any { name.equals(it, true) } -> Unit
                else -> builder.header(name, value)
            }
        }
        if (headers.keys.none { it.equals("User-Agent", true) }) builder.header("User-Agent", defaultUserAgent)
        CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }
        return builder.build()
    }

    /** Android < 12 no decodifica AVIF: se pide otro formato para poder hacer OCR. */
    private fun adjustAccept(value: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) value
        else value.split(',').filterNot { it.trim().startsWith("image/avif") }.joinToString(",")

    private fun acceptHeader() = adjustAccept("image/avif,image/webp,image/apng,image/*,*/*;q=0.8")

    private fun storeCookies(url: String, response: Response) {
        val cookies = response.headers("Set-Cookie")
        if (cookies.isEmpty()) return
        val manager = CookieManager.getInstance()
        cookies.forEach { manager.setCookie(url, it) }
    }

    private fun toWebResponse(url: String, response: Response): WebResourceResponse? {
        storeCookies(url, response)
        val code = response.code
        if (code in 300..399 || code < 100 || code > 599) {
            response.close()
            return null
        }
        val contentType = response.header("Content-Type").orEmpty()
        val mime = contentType.substringBefore(';').trim().ifEmpty { "image/*" }
        val charset = Regex("charset=([^;]+)", RegexOption.IGNORE_CASE).find(contentType)?.groupValues?.get(1)?.trim()
        val headers = LinkedHashMap<String, String>()
        response.headers.names().forEach { name ->
            if (RESPONSE_SKIP.none { name.equals(it, true) }) {
                headers[name] = response.headers(name).joinToString(", ")
            }
        }
        val body = response.body
        val capture = response.isSuccessful && body.contentLength() in -1..MAX_CAPTURE.toLong()
        val stream: InputStream = if (capture) {
            CapturingInputStream(body.byteStream()) { bytes -> bytesCache.put(url, bytes) }
        } else {
            body.byteStream()
        }
        val reason = response.message.ifBlank { if (response.isSuccessful) "OK" else "Error" }
        return WebResourceResponse(mime, charset, code, reason, headers, stream)
    }

    private fun readLimited(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_CAPTURE) return null
        }
        return out.toByteArray()
    }

    /** Copia lo que lee la WebView; al llegar al final completo, entrega los bytes. */
    private class CapturingInputStream(source: InputStream, private val onComplete: (ByteArray) -> Unit) :
        FilterInputStream(source) {
        private var copy: ByteArrayOutputStream? = ByteArrayOutputStream()
        private var finished = false

        override fun read(): Int {
            val b = super.read()
            if (b < 0) complete() else append(byteArrayOf(b.toByte()), 0, 1)
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n < 0) complete() else append(b, off, n)
            return n
        }

        private fun append(b: ByteArray, off: Int, n: Int) {
            val c = copy ?: return
            c.write(b, off, n)
            if (c.size() > MAX_CAPTURE) copy = null
        }

        private fun complete() {
            if (finished) return
            finished = true
            copy?.let { runCatching { onComplete(it.toByteArray()) } }
            copy = null
        }

        override fun close() {
            copy = null
            super.close()
        }
    }

    private companion object {
        const val MAX_CAPTURE = 20 * 1024 * 1024
        val HOP_HEADERS = listOf("Cookie", "Accept-Encoding", "Host", "Connection", "Content-Length", "Range")
        // El cuerpo llega ya descomprimido: longitud y codificación originales ya no aplican.
        val RESPONSE_SKIP = listOf("Set-Cookie", "Content-Encoding", "Content-Length", "Transfer-Encoding")
    }
}
