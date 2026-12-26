package com.astar.reina.ui.browser

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/** Eventos de la WebView hacia la UI/ViewModel. */
interface BrowserEvents {
    fun onPageStarted(url: String)
    fun onProgress(progress: Int)
    fun onTitle(title: String)
    fun onIcon(url: String, icon: Bitmap)
    fun onHistoryChanged(url: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onMessage(text: String)

    /**
     * Navegación http(s) del marco principal iniciada por la página. True = bloquearla
     * (quien implementa avisa al usuario y ofrece abrirla igualmente).
     */
    fun shouldBlockNavigation(url: String, hasGesture: Boolean, isRedirect: Boolean, tappedLink: Boolean): Boolean

    /** La página quiere abrir otra app ([label]); [launch] la abre si el usuario acepta. */
    fun onExternalRequest(label: String, launch: () -> Unit)

    /** La página ofrece un archivo. */
    fun onDownload(url: String, userAgent: String?, disposition: String?, mime: String?, size: Long)

    /** «Elegir archivo» de un formulario. False si no se puede abrir el selector. */
    fun onFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean

    /** Un video pide pantalla completa ([view]) o la deja (null). */
    fun onFullscreen(view: View?, callback: WebChromeClient.CustomViewCallback?)

    /** Android cerró el proceso que dibujaba la página: la WebView ya no sirve. */
    fun onRenderGone()

    /** La página abre una ventana nueva tras un toque (target=_blank, window.open). */
    fun onNewWindow(url: String, tappedLink: Boolean)
}

/**
 * [interceptor] se llama en un hilo de la WebView para cada recurso: sirve imágenes traducidas
 * y captura bytes de imágenes. Null = carga normal.
 */
@SuppressLint("SetJavaScriptEnabled")
fun createBrowserWebView(
    context: Context,
    events: BrowserEvents,
    interceptor: (WebResourceRequest) -> WebResourceResponse?,
): WebView = WebView(context).apply {
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setGeolocationEnabled(false)
        // Ventanas nuevas → pestañas (solo tras un toque: sin él, window.open no llega a onCreateWindow).
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = false
        builtInZoomControls = true
        displayZoomControls = false
        useWideViewPort = true
        loadWithOverviewMode = true
        mediaPlaybackRequiresUserGesture = true
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
        WebSettingsCompat.setSafeBrowsingEnabled(settings, true)
    }

    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            return when (uri.scheme?.lowercase()) {
                "http", "https" ->
                    request.isForMainFrame &&
                        events.shouldBlockNavigation(uri.toString(), request.hasGesture(), request.isRedirect, tappedLink(view))
                "intent" -> {
                    if (request.hasGesture()) handleIntentUri(view, uri, events)
                    true
                }
                "javascript", "file", "content", "data", "blob", "about" -> true
                else -> {
                    // market:, tel:, mailto:… nunca solos: solo tras un toque y preguntando.
                    if (request.hasGesture()) {
                        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
                        askExternal(view, intent, appLabel(intent), events)
                    }
                    true
                }
            }
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            interceptor(request)

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            events.onPageStarted(url)
        }

        // Sin esto, Android cierra la app entera.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            events.onRenderGone()
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            events.onHistoryChanged(url, view.canGoBack(), view.canGoForward())
        }

        override fun onPageFinished(view: WebView, url: String) {
            events.onHistoryChanged(url, view.canGoBack(), view.canGoForward())
        }
    }

    webChromeClient = object : WebChromeClient() {
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (!isUserGesture) return false
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            captureNewWindowUrl(view, tappedLink(view)) { url, tapped -> events.onNewWindow(url, tapped) }
                .let { transport.webView = it }
            resultMsg.sendToTarget()
            return true
        }

        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams) =
            events.onFileChooser(callback, params)

        override fun onShowCustomView(view: View, callback: CustomViewCallback) = events.onFullscreen(view, callback)
        override fun onHideCustomView() = events.onFullscreen(null, null)

        override fun onProgressChanged(view: WebView, newProgress: Int) = events.onProgress(newProgress)
        override fun onReceivedTitle(view: WebView, title: String?) = events.onTitle(title.orEmpty())
        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            val url = view.url ?: return
            if (icon != null) events.onIcon(url, icon)
        }
    }

    setDownloadListener { url, userAgent, disposition, mime, size -> events.onDownload(url, userAgent, disposition, mime, size) }
}

/**
 * WebView temporal que solo sirve para saber a qué dirección va la ventana nueva: la primera
 * navegación se captura, se cancela y la WebView se destruye.
 */
private fun captureNewWindowUrl(opener: WebView, tappedLink: Boolean, onUrl: (String, Boolean) -> Unit): WebView {
    val temp = WebView(opener.context)
    // Handler, no View.post: la WebView temporal nunca se adjunta a la ventana.
    val handler = Handler(Looper.getMainLooper())
    var done = false
    fun finish(url: String?) {
        if (done) return
        done = true
        handler.removeCallbacksAndMessages(null)
        handler.post { temp.stopLoading(); temp.destroy() }
        val u = url ?: return
        if (u.startsWith("https://", ignoreCase = true) || u.startsWith("http://", ignoreCase = true)) onUrl(u, tappedLink)
    }
    temp.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            finish(request.url.toString())
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (url != "about:blank") finish(url)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            finish(null)
            return true
        }
    }
    // Si la ventana nunca navega (about:blank + document.write), se descarta.
    handler.postDelayed({ finish(null) }, NEW_WINDOW_TIMEOUT_MS)
    return temp
}

private const val NEW_WINDOW_TIMEOUT_MS = 5_000L

/** El último toque fue sobre un enlace (no sobre una capa o un botón con JS). */
private fun tappedLink(view: WebView): Boolean = when (view.hitTestResult.type) {
    WebView.HitTestResult.SRC_ANCHOR_TYPE, WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> true
    else -> false
}

private fun handleIntentUri(view: WebView, uri: Uri, events: BrowserEvents) {
    val intent = runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return
    // Endurecer: solo actividades navegables, sin componente/selector explícito.
    intent.addCategory(Intent.CATEGORY_BROWSABLE)
    intent.component = null
    intent.selector = null
    // Si trae versión web, se queda en Reina (sin saltar a la app ni a Play Store).
    val fallback = intent.getStringExtra("browser_fallback_url")
    if (fallback != null && (fallback.startsWith("https://") || fallback.startsWith("http://"))) {
        if (!events.shouldBlockNavigation(fallback, hasGesture = true, isRedirect = false, tappedLink = tappedLink(view))) {
            view.loadUrl(fallback)
        }
        return
    }
    askExternal(view, intent, appLabel(intent), events)
}

private fun askExternal(view: WebView, intent: Intent, label: String, events: BrowserEvents) {
    val context = view.context
    events.onExternalRequest(label) {
        if (!openExternal(context, intent)) events.onMessage("No hay ninguna app para abrir este enlace.")
    }
}

private fun appLabel(intent: Intent): String {
    val data = intent.data
    val playStore = data?.scheme.equals("market", ignoreCase = true) ||
        intent.`package` == "com.android.vending" ||
        data?.host.equals("play.google.com", ignoreCase = true)
    return when {
        playStore -> "Play Store"
        data?.scheme.equals("tel", ignoreCase = true) -> "el teléfono"
        data?.scheme.equals("mailto", ignoreCase = true) -> "el correo"
        else -> "otra aplicación"
    }
}

private fun openExternal(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
