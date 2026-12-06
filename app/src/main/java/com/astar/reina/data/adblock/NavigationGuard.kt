package com.astar.reina.data.adblock

import com.astar.reina.core.Sites

/**
 * Decide si una navegación del marco principal (http/https) iniciada por la página se permite.
 * Las que pide el usuario desde Reina (barra, favoritos, atrás/adelante) no pasan por aquí.
 *
 * Reglas, en orden:
 * 1. Destino en la lista de bloqueo (y de otro sitio) → [Verdict.BLOCK_AD].
 * 2. Mismo sitio, primera página, o redirección del servidor (3xx) → permitida.
 * 3. Toque del usuario sobre un enlace → permitida.
 * 4. Sin toque, poco después de otra navegación permitida (acortadores, t.co, «/url?») → permitida.
 * 5. Resto (JS que cambia de sitio al tocar cualquier parte o pasado un rato) → [Verdict.BLOCK_REDIRECT].
 */
class NavigationGuard(
    private val blocklist: () -> DomainBlocklist,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    enum class Verdict { ALLOW, BLOCK_AD, BLOCK_REDIRECT }

    @Volatile
    private var lastAllowedAt = Long.MIN_VALUE / 2

    /** El usuario abrió una dirección desde Reina: abre una cadena de redirecciones permitida. */
    fun noteUserNavigation() {
        lastAllowedAt = clock()
    }

    fun decide(
        currentUrl: String?,
        targetUrl: String,
        hasGesture: Boolean,
        isRedirect: Boolean,
        tappedLink: Boolean,
    ): Verdict {
        val targetHost = Sites.hostOf(targetUrl) ?: return allow()
        val targetSite = Sites.siteOfHost(targetHost)
        val currentSite = currentUrl?.let(Sites::siteOf)
        val sameSite = currentSite != null && currentSite == targetSite

        if (!sameSite && blocklist().isBlocked(targetHost)) return Verdict.BLOCK_AD
        if (currentSite == null || sameSite || isRedirect) return allow()
        if (hasGesture && tappedLink) return allow()
        if (!hasGesture && clock() - lastAllowedAt <= CHAIN_WINDOW_MS) return allow()
        return Verdict.BLOCK_REDIRECT
    }

    private fun allow(): Verdict {
        lastAllowedAt = clock()
        return Verdict.ALLOW
    }

    companion object {
        /** Tiempo tras una navegación permitida en el que se aceptan saltos automáticos de sitio. */
        const val CHAIN_WINDOW_MS = 5_000L
    }
}
