package com.astar.reina.data.adblock

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class BlocklistInfo(val entries: Int, val lastModified: String?, val updated: Boolean)

/**
 * Bloqueo de anuncios por dominio. La lista (oisd small) viene en assets; «Actualizar lista» en
 * Ajustes descarga la más reciente bajo demanda (nunca en segundo plano) y la guarda en filesDir.
 */
class AdBlocker(context: Context) {
    private val appContext = context.applicationContext
    private val updatedFile = File(appContext.filesDir, "adblock/oisd_small.txt")
    private val loadMutex = Mutex()

    @Volatile
    var blocklist: DomainBlocklist = DomainBlocklist.EMPTY
        private set

    private val _info = MutableStateFlow<BlocklistInfo?>(null)
    val info: StateFlow<BlocklistInfo?> = _info.asStateFlow()

    val guard = NavigationGuard({ blocklist })

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /** Carga la lista (una vez). Hasta entonces no se bloquea nada. */
    suspend fun load() = loadMutex.withLock {
        if (_info.value != null) return@withLock
        withContext(Dispatchers.IO) {
            val fromFile = if (updatedFile.isFile) {
                runCatching { updatedFile.bufferedReader().useLines { DomainBlocklist.parse(it) } }
                    .getOrNull()?.takeIf { it.size >= MIN_ENTRIES }
            } else null
            val list = fromFile ?: appContext.assets.open(ASSET).bufferedReader().useLines { DomainBlocklist.parse(it) }
            publish(list, updated = fromFile != null)
        }
    }

    /** Descarga la versión actual de la lista. Falla sin tocar la que ya hay si algo no cuadra. */
    suspend fun update(): Result<BlocklistInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(UPDATE_URL).header("User-Agent", "Mozilla/5.0 (Android)").build()
            val text = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body.string()
            }
            val list = DomainBlocklist.parse(text.lineSequence())
            if (list.size < MIN_ENTRIES || list.title?.contains("oisd", ignoreCase = true) != true) {
                throw IOException("Lista no válida")
            }
            updatedFile.parentFile?.mkdirs()
            val tmp = File(updatedFile.parentFile, "${updatedFile.name}.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(updatedFile)) {
                tmp.delete()
                throw IOException("No se pudo guardar la lista")
            }
            publish(list, updated = true)
        }
    }

    private fun publish(list: DomainBlocklist, updated: Boolean): BlocklistInfo {
        blocklist = list
        return BlocklistInfo(list.size, list.lastModified, updated).also { _info.value = it }
    }

    /** Hilo de la WebView. [pageSite] = sitio de la página abierta; sus propios recursos nunca se bloquean. */
    fun intercept(request: WebResourceRequest, pageSite: String?): WebResourceResponse? {
        if (request.isForMainFrame) return null
        val host = request.url.host ?: return null
        if (!blocklist.isBlocked(host)) return null
        if (pageSite != null && (host == pageSite || host.endsWith(".$pageSite"))) return null
        return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }

    companion object {
        private const val ASSET = "adblock/oisd_small.txt"
        private const val UPDATE_URL = "https://small.oisd.nl/domainswild2"
        private const val MIN_ENTRIES = 10_000

        /**
         * Script de inicio de documento que oculta huecos típicos de anuncios. Se omite en los
         * sitios de [exemptSites]. Solo selectores muy específicos para no romper páginas.
         */
        fun cosmeticScript(exemptSites: Set<String>): String {
            val exempt = exemptSites.joinToString(",", "[", "]") { "\"" + it.replace("\\", "").replace("\"", "") + "\"" }
            return """
                (function () {
                  var h = location.hostname, ex = $exempt;
                  for (var i = 0; i < ex.length; i++) { if (h === ex[i] || h.endsWith('.' + ex[i])) return; }
                  var css = '$HIDE_SELECTORS{display:none!important}';
                  function add() {
                    var root = document.head || document.documentElement;
                    if (!root) return false;
                    var s = document.createElement('style');
                    s.textContent = css;
                    root.appendChild(s);
                    return true;
                  }
                  if (!add()) document.addEventListener('DOMContentLoaded', add, { once: true });
                })();
            """.trimIndent()
        }

        private val HIDE_SELECTORS = listOf(
            "ins.adsbygoogle",
            ".adsbygoogle",
            "amp-ad",
            "amp-sticky-ad",
            "amp-embed[type]",
            "[id^=\"div-gpt-ad\"]",
            "[id^=\"google_ads_iframe\"]",
            "iframe[id^=\"aswift_\"]",
            "iframe[src*=\"doubleclick.net\"]",
            "iframe[src*=\"googlesyndication.com\"]",
            "iframe[src*=\"amazon-adsystem.com\"]",
            "[data-google-query-id]",
            "[data-ad-slot]",
        ).joinToString(",").replace("'", "\\'")
    }
}
