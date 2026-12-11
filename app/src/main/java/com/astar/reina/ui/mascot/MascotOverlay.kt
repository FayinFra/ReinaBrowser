package com.astar.reina.ui.mascot

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.astar.reina.R
import com.astar.reina.domain.model.MascotLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Acciones del menú de la mascota (pulsación larga) y sobre la página activa. */
class MascotActions(
    val onHomeChange: (Float) -> Unit,
    val onDisable: () -> Unit,
    val onOpenSettings: () -> Unit,
    /** ¿Se puede empujar la página activa ahora (cargada, sin teclado, con sitio hacia abajo)? */
    val canPushPage: () -> Boolean,
    /** Desplaza la página activa [dp] hacia abajo con suavidad. */
    val onPushPage: (dp: Float) -> Unit,
    /** Devuelve la página a donde estaba antes del último empujón (sin efecto si no hay). */
    val onReturnPage: () -> Unit,
)

/**
 * La mascota sobre el navegador. Ocupa toda el área de la página pero solo captura los toques
 * sobre su cuerpo; el «suelo» es el borde inferior de esta área (justo encima de la barra), y lo
 * que quede por debajo se recorta, así que se asoma desde detrás de la barra.
 *
 * @param shown false la oculta sin perder su estado (selector de pestañas, teclado abierto).
 * @param toolbarVisible la barra se ve (si se ocultó al desplazar, no hay contador al que ir).
 * @param bookmarked se guardó un favorito (a veces le saca una foto).
 * @param climbFraction fracción de la altura del área hasta la que puede trepar (0 = no trepa).
 */
@Composable
fun MascotOverlay(
    level: MascotLevel,
    home: Float,
    shown: Boolean,
    busy: Boolean,
    tabCount: Int,
    toolbarVisible: Boolean,
    scrolls: Flow<Unit>,
    blocked: Flow<Unit>,
    bookmarked: Flow<Unit>,
    actions: MascotActions,
    modifier: Modifier = Modifier,
    climbFraction: Float = 0f,
) {
    val brain = remember { MascotBrain(level).also { it.restoreHome(home) } }
    LaunchedEffect(level) { brain.level = level }
    LaunchedEffect(home) { brain.restoreHome(home) }

    val sprites = MascotSprites.load()
    val busyNow by rememberUpdatedState(busy)
    val shownNow by rememberUpdatedState(shown)
    val tabsNow by rememberUpdatedState(tabCount)
    val toolbarNow by rememberUpdatedState(toolbarVisible)
    val actionsNow by rememberUpdatedState(actions)
    var frame by remember { mutableStateOf(brain.tick(now())) }
    var counterX by remember { mutableFloatStateOf(0f) }
    // Altura del área menos la de la osita: hasta ahí podría subir con climbFraction = 1.
    var roomDp by remember { mutableFloatStateOf(0f) }
    val climbNow by rememberUpdatedState(climbFraction)

    LaunchedEffect(brain) { scrolls.collect { brain.onScroll(now()) } }
    LaunchedEffect(brain) { blocked.collect { brain.onBlocked(now()) } }
    LaunchedEffect(brain) { bookmarked.collect { brain.onBookmarked(now()) } }
    // Si desaparece a media travesura (desactivada, Activity destruida), la página vuelve a su sitio.
    DisposableEffect(brain) { onDispose { actionsNow.onReturnPage() } }

    // Reloj: a cada fotograma mientras camina; si está quieta, cuatro veces por segundo.
    // Solo con la Activity en primer plano.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(brain, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (brain.needsFrames()) {
                    withFrameMillis { }
                } else {
                    delay(IDLE_TICK_MS)
                }
                frame = brain.tick(
                    now(), busyNow, tabsNow, counterX.takeIf { it > 0f && toolbarNow },
                    page = shownNow && actionsNow.canPushPage(),
                    climbArea = if (shownNow) climbNow * roomDp else 0f,
                )
                when (val command = brain.takePageCommand()) {
                    is PageCommand.Push -> actionsNow.onPushPage(command.dp)
                    PageCommand.Return -> actionsNow.onReturnPage()
                    null -> Unit
                }
            }
        }
    }

    // El rincón cambió (la soltaste en otro sitio o se mudó sola): se guarda.
    LaunchedEffect(frame.home) {
        val fraction = brain.homeFraction()
        if (frame.home > 0f && abs(fraction - home) > 0.005f) actions.onHomeChange(fraction)
    }

    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val lift = remember { Animatable(0f) }
    // Caída desde lo alto (salto o se le acabó la exploración): altura extra que baja con rebote.
    val falling = remember { Animatable(0f) }
    var fallsShown by remember { mutableIntStateOf(frame.falls) }
    LaunchedEffect(frame.falls) {
        if (frame.falls != fallsShown) {
            falling.snapTo(frame.fallFrom)
            fallsShown = frame.falls
            falling.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    var menu by remember { mutableStateOf(false) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val widthDp = maxWidth.value
        val floorDp = maxHeight.value
        LaunchedEffect(floorDp) { roomDp = (floorDp - MascotSprites.STAND_HEIGHT.value).coerceAtLeast(0f) }
        LaunchedEffect(widthDp) {
            brain.setBounds(widthDp, MascotSprites.HALF_WIDTH.value)
            // El contador de pestañas es el cuarto de cinco botones repartidos en la barra.
            counterX = widthDp * COUNTER_FRACTION
            frame = brain.tick(now(), busyNow, tabsNow, counterX.takeIf { toolbarNow })
        }
        if (!shown || !frame.visible) return@BoxWithConstraints

        val sprite = sprites.forPose(frame.pose)
        val x = if (dragging) dragX else frame.x
        val atEdge = frame.pose.atEdge && !dragging
        // Los dibujos del borde van pegados a él; el resto, centrado en su posición.
        val left = when {
            atEdge && frame.edgeRight -> widthDp - sprite.width.value
            atEdge -> 0f
            else -> x - sprite.width.value / 2
        }
        // Hasta que el efecto de la caída arranca, se dibuja desde donde estaba (sin parpadeo).
        val fallExtra = if (frame.falls != fallsShown) frame.fallFrom else falling.value
        val height = if (dragging) 0f else frame.y + fallExtra
        val top = floorDp - sprite.height.value + lift.value - height
        val flip = (frame.pose == MascotPose.WALK && !frame.facingRight) || (atEdge && !frame.edgeRight)
        // Trepando se inclina hacia donde avanza.
        val tilt = -CLIMB_TILT_DEG * frame.slope * if (frame.facingRight) 1f else -1f

        // Pequeño «bote» cada vez que cambia de dibujo.
        val pop = remember { Animatable(1f) }
        LaunchedEffect(frame.pose) {
            if (frame.pose != MascotPose.WALK) {
                pop.snapTo(0.9f)
                pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium))
            }
        }

        Box(
            Modifier
                .offset { IntOffset((left * density.density).roundToInt(), (top * density.density).roundToInt()) }
                .size(sprite.width, sprite.height)
                .graphicsLayer {
                    transformOrigin = when {
                        atEdge && frame.edgeRight -> TransformOrigin(1f, 1f)
                        atEdge -> TransformOrigin(0f, 1f)
                        else -> TransformOrigin(0.5f, 1f)
                    }
                    scaleY = pop.value
                    scaleX = pop.value * if (flip) -1f else 1f
                    rotationZ = tilt
                }
                .semantics { contentDescription = "Mascota" }
                .pointerInput(brain) {
                    detectTapGestures(
                        onTap = { brain.onTap(now()) },
                        onLongPress = { menu = true },
                    )
                }
                .pointerInput(brain) {
                    detectDragGestures(
                        onDragStart = {
                            // Mantener pulsada y mover es agarrarla, no abrir el menú.
                            menu = false
                            // La toma desde la altura (y la x, si se asomaba por un borde) a la que estaba.
                            val fromY = frame.y + falling.value
                            dragX = frame.x.coerceIn(MascotSprites.HALF_WIDTH.value, widthDp - MascotSprites.HALF_WIDTH.value)
                            brain.onGrab(now())
                            frame = brain.tick(now())
                            dragging = true
                            scope.launch {
                                lift.stop()
                                falling.snapTo(0f)
                                lift.snapTo((lift.value - fromY).coerceAtLeast(-(floorDp - MascotSprites.STAND_HEIGHT.value)))
                            }
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dragX = (dragX + amount.x / density.density)
                                .coerceIn(MascotSprites.HALF_WIDTH.value, widthDp - MascotSprites.HALF_WIDTH.value)
                            // No baja del suelo ni sube por encima del área.
                            val maxLift = -(floorDp - MascotSprites.STAND_HEIGHT.value)
                            scope.launch { lift.snapTo((lift.value + amount.y / density.density).coerceIn(maxLift, 0f)) }
                        },
                        onDragEnd = { drop(brain, dragX, scope, lift) { dragging = false } },
                        onDragCancel = { drop(brain, dragX, scope, lift) { dragging = false } },
                    )
                },
        ) {
            SpriteImage(sprite, frame)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Dormir 1 hora") },
                    onClick = { menu = false; brain.snooze(now()); frame = brain.tick(now()) },
                )
                DropdownMenuItem(
                    text = { Text("Nivel de travesuras…") },
                    onClick = { menu = false; actions.onOpenSettings() },
                )
                DropdownMenuItem(
                    text = { Text("Desactivar mascota") },
                    onClick = { menu = false; actions.onDisable() },
                )
            }
        }
    }
}

/** Suelta la mascota: cae hasta el suelo con un pequeño rebote. */
private fun drop(
    brain: MascotBrain,
    x: Float,
    scope: CoroutineScope,
    lift: Animatable<Float, *>,
    onLanded: () -> Unit,
) {
    brain.onDrop(now(), x)
    onLanded()
    scope.launch { lift.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)) }
}

@Composable
private fun SpriteImage(sprite: Sprite, frame: MascotFrame) {
    Canvas(Modifier.fillMaxSize()) {
        val index = if (sprite.frames > 1) {
            Math.floorMod((frame.walked / MascotSprites.WALK_DP_PER_FRAME).toInt(), sprite.frames)
        } else 0
        val fw = sprite.bitmap.width / sprite.frames
        drawImage(
            image = sprite.bitmap,
            srcOffset = IntOffset(index * fw, 0),
            srcSize = IntSize(fw, sprite.bitmap.height),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** Un dibujo de la mascota: imagen suelta o tira de [frames] fotogramas. */
class Sprite(val bitmap: ImageBitmap, val width: Dp, val height: Dp, val frames: Int = 1)

private class MascotSprites(private val byPose: Map<MascotPose, Sprite>) {
    fun forPose(pose: MascotPose): Sprite = byPose.getValue(pose)

    companion object {
        /** Altura de pie en pantalla. */
        val STAND_HEIGHT = 96.dp
        val HALF_WIDTH = 32.dp

        /** Los estados se exportaron con la osita de pie a 384 px. */
        private const val STATE_PX_PER_DP = 384f / 96f

        /** Tira de caminar: 18 fotogramas, osita de 252 px de alto. */
        private const val WALK_FRAMES = 18
        private const val WALK_PX_HEIGHT = 252f

        /** En el video avanza 2,3 px por fotograma (a 252 px de alto): así no patina. */
        const val WALK_DP_PER_FRAME = 2.2976f * 96f / WALK_PX_HEIGHT

        @Composable
        fun load(): MascotSprites {
            fun still(bitmap: ImageBitmap) =
                Sprite(bitmap, (bitmap.width / STATE_PX_PER_DP).dp, (bitmap.height / STATE_PX_PER_DP).dp)

            val idle = ImageBitmap.imageResource(R.drawable.mascot_idle)
            val wave = ImageBitmap.imageResource(R.drawable.mascot_wave)
            val search = ImageBitmap.imageResource(R.drawable.mascot_search)
            val peek = ImageBitmap.imageResource(R.drawable.mascot_peek)
            val sleep = ImageBitmap.imageResource(R.drawable.mascot_sleep)
            val wake = ImageBitmap.imageResource(R.drawable.mascot_wake)
            val surprise = ImageBitmap.imageResource(R.drawable.mascot_surprise)
            val angry = ImageBitmap.imageResource(R.drawable.mascot_angry)
            val laugh = ImageBitmap.imageResource(R.drawable.mascot_laugh)
            val camera = ImageBitmap.imageResource(R.drawable.mascot_camera)
            val blanket = ImageBitmap.imageResource(R.drawable.mascot_blanket)
            val iceCream = ImageBitmap.imageResource(R.drawable.mascot_icecream)
            val iceCreamDrop = ImageBitmap.imageResource(R.drawable.mascot_icecream_drop)
            val backUp = ImageBitmap.imageResource(R.drawable.mascot_back_up)
            val backDown = ImageBitmap.imageResource(R.drawable.mascot_back_down)
            val edge1 = ImageBitmap.imageResource(R.drawable.mascot_edge_1)
            val edge2 = ImageBitmap.imageResource(R.drawable.mascot_edge_2)
            val edge3 = ImageBitmap.imageResource(R.drawable.mascot_edge_3)
            val walk = ImageBitmap.imageResource(R.drawable.mascot_walk)
            return remember(idle, walk) {
                val walkScale = STAND_HEIGHT.value / WALK_PX_HEIGHT
                MascotSprites(
                    mapOf(
                        MascotPose.IDLE to still(idle),
                        MascotPose.WAVE to still(wave),
                        MascotPose.SEARCH to still(search),
                        MascotPose.PEEK to still(peek),
                        MascotPose.SLEEP to still(sleep),
                        MascotPose.WAKE to still(wake),
                        MascotPose.SURPRISE to still(surprise),
                        MascotPose.ANGRY to still(angry),
                        MascotPose.LAUGH to still(laugh),
                        MascotPose.CAMERA to still(camera),
                        MascotPose.BLANKET to still(blanket),
                        MascotPose.ICE_CREAM to still(iceCream),
                        MascotPose.ICE_CREAM_DROP to still(iceCreamDrop),
                        MascotPose.BACK_UP to still(backUp),
                        MascotPose.BACK_DOWN to still(backDown),
                        MascotPose.EDGE_1 to still(edge1),
                        MascotPose.EDGE_2 to still(edge2),
                        MascotPose.EDGE_3 to still(edge3),
                        MascotPose.WALK to Sprite(
                            walk,
                            (walk.width / WALK_FRAMES * walkScale).dp,
                            STAND_HEIGHT,
                            WALK_FRAMES,
                        ),
                    )
                )
            }
        }
    }
}

private fun now(): Long = SystemClock.uptimeMillis()

private const val IDLE_TICK_MS = 250L
private const val COUNTER_FRACTION = 0.667f

/** Inclinación al trepar o bajar en diagonal. */
private const val CLIMB_TILT_DEG = 12f
