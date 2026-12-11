package com.astar.reina.ui.browser

/**
 * Barra inferior que se oculta al desplazar (como Chrome). Lógica pura, en píxeles y con el
 * reloj inyectado (milisegundos).
 *
 * - [offset]: cuánto está bajada la barra (0 = visible, [height] = oculta). Sigue al scroll
 *   px a px: al bajar por la página se va ocultando, al subir vuelve.
 * - Solo cuentan los desplazamientos del usuario: con el dedo en la pantalla o durante el
 *   lanzamiento que sigue al soltarlo ([FLING_WINDOW_MS]). Los de la app (empujón de la mascota,
 *   «Continuar leyendo») no la mueven.
 * - Al terminar el gesto, [settle] la acomoda del todo visible u oculta.
 * - Arriba del todo de la página siempre se ve.
 */
class ToolbarAutoHide {
    /** Alto de la barra (lo que tiene que bajar para ocultarse). */
    var height: Float = 0f
        set(value) {
            field = value.coerceAtLeast(0f)
            offset = offset.coerceAtMost(field)
        }

    var offset: Float = 0f
        private set

    /** Apagado en Ajustes, o en la pantalla de inicio: la barra queda fija. */
    var enabled: Boolean = true
        set(value) {
            field = value
            if (!value && !forcedHidden) offset = 0f
        }

    /**
     * Teclado abierto por un campo de la página (formulario): la barra se queda oculta y el scroll
     * no la mueve. Al quitarlo, la barra vuelve.
     */
    var forcedHidden: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            offset = if (value) height else 0f
            lastDy = 0
        }

    private var touching = false
    private var lastTouchUp = Long.MIN_VALUE / 2
    private var lastDy = 0
    private var resizedAt = Long.MIN_VALUE / 2

    fun onTouchDown() {
        touching = true
    }

    fun onTouchUp(now: Long) {
        touching = false
        lastTouchUp = now
    }

    /** ¿El scroll de este momento lo provoca el usuario (dedo o lanzamiento)? */
    fun isUserScroll(now: Long): Boolean = touching || now - lastTouchUp <= FLING_WINDOW_MS

    /**
     * La página se desplazó [dy] px y quedó en [scrollY]. [programmatic] = lo movió la propia app.
     * Devuelve el nuevo [offset].
     */
    fun onScroll(dy: Int, scrollY: Int, now: Long, programmatic: Boolean = false): Float {
        if (forcedHidden) return height.also { offset = it }
        if (!enabled) return offset
        if (scrollY <= 0) {
            offset = 0f
            return offset
        }
        if (programmatic || !isUserScroll(now) || dy == 0) return offset
        if (now - resizedAt < RESIZE_GRACE_MS) return offset
        lastDy = dy
        offset = (offset + dy).coerceIn(0f, height)
        return offset
    }

    /** Dedo sobre la página: no se acomoda la barra hasta soltarlo. */
    val isTouching: Boolean get() = touching

    /**
     * Posición final al terminar el gesto: oculta si ya bajó más de la mitad, o más de un cuarto
     * si el último movimiento iba hacia abajo; visible en el resto.
     */
    fun settle(): Float {
        if (forcedHidden) return height.also { offset = it }
        if (!enabled || height <= 0f || offset <= 0f) return 0f.also { offset = 0f }
        val threshold = if (lastDy > 0) height * 0.25f else height * 0.5f
        offset = if (offset >= threshold) height else 0f
        return offset
    }

    /** Mostrar ya (página nueva, cambio de pestaña, teclado abierto…). */
    fun show() {
        if (forcedHidden) return
        offset = 0f
        lastDy = 0
    }

    /**
     * La página cambió de alto ([pageFullHeight]). Al crecer estando al final del documento, la
     * WebView recorta su scroll: ese salto no es del usuario y no debe volver a mostrar la barra
     * (si no, encoger y crecer entrarían en bucle).
     */
    fun onPageResized(now: Long) {
        resizedAt = now
    }

    /** Fija el desplazamiento durante una animación. */
    fun animatedTo(value: Float) {
        offset = value.coerceIn(0f, height)
    }

    /**
     * ¿La página debe ocupar también el sitio de la barra? Sí en cuanto empieza a bajar: así no
     * queda un hueco detrás. Solo cambia de tamaño al cruzar el 0 (una relayout por gesto, no
     * una por fotograma).
     */
    val pageFullHeight: Boolean get() = offset > 0f

    companion object {
        /** Tras levantar el dedo, el lanzamiento sigue moviendo la barra este tiempo. */
        const val FLING_WINDOW_MS = 1_500L
        /** Pausa sin scroll tras soltar antes de acomodar la barra. */
        const val SETTLE_DELAY_MS = 120L
        /** Tras cambiar el alto de la página se ignora el scroll este tiempo. */
        const val RESIZE_GRACE_MS = 200L
    }
}
