package com.astar.reina.data.download

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import com.astar.reina.core.FileNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/** Archivo que la página ofrece descargar. [size] en bytes; -1 si no se sabe. */
data class DownloadInfo(
    val url: String,
    val name: String,
    val mime: String,
    val size: Long,
    val userAgent: String?,
    val referer: String?,
) {
    val isApp: Boolean get() = FileNames.isApp(name, mime)
}

/**
 * Descargas de archivos. Desde Android 10 las hace el gestor del sistema en «Descargas» (con su
 * notificación y aunque se cierre Reina); antes haría falta un permiso, así que se copian con
 * [copyTo] al archivo que elija el usuario.
 */
class Downloader(context: Context) {
    private val appContext = context.applicationContext
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    fun describe(url: String, userAgent: String?, disposition: String?, mime: String?, size: Long, referer: String?): DownloadInfo {
        val types = MimeTypeMap.getSingleton()
        val name = FileNames.forDownload(url, disposition, mime, types::getExtensionFromMimeType)
        // Muchos servidores mandan todo como «octet-stream»: la extensión dice más.
        val byExtension = types.getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        val declared = mime?.substringBefore(';')?.trim()?.takeIf { '/' in it && !it.endsWith("octet-stream") }
        return DownloadInfo(url, name, declared ?: byExtension ?: "application/octet-stream", size, userAgent, referer)
    }

    /** Encola la descarga en el gestor del sistema. False si no la acepta. */
    fun enqueue(info: DownloadInfo): Boolean = runCatching {
        val request = DownloadManager.Request(Uri.parse(info.url))
            .setTitle(info.name)
            .setMimeType(info.mime)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, info.name)
        headers(info).forEach(request::addRequestHeader)
        appContext.getSystemService(DownloadManager::class.java).enqueue(request)
    }.isSuccess

    suspend fun copyTo(info: DownloadInfo, out: OutputStream): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(info.url).apply { headers(info).forEach(::header) }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext false
            val input = response.body.byteStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
        }
        true
    }

    /** Abre la app de descargas del teléfono. False si no tiene. */
    fun openDownloads(): Boolean = runCatching {
        appContext.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    private fun headers(info: DownloadInfo): Map<String, String> = buildMap {
        info.userAgent?.let { put("User-Agent", it) }
        info.referer?.let { put("Referer", it) }
        CookieManager.getInstance().getCookie(info.url)?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
    }
}
