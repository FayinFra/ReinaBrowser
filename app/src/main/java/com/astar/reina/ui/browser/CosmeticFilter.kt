package com.astar.reina.ui.browser

import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.astar.reina.data.adblock.AdBlocker

/** Mantiene registrado el script que oculta huecos de anuncios según la configuración actual. */
class CosmeticFilter(private val webView: WebView) {
    private var handler: ScriptHandler? = null
    private var applied: AdBlockConfig? = null

    /** Se aplica desde la siguiente carga de página. */
    fun apply(config: AdBlockConfig) {
        if (config == applied) return
        applied = config
        handler?.remove()
        handler = null
        if (config.enabled && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            handler = WebViewCompat.addDocumentStartJavaScript(webView, AdBlocker.cosmeticScript(config.exempt), setOf("*"))
        }
    }
}
