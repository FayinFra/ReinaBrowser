package com.astar.reina.ui.mascot

import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import android.webkit.WebView
import java.lang.ref.WeakReference

/**
 * La travesura de la mascota sobre la página: la desplaza un poco con suavidad y luego la
 * devuelve exactamente a donde estaba. Recuerda la WebView que empujó, así que la devuelve
 * aunque entretanto cambie la pestaña activa.
 *
 * Solo mueve el scroll del documento (el de la WebView): en las páginas que desplazan un
 * contenedor propio no hay nada que mover y [canPush] dice que no.
 */
class PagePusher(private val activeWebView: () -> WebView?) {
    private var target: WeakReference<WebView>? = null
    private var startY = 0
    private var animator: ValueAnimator? = null

    /** ¿Está moviendo la página ahora? (ese scroll no es del usuario). */
    val isMoving: Boolean get() = animator?.isRunning == true

    fun canPush(): Boolean = activeWebView()?.canScrollVertically(1) == true

    fun push(px: Int) {
        if (target != null) return // ya hay un empujón sin devolver
        val webView = activeWebView() ?: return
        target = WeakReference(webView)
        startY = webView.scrollY
        animate(webView, px)
    }

    /** Devuelve la página empujada a su posición original; sin efecto si no hay ninguna. */
    fun giveBack() {
        val webView = target?.get()
        target = null
        animator?.cancel()
        animator = null
        if (webView == null || !webView.isAttachedToWindow) return
        val back = startY - webView.scrollY
        if (back != 0) animate(webView, back)
    }

    private fun animate(webView: WebView, dy: Int) {
        animator?.cancel()
        var done = 0
        animator = ValueAnimator.ofInt(0, dy).apply {
            duration = DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val value = it.animatedValue as Int
                webView.scrollBy(0, value - done)
                done = value
            }
            start()
        }
    }

    private companion object {
        const val DURATION_MS = 450L
    }
}
