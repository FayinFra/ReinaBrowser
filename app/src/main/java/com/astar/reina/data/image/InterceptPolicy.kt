package com.astar.reina.data.image

/**
 * Decide si una imagen descargada con OkHttp se entrega a la WebView o si la WebView debe cargarla
 * por su cuenta. Algunos sitios (Cloudflare, anti-hotlink, anti-bots) distinguen a OkHttp de Chrome
 * aunque lleve el mismo User-Agent y las mismas cookies, y responden con un 403 o una página HTML de
 * desafío: entregar eso rompería la imagen. En ese caso el host pasa a «solo WebView» durante la
 * sesión para que el resto de sus imágenes no paguen una petición doble.
 *
 * Lógica pura y segura entre hilos (shouldInterceptRequest corre en varios hilos de la WebView).
 */
class InterceptPolicy(private val maxHosts: Int = 512) {

    enum class Verdict {
        /** Respuesta válida: se entrega a la WebView (y se capturan los bytes). */
        USE,
        /** No se entrega; la WebView repite la petición ella misma. */
        NATIVE,
        /** Como [NATIVE], y además el host deja de interceptarse en esta sesión. */
        NATIVE_HOST,
    }

    private val nativeHosts = LinkedHashSet<String>()

    /** ¿Se intercepta este host o se deja a la WebView? */
    fun shouldIntercept(host: String?): Boolean {
        val key = host?.lowercase() ?: return false
        return synchronized(nativeHosts) { key !in nativeHosts }
    }

    /** Evalúa la respuesta de OkHttp y recuerda el host si el sitio rechaza a OkHttp. */
    fun judge(host: String?, code: Int, contentType: String?): Verdict {
        val verdict = classify(code, contentType)
        if (verdict == Verdict.NATIVE_HOST && host != null) {
            synchronized(nativeHosts) {
                if (nativeHosts.size >= maxHosts) nativeHosts.remove(nativeHosts.first())
                nativeHosts += host.lowercase()
            }
        }
        return verdict
    }

    companion object {
        /** Códigos con los que un sitio suele rechazar a un cliente que no es el navegador. */
        private val REJECTION_CODES = setOf(401, 403, 429, 503)

        fun classify(code: Int, contentType: String?): Verdict {
            val mime = contentType.orEmpty().substringBefore(';').trim().lowercase()
            return when {
                code in REJECTION_CODES -> Verdict.NATIVE_HOST
                code !in 200..299 -> Verdict.NATIVE
                // 200 con HTML/JSON/texto = página de desafío o de error en lugar de la imagen.
                mime.isEmpty() || mime.startsWith("image/") || mime == "application/octet-stream" ||
                    mime == "binary/octet-stream" -> Verdict.USE
                else -> Verdict.NATIVE_HOST
            }
        }
    }
}
