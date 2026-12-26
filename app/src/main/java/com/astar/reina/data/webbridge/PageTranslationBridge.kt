package com.astar.reina.data.webbridge

import android.net.Uri
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.astar.reina.core.DebugLog
import com.astar.reina.domain.LanguageDetector
import com.astar.reina.domain.Segment
import com.astar.reina.domain.SimilarLanguages
import com.astar.reina.domain.TranslateBatchUseCase
import com.astar.reina.domain.TranslateTextUseCase
import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ImageOutcome
import com.astar.reina.domain.model.TranslationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Imagen que el usuario mantuvo pulsada. [renderedKey]: su traducción guardada, si la tiene. */
data class PageImage(
    val id: Int,
    val src: String,
    val renderedKey: String?,
    /** Ahora se ve la versión traducida. */
    val translated: Boolean,
    val canToggle: Boolean,
    /** Dirección a la que lleva, si es un enlace. */
    val link: String?,
)

/**
 * Puente entre translator.js y Kotlin vía WebMessageListener (no addJavascriptInterface).
 *
 * Seguridad: el nombre del objeto JS es aleatorio por sesión y el script lo retira de `window`
 * antes de que corra el JS de la página; además cada mensaje debe llevar un token secreto que
 * solo conoce el script propio. Se ignoran iframes y mensajes mal formados o demasiado grandes.
 */
class PageTranslationBridge(
    /** Pestaña dueña (para la cola de imágenes compartida). */
    private val owner: Long,
    private val batchUseCase: TranslateBatchUseCase,
    private val translateText: TranslateTextUseCase,
    private val detector: LanguageDetector,
    private val scope: CoroutineScope,
    private val listener: Listener,
    private val imageQueue: ImageTranslationQueue,
    private val renderedServer: RenderedImageServer,
    private val targetLang: String = "es",
) {
    interface Listener {
        fun onPageLanguage(language: String?)
        fun onModelsRequired(languages: Set<String>)
        fun onSegmentsTranslated(count: Int)
        fun onImageTranslated()
        /** Pulsación larga sobre una imagen de [pageUrl]. */
        fun onImageMenu(image: PageImage, pageUrl: String?)
        /** «Mejorar traducción»: empezó ([started]) o terminó el envío de un párrafo a la nube. */
        fun onImproveStarted()
        /** [ok] = se mejoró; [cloudError] = se recurrió a ML Kit; [nothing] = el toque no cayó en texto. */
        fun onImproveFinished(ok: Boolean, cloudError: CloudError?, nothing: Boolean)
    }

    private val objectName = "__reina_" + randomHex(8)
    private val token = randomHex(16)
    private var proxy: JavaScriptReplyProxy? = null

    /** Modo de la página actual: true = traducida, false = original. */
    var enabled: Boolean = true
        private set

    /** Interruptor "Traducir imágenes" (independiente del texto). */
    var imagesEnabled: Boolean = true
        private set

    private var pageUrl: String? = null
    private var generation = 0

    val isSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    /** Devuelve false si la WebView instalada no soporta las APIs necesarias. */
    fun attach(webView: WebView): Boolean {
        if (!isSupported) return false
        val script = webView.context.assets.open(SCRIPT_ASSET).bufferedReader().use { it.readText() }
            .replace("%%BRIDGE_NAME%%", objectName)
            .replace("%%TOKEN%%", token)
        WebViewCompat.addWebMessageListener(webView, objectName, setOf("*"), ::onMessage)
        WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))
        return true
    }

    /** Fija el modo para la siguiente página (antes de cargarla) sin avisar a la actual. */
    fun setDefaultMode(enabled: Boolean) {
        this.enabled = enabled
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        send(proxy, JSONObject().put("type", "mode").put("value", enabled))
    }

    /** Fija el interruptor de imágenes sin avisar a la página actual (arranque). */
    fun setDefaultImages(enabled: Boolean) {
        imagesEnabled = enabled
    }

    fun setImagesEnabled(enabled: Boolean) {
        imagesEnabled = enabled
        send(proxy, JSONObject().put("type", "images").put("value", enabled))
    }

    /** El siguiente toque en la página elige un párrafo para mejorar con la nube. */
    fun setImproveMode(on: Boolean) = send(proxy, JSONObject().put("type", "improveMode").put("value", on))

    /** Reintenta los segmentos que fallaron (p. ej. tras descargar un modelo). */
    fun retry() = send(proxy, JSONObject().put("type", "retry"))

    fun detach() {
        proxy = null
        imageQueue.newPage(owner)
    }

    @Suppress("UNUSED_PARAMETER")
    private fun onMessage(
        view: WebView,
        message: WebMessageCompat,
        sourceOrigin: Uri,
        isMainFrame: Boolean,
        replyProxy: JavaScriptReplyProxy,
    ) {
        if (!isMainFrame) return
        val data = message.data ?: return
        if (data.length > MAX_MESSAGE_CHARS) return
        val json = runCatching { JSONObject(data) }.getOrNull() ?: return
        if (json.optString("token") != token) return

        when (json.optString("type")) {
            "hello" -> onHello(json, replyProxy)
            "batch" -> onBatch(json, replyProxy)
            "image" -> onImage(json, replyProxy)
            "imageMenu" -> onImageMenu(json, replyProxy)
            "imageSkip" -> if (DebugLog.enabled) {
                DebugLog.d("Imagen omitida (${json.optString("reason").take(40)}): ${json.optString("src").take(300)}")
            }
        }
    }

    private fun onHello(json: JSONObject, replyProxy: JavaScriptReplyProxy) {
        proxy = replyProxy
        pageUrl = json.optString("href").takeIf { it.startsWith("http://") || it.startsWith("https://") }
        generation = imageQueue.newPage(owner)
        val htmlLang = json.optString("lang").takeIf { it.isNotBlank() }?.let(TranslateTextUseCase::baseLang)
        val sample = json.optString("sample").take(MAX_SAMPLE_CHARS)
        scope.launch {
            val detected = if (sample.isBlank()) null else detector.detect(sample)
            val usable = detected?.takeUnless { it.endsWith("-Latn", ignoreCase = true) }?.let(TranslateTextUseCase::baseLang)
            // Entre lenguas hermanas (es/gl, ca/es…) manda el lang declarado: la muestra suele ser
            // texto corto de interfaz y Language ID las confunde.
            val pageLang = SimilarLanguages.resolve(usable, htmlLang)
            listener.onPageLanguage(pageLang)
            send(
                replyProxy,
                JSONObject()
                    .put("type", "config")
                    .put("enabled", enabled)
                    .put("images", imagesEnabled)
                    // Solo en debug: el script informa por qué omite cada imagen.
                    .put("debug", DebugLog.enabled)
                    .put("pageLang", pageLang ?: JSONObject.NULL)
                    // Página ya en el idioma destino: no se recorre salvo que el usuario lo pida.
                    .put("skip", pageLang == targetLang),
            )
        }
    }

    private fun onBatch(json: JSONObject, replyProxy: JavaScriptReplyProxy) {
        val batchId = json.optInt("batchId", -1)
        val array = json.optJSONArray("segments") ?: return
        if (batchId < 0 || array.length() > MAX_SEGMENTS) return
        val segments = ArrayList<Segment>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: return
            val id = item.optInt("id", -1)
            val text = item.optString("text")
            if (id < 0 || text.length > MAX_SEGMENT_CHARS) return
            segments += Segment(id, text)
        }
        val pageLang = json.optString("pageLang").takeIf { it.isNotBlank() && it != "null" }

        scope.launch {
            val items = JSONObject()
            val failed = JSONArray()
            try {
                val result = withContext(Dispatchers.Default) { batchUseCase(segments, targetLang, pageLang) }
                result.translations.forEach { (id, text) -> items.put(id.toString(), text) }
                result.failedIds.forEach { failed.put(it) }
                if (result.missingModels.isNotEmpty()) listener.onModelsRequired(result.missingModels)
                if (result.translations.isNotEmpty()) listener.onSegmentsTranslated(result.translations.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                segments.forEach { failed.put(it.id) }
            }
            send(replyProxy, JSONObject().put("type", "result").put("batchId", batchId).put("items", items).put("failed", failed))
        }
    }

    private fun onImage(json: JSONObject, replyProxy: JavaScriptReplyProxy) {
        val id = json.optInt("id", -1)
        val src = json.optString("src")
        if (id < 0 || !isWebAddress(src)) return
        val pageLang = json.optString("pageLang").takeIf { it.isNotBlank() && it != "null" }
        val distance = json.optInt("distance", 0).coerceAtLeast(0)
        imageQueue.submit(
            ImageTranslationQueue.Job(owner, generation, id, src, pageUrl, pageLang, distance,
                above = json.optString("above").takeIf(::isWebAddress),
                below = json.optString("below").takeIf(::isWebAddress),
            ) { outcome ->
                val reply = JSONObject().put("type", "imageResult").put("id", id)
                when (outcome) {
                    is ImageOutcome.Rendered -> {
                        reply.put("status", "done").put("url", renderedServer.urlFor(outcome.key))
                        if (!json.optBoolean("update")) listener.onImageTranslated()
                    }
                    is ImageOutcome.NoChange -> reply.put("status", "skip")
                    // Sin reintento automático: se reintenta al descargar el modelo (retry()).
                    is ImageOutcome.ModelRequired -> {
                        reply.put("status", "failed").put("retry", false)
                        listener.onModelsRequired(outcome.languages)
                    }
                    is ImageOutcome.Failed -> reply.put("status", "failed")
                }
                if (DebugLog.enabled && outcome !is ImageOutcome.Rendered) {
                    DebugLog.d("Imagen sin traducir ($outcome): ${src.take(300)}")
                }
                send(replyProxy, reply)
            }
        )
    }

    private fun onImageMenu(json: JSONObject, replyProxy: JavaScriptReplyProxy) {
        if (replyProxy !== proxy) return // mensaje de una página anterior
        val src = json.optString("src").takeIf(::isWebAddress) ?: return
        val key = renderedServer.keyOf(json.optString("url"))
        val image = PageImage(
            id = json.optInt("id", -1),
            src = src,
            renderedKey = key,
            translated = key != null && json.optBoolean("translated"),
            canToggle = key != null && json.optBoolean("canToggle"),
            link = json.optString("link").takeIf(::isWebAddress),
        )
        listener.onImageMenu(image, pageUrl)
    }

    /** Alterna original/traducida en la imagen del último menú. */
    fun toggleImage(id: Int) = send(proxy, JSONObject().put("type", "toggleImage").put("id", id))

    private fun isWebAddress(src: String) = src.length <= MAX_URL_CHARS &&
        (src.startsWith("https://") || src.startsWith("http://")) && !src.contains(RenderedImageServer.HOST)

    private fun onImprove(json: JSONObject, replyProxy: JavaScriptReplyProxy) {
        val reqId = json.optInt("reqId", -1)
        val array = json.optJSONArray("segments") ?: return
        if (reqId < 0 || array.length() > MAX_SEGMENTS) return
        if (reqId == 0 || array.length() == 0) {
            listener.onImproveFinished(ok = false, cloudError = null, nothing = true)
            return
        }
        val ids = ArrayList<Int>()
        val texts = ArrayList<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: return
            val text = item.optString("text")
            if (text.length > MAX_SEGMENT_CHARS) return
            ids += item.optInt("id", -1).takeIf { it >= 0 } ?: return
            texts += text
        }
        val pageLang = json.optString("pageLang").takeIf { it.isNotBlank() && it != "null" }
        listener.onImproveStarted()
        scope.launch {
            val items = JSONObject()
            var cloudError: CloudError? = null
            var ok = false
            try {
                val results = withContext(Dispatchers.Default) {
                    translateText.translateMany(texts, targetLang, pageLang, EngineMode.CLOUD)
                }
                results.forEachIndexed { i, result ->
                    val t = (result as? TranslationResult.Translated)?.translation ?: return@forEachIndexed
                    if (t.cloudError != null) cloudError = t.cloudError else ok = true
                    items.put(ids[i].toString(), t.translatedText)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                cloudError = CloudError.OTHER
            }
            send(replyProxy, JSONObject().put("type", "improved").put("reqId", reqId).put("items", items))
            listener.onImproveFinished(ok, cloudError, nothing = false)
        }
    }

    private fun send(target: JavaScriptReplyProxy?, json: JSONObject) {
        runCatching { target?.postMessage(json.toString()) }
    }

    private companion object {
        const val SCRIPT_ASSET = "translator.js"
        const val MAX_MESSAGE_CHARS = 300_000
        const val MAX_SEGMENTS = 50
        const val MAX_SEGMENT_CHARS = 5_000
        const val MAX_SAMPLE_CHARS = 2_000
        const val MAX_URL_CHARS = 4_096

        fun randomHex(bytes: Int): String {
            val buffer = ByteArray(bytes).also { SecureRandom().nextBytes(it) }
            return buffer.joinToString("") { "%02x".format(it) }
        }
    }
}
