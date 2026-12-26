package com.astar.reina.ui.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/**
 * WebViews de las pestañas. Vive en la UI (las WebViews tienen el Context de la Activity).
 * Como mucho [TabRules.MAX_LIVE_WEBVIEWS] vivas: las usadas hace más tiempo se hibernan
 * (historial guardado en la pestaña, la WebView se destruye) y se recrean al volver a ellas.
 */
class WebViewPool(
    private val context: Context,
    private val vm: BrowserViewModel,
    /** Pulsación larga sobre un enlace (dirección del enlace). */
    private val onLinkLongPress: (String) -> Unit,
) {
    private class Entry(val tab: BrowserTab, val webView: WebView, val cosmetic: CosmeticFilter)

    /** En orden de uso: el primero es el menos reciente. */
    private val entries = LinkedHashMap<Long, Entry>(16, 0.75f, true)
    private var activeId: Long? = null

    /** El usuario desplaza la página visible (la mascota se esconde). */
    var onScrolled: (() -> Unit)? = null

    /** La página visible se desplazó [dy] px y quedó en [y] (barra que se oculta). */
    var onScrollDelta: ((dy: Int, y: Int) -> Unit)? = null

    /** Dedo sobre la página visible: true al apoyarlo, false al levantarlo. */
    var onTouch: ((down: Boolean) -> Unit)? = null

    /** «Elegir archivo» de un formulario; false si no se pudo abrir el selector. */
    var onFileChooser: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)? = null

    /** Video a pantalla completa de la página visible (null = terminó). */
    var onFullscreen: ((View?, WebChromeClient.CustomViewCallback?) -> Unit)? = null

    /** Cambia cuando hay que volver a pedir la WebView visible con [obtain] (la anterior murió). */
    var revision by mutableIntStateOf(0)
        private set

    fun peek(tabId: Long): WebView? = entries[tabId]?.webView

    /** WebView de la pestaña visible, si ya existe. */
    fun activeWebView(): WebView? = activeId?.let(entries::get)?.webView

    /** WebView de [tab] (la crea si hace falta, restaurando su historial o cargando su dirección). */
    fun obtain(tab: BrowserTab): WebView {
        entries[tab.id]?.let { return it.webView }
        val webView = create(tab)
        val cosmetic = CosmeticFilter(webView).also { it.apply(vm.adBlock.value) }
        entries[tab.id] = Entry(tab, webView, cosmetic)
        vm.attach(tab, webView)
        val saved = tab.savedWebState
        tab.savedWebState = null
        val s = tab.state.value
        if (saved == null || webView.restoreState(saved) == null) {
            if (s.hasPage && s.url.isNotBlank()) webView.loadUrl(s.url)
        }
        TabRules.toEvict(entries.keys.toList(), keep = tab.id).forEach(::hibernate)
        return webView
    }

    /** La pestaña visible: solo ella queda activa; las demás WebViews vivas se pausan. */
    fun activate(tabId: Long) {
        activeId = tabId
        entries.forEach { (id, e) -> if (id == tabId) e.webView.onResume() else e.webView.onPause() }
    }

    fun onActivityPause() = activeId?.let(entries::get)?.webView?.onPause()

    fun onActivityResume() = activeId?.let(entries::get)?.webView?.onResume()

    fun applyCosmetic(config: AdBlockConfig) = entries.values.forEach { it.cosmetic.apply(config) }

    /**
     * Oscurecer las páginas sin modo oscuro propio. Solo actúa si el tema de la app es oscuro, que
     * la WebView toma de `isLightTheme` (values-night); los sitios que sí lo tienen usan el suyo.
     */
    var darkenPages: Boolean = true
        set(value) {
            field = value
            entries.values.forEach { applyDarkening(it.webView) }
        }

    private fun applyDarkening(webView: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, darkenPages)
        }
    }

    /** Destruye las WebViews de pestañas que ya no existen. */
    fun retain(tabIds: Set<Long>) {
        entries.keys.filter { it !in tabIds }.forEach { id -> entries.remove(id)?.let { destroy(it.webView) } }
    }

    /** Miniatura de lo que se ve ahora en la pestaña (para el selector). */
    fun captureThumbnail(tab: BrowserTab) {
        if (tab.state.value.showHome) {
            vm.onThumbnail(tab, null)
            return
        }
        val webView = entries[tab.id]?.webView ?: return
        val w = webView.width
        val h = webView.height
        // Aún sin contenido (recién creada): vale la miniatura anterior, no una en blanco.
        if (w <= 0 || h <= 0 || webView.contentHeight == 0) return
        val scale = THUMB_WIDTH.toFloat() / w
        val bitmap = runCatching {
            Bitmap.createBitmap(THUMB_WIDTH, (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.RGB_565).also { bmp ->
                val canvas = Canvas(bmp)
                canvas.scale(scale, scale)
                canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
                webView.draw(canvas)
            }
        }.getOrNull() ?: return
        vm.onThumbnail(tab, bitmap)
    }

    /** Guarda en [tab], que se va a cerrar, el historial de su WebView (la destruye [retain]). */
    fun keepState(tab: BrowserTab) {
        entries[tab.id]?.let { tab.savedWebState = saveState(it.webView) }
    }

    /** Guarda el historial de todas y las destruye (la Activity se va). */
    fun saveAndDestroyAll() {
        entries.values.forEach { e ->
            vm.onTabHibernated(e.tab, saveState(e.webView))
            destroy(e.webView)
        }
        entries.clear()
    }

    private fun hibernate(tabId: Long) {
        // Sin miniatura nueva: ya no está en pantalla; vale la capturada al salir de ella.
        val e = entries.remove(tabId) ?: return
        vm.onTabHibernated(e.tab, saveState(e.webView))
        destroy(e.webView)
    }

    /** Carga [url] en su WebView; si no la tiene (la página se cerró), se crea al volver a pedirla. */
    fun load(tabId: Long, url: String) {
        entries[tabId]?.webView?.loadUrl(url) ?: run { revision++ }
    }

    /** El sistema cerró el proceso de las páginas: esa WebView se descarta. Las demás avisan aparte. */
    private fun onRenderGone(tab: BrowserTab, webView: WebView) {
        if (entries[tab.id]?.webView !== webView) return
        entries.remove(tab.id)
        vm.onTabHibernated(tab, null)
        if (tab.id == activeId) {
            onFullscreen?.invoke(null, null)
            vm.onActivePageGone(tab)
        }
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        revision++
    }

    private fun saveState(webView: WebView): Bundle? =
        Bundle().takeIf { webView.saveState(it) != null }

    private fun destroy(webView: WebView) {
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.destroy()
    }

    private fun create(tab: BrowserTab): WebView {
        val id = tab.id
        lateinit var created: WebView
        val events = object : BrowserEvents {
            override fun onPageStarted(url: String) = vm.onPageStarted(id, url)
            override fun onProgress(progress: Int) { vm.onProgress(id, progress) }
            override fun onTitle(title: String) = vm.onTitle(id, title)
            override fun onIcon(url: String, icon: Bitmap) = vm.onIcon(id, url, icon)
            override fun onHistoryChanged(url: String, canGoBack: Boolean, canGoForward: Boolean) =
                vm.onHistoryChanged(id, url, canGoBack, canGoForward)
            override fun onMessage(text: String) = vm.message(text)
            override fun onDownload(url: String, userAgent: String?, disposition: String?, mime: String?, size: Long) {
                val history = created.copyBackForwardList()
                val current = history.currentItem?.url?.takeIf(::isWebUrl)
                vm.onDownload(id, current, url, userAgent, disposition, mime, size)
            }
            override fun onFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams) =
                activeId == id && this@WebViewPool.onFileChooser?.invoke(callback, params) == true
            override fun onFullscreen(view: View?, callback: WebChromeClient.CustomViewCallback?) {
                if (activeId == id) this@WebViewPool.onFullscreen?.invoke(view, callback) else callback?.onCustomViewHidden()
            }
            override fun onRenderGone() = onRenderGone(tab, created)
            override fun shouldBlockNavigation(url: String, hasGesture: Boolean, isRedirect: Boolean, tappedLink: Boolean) =
                vm.shouldBlockNavigation(id, url, hasGesture, isRedirect, tappedLink)
            override fun onExternalRequest(label: String, launch: () -> Unit) = vm.onExternalRequest(label, launch)
            override fun onNewWindow(url: String, tappedLink: Boolean) = vm.onNewWindow(id, url, tappedLink)
        }
        return createBrowserWebView(context, events) { vm.interceptRequest(id, it) }.also { wv ->
            created = wv
            applyDarkening(wv)
            wv.setOnLongClickListener { longPress(wv) }
            wv.setOnScrollChangeListener { _, _, y, _, oldY ->
                if (y != oldY && activeId == id) {
                    onScrolled?.invoke()
                    onScrollDelta?.invoke(y - oldY, y)
                }
            }
            // Solo observa (devuelve false): los toques siguen llegando a la página.
            wv.setOnTouchListener { _, e ->
                if (activeId == id) {
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> onTouch?.invoke(true)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onTouch?.invoke(false)
                    }
                }
                false
            }
        }
    }

    /**
     * Pulsación larga: en un enlace abre el menú de enlace. Las de imágenes se dejan pasar (false):
     * si se consumen aquí, la página no recibe `contextmenu`, con el que translator.js pide el menú
     * de imagen. Si no lo pide (iconos, marcos), una imagen con enlace muestra el de enlace.
     */
    private fun longPress(webView: WebView): Boolean {
        val hit = webView.hitTestResult
        return when (hit.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                hit.extra?.takeIf(::isWebUrl)?.let(onLinkLongPress)
                hit.extra != null
            }
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val menus = vm.files.imageMenuCount
                webView.postDelayed({
                    if (vm.files.imageMenuCount == menus && activeWebView() === webView) {
                        // extra es la imagen; el href del enlace se pide aparte.
                        val handler = Handler(Looper.getMainLooper()) { msg ->
                            msg.data.getString("url")?.takeIf(::isWebUrl)?.let(onLinkLongPress)
                            true
                        }
                        webView.requestFocusNodeHref(handler.obtainMessage())
                    }
                }, IMAGE_MENU_WAIT_MS)
                false
            }
            else -> false
        }
    }

    private fun isWebUrl(url: String) =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    private companion object {
        const val THUMB_WIDTH = 240
        const val IMAGE_MENU_WAIT_MS = 400L
    }
}
