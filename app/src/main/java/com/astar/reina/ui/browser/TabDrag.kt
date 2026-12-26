package com.astar.reina.ui.browser

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates

/**
 * Arrastre de una tarjeta del selector. La pulsación larga de la tarjeta la levanta ([lift]); el
 * contenedor sigue el dedo ([tabDragGestures]), así que el arrastre continúa aunque la lista se
 * desplace y la tarjeta original deje de existir. Las posiciones son relativas a [root].
 */
@Stable
internal class TabDragState {
    var root: LayoutCoordinates? = null
    var header: LayoutCoordinates? = null
    var grid: LayoutCoordinates? = null
    private val cards = HashMap<String, Pair<TabItem, LayoutCoordinates>>()

    var pointer by mutableStateOf(Offset.Zero)
        private set
    var lifted by mutableStateOf<TabItem?>(null)
        private set

    /** El dedo ya se movió: es un arrastre y no una pulsación larga para abrir el menú. */
    var moved by mutableStateOf(false)
        private set
    var target by mutableStateOf<DropTarget?>(null)
        private set
    var cardSize by mutableStateOf(Size.Zero)
        private set

    /** Del borde de la tarjeta al dedo. */
    var grab = Offset.Zero
        private set

    /** La barra de arriba acepta pestañas (dentro de un grupo). */
    var headerIsTarget = false

    private var pressed = false
    private var liftedAt = Offset.Zero

    val dragging: Boolean get() = lifted != null && moved

    fun place(item: TabItem, coordinates: LayoutCoordinates) {
        cards[item.key] = item to coordinates
    }

    fun forget(key: String) {
        cards.remove(key)
    }

    /** Levanta la tarjeta; false si no hay un dedo en la pantalla (TalkBack abre el menú directamente). */
    fun lift(item: TabItem): Boolean {
        val bounds = cards[item.key]?.second?.let(::boundsOf)
        if (!pressed || bounds == null) return false
        grab = pointer - bounds.topLeft
        cardSize = bounds.size
        liftedAt = pointer
        moved = false
        target = null
        lifted = item
        return true
    }

    fun press(position: Offset) {
        pressed = true
        pointer = position
    }

    fun move(position: Offset, slop: Float) {
        pointer = position
        if (lifted == null) return
        if (!moved && (position - liftedAt).getDistance() > slop) moved = true
        updateTarget()
    }

    /** También al desplazarse la lista bajo el dedo quieto. */
    fun updateTarget() {
        val dragged = lifted
        target = when {
            dragged == null || !moved -> null
            headerIsTarget && pointer.y <= (header?.let(::boundsOf)?.bottom ?: -1f) -> DropTarget.OutOfGroup
            grid?.let(::boundsOf)?.contains(pointer) != true -> null
            else -> cards.values.firstOrNull { (item, coordinates) ->
                item.key != dragged.key && boundsOf(coordinates)?.contains(pointer) == true
            }?.let { DropTarget.Card(it.first) }
        }
    }

    fun end() {
        pressed = false
        lifted = null
        moved = false
        target = null
    }

    /** Cancela el arrastre sin soltar (botón «Atrás»). */
    fun cancel() {
        lifted = null
        moved = false
        target = null
    }

    /** Velocidad de la lista, de -1 (arriba) a 1 (abajo), según lo cerca que esté el dedo de un borde. */
    fun edgePull(zone: Float): Float {
        val bounds = grid?.let(::boundsOf) ?: return 0f
        if (!dragging) return 0f
        return when {
            pointer.y < bounds.top + zone -> -((bounds.top + zone - pointer.y) / zone).coerceAtMost(1f)
            pointer.y > bounds.bottom - zone -> ((pointer.y - bounds.bottom + zone) / zone).coerceAtMost(1f)
            else -> 0f
        }
    }

    private fun boundsOf(coordinates: LayoutCoordinates): Rect? {
        val base = root ?: return null
        if (!base.isAttached || !coordinates.isAttached) return null
        return base.localBoundingBoxOf(coordinates, clipBounds = false)
    }
}

/**
 * Sigue el dedo antes que las tarjetas y la lista (pase inicial). Mientras no haya nada levantado
 * no consume nada: tocar y desplazar funcionan igual.
 */
internal fun Modifier.tabDragGestures(
    drag: TabDragState,
    onDrop: (dragged: TabItem, target: DropTarget?) -> Unit,
    /** Soltó sin mover: se abre el menú de la tarjeta. */
    onHold: (TabItem) -> Unit,
): Modifier = pointerInput(drag) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        drag.press(down.position)
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val cancelled = change.isConsumed // el sistema se quedó con el gesto
                if (drag.lifted != null) event.changes.forEach { it.consume() }
                if (change.pressed) {
                    drag.move(change.position, viewConfiguration.touchSlop)
                    continue
                }
                val item = drag.lifted
                val moved = drag.moved
                val target = drag.target
                drag.end()
                if (item != null && !cancelled) if (moved) onDrop(item, target) else onHold(item)
                break
            }
        } finally {
            drag.end()
        }
    }
}
