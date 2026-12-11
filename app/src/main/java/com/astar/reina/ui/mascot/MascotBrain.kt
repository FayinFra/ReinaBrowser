package com.astar.reina.ui.mascot

import com.astar.reina.domain.model.MascotLevel
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/** Dibujo que se muestra. [WALK] es la tira de fotogramas; el resto, imágenes sueltas. */
enum class MascotPose {
    IDLE, WAVE, SEARCH, PEEK, SLEEP, WAKE, SURPRISE, ANGRY, WALK,
    LAUGH, CAMERA, BLANKET, ICE_CREAM, ICE_CREAM_DROP,

    /** De espaldas mirando la página. */
    BACK_UP,

    /** De espaldas con la mirada baja, como siguiendo las líneas. */
    BACK_DOWN,

    /**
     * Asomándose desde fuera de la pantalla por un borde lateral ([MascotFrame.edgeRight]): un
     * ojo, media cara y casi entera. La UI los dibuja pegados a ese borde, no centrados en `x`.
     */
    EDGE_1, EDGE_2, EDGE_3;

    val atEdge: Boolean get() = this == EDGE_1 || this == EDGE_2 || this == EDGE_3
}

/** Orden para la página activa que la UI ejecuta una sola vez (la travesura de empujarla). */
sealed interface PageCommand {
    /** Desplazar la página [dp] hacia abajo, con suavidad. */
    data class Push(val dp: Float) : PageCommand

    /** Devolverla a donde estaba antes del último [Push]. */
    data object Return : PageCommand
}

/**
 * Lo que la UI tiene que dibujar en este instante.
 * @param x centro horizontal en dp, sobre el «suelo» (el borde superior de la barra inferior).
 * @param walked distancia caminada acumulada en dp: elige el fotograma para que los pies no patinen.
 * @param home rincón actual en dp; la UI lo guarda cuando cambia.
 * @param y altura sobre el suelo en dp (trepando).
 * @param slope 1 si sube, -1 si baja y 0 si avanza en horizontal o está quieta: la UI la inclina.
 * @param edgeRight los dibujos del borde ([MascotPose.atEdge]) van en el borde derecho; si no, en
 *   el izquierdo (volteados).
 * @param falls caídas hasta ahora: cuando cambia, la UI la deja caer desde [fallFrom] con rebote.
 */
data class MascotFrame(
    val pose: MascotPose,
    val x: Float,
    val facingRight: Boolean,
    val visible: Boolean,
    val walked: Float,
    val home: Float,
    val y: Float = 0f,
    val slope: Int = 0,
    val edgeRight: Boolean = true,
    val falls: Int = 0,
    val fallFrom: Float = 0f,
)

/**
 * Comportamiento de la mascota, sin Android: el reloj ([now], en ms) y el azar se inyectan, así
 * que todo se prueba en la JVM. La UI llama a [tick] en cada fotograma (o cada poco si está
 * quieta) y avisa de los eventos (toques, arrastre, scroll, bloqueos).
 *
 * Prioridades al elegir el dibujo: agarrada → escondida por scroll → pasos en cola (reacciones,
 * paseos, travesuras) → dormida → buscando (traducción en curso) → reposo.
 *
 * La única travesura que toca el navegador es «leer contigo»: a veces empuja la página un poco,
 * se ríe y la devuelve a su sitio. Las órdenes salen por [takePageCommand]; si algo la
 * interrumpe (un toque, agarrarla, bajar de nivel), la página se devuelve igualmente, salvo que
 * el usuario la haya desplazado: entonces la página es suya y se queda donde la dejó.
 *
 * Explorar (Juguetona y Traviesa): trepa en zigzag por la pantalla, hasta la altura que permite
 * la UI ([tick] `climbArea`), y a veces sale por un borde y se asoma después. Nunca se queda en el
 * aire: si se le acaban los pasos, la desplazas, la agarras o deja de caber, cae al suelo.
 */
class MascotBrain(
    level: MascotLevel,
    private val random: Random = Random.Default,
) {
    var level: MascotLevel = level
        set(value) {
            if (field == value) return
            field = value
            // Al bajar de nivel se cancela cualquier travesura en marcha.
            if (value.ordinal < MascotLevel.PLAYFUL.ordinal) {
                clearQueue()
                if (abs(x - home) > 1f) queue += Step.Walk(home)
            }
        }

    /** Un paso de una secuencia: reacciones, paseos y travesuras se encadenan así. */
    sealed interface Step {
        data class Walk(val to: Float) : Step
        data class Hold(val pose: MascotPose, val ms: Long) : Step
        /** Desaparece [ms] y reaparece en [to] (el escondite). */
        data class Vanish(val to: Float, val ms: Long) : Step
        /** Escondida esperando a que la encuentren. */
        data class Seek(val ms: Long) : Step
        data class SetHome(val to: Float) : Step

        /** Empuja la página [dp] (si sigue siendo buen momento; si no, corta la travesura). */
        data class PushPage(val dp: Float) : Step

        /** Devuelve la página a donde estaba. */
        data object ReturnPage : Step

        /**
         * Avanza en línea recta hasta ([toX], [toY]) caminando: trepa en diagonal, cruza en
         * horizontal a cualquier altura o sale de la pantalla (sin límites de márgenes).
         */
        data class Climb(val toX: Float, val toY: Float) : Step

        /** Salta (o se suelta) hasta el suelo; la UI anima la caída. */
        data object Fall : Step

        /**
         * Fuera de la pantalla [ms]; al terminar queda tras el borde derecho ([right]) o el
         * izquierdo, a la altura [y], lista para asomarse.
         */
        data class Away(val ms: Long, val right: Boolean, val y: Float) : Step
    }

    private var width = 0f
    private var margin = 0f
    private var x = 0f
    var home = 0f
        private set
    private var homeFraction: Float? = null
    private var facingRight = false
    private var walked = 0f

    /** Altura sobre el suelo, en dp. */
    private var y = 0f
    private var edgeRight = true
    private var falls = 0
    private var fallFrom = 0f

    /** Altura máxima permitida ahora (la da la UI en cada [tick], ya ajustada al nivel). */
    private var climbLimit = 0f

    private val queue = ArrayDeque<Step>()
    private var stepStart: Long? = null

    private var held = false
    private var asleep = false
    private var snoozeUntil = 0L
    private var lastActivity: Long? = null
    private var hiddenUntil = 0L
    private val taps = ArrayDeque<Long>()
    private var nextMischiefAt: Long? = null
    private var mischiefs = 0

    /** Travesuras hechas en esta sesión (límite por nivel). */
    val mischiefCount: Int get() = mischiefs
    private var lastTick: Long? = null

    /** Dibujo del fotograma anterior (el helado solo se cae si estaba comiéndolo). */
    private var lastPose: MascotPose? = null

    /** La página está empujada y hay que devolverla. */
    private var pushed = false
    private var pushes = 0
    private var pendingPage: PageCommand? = null

    /** Hasta cuándo el scroll que llega es el de su propio empujón, no el del usuario. */
    private var ownScrollUntil = 0L
    private var lastUserScroll: Long? = null
    private var lastPhotoAt: Long? = null

    /** Veces que empujó la página en esta sesión (límite por nivel). */
    val pushCount: Int get() = pushes

    /** Orden pendiente para la página activa; la UI la recoge tras cada [tick]. */
    fun takePageCommand(): PageCommand? = pendingPage.also { pendingPage = null }

    /** Ancho disponible y medio ancho de la mascota (para no salirse), en dp. */
    fun setBounds(widthDp: Float, marginDp: Float) {
        val first = width == 0f
        width = widthDp
        margin = marginDp.coerceAtMost(widthDp / 2)
        if (first) {
            home = clamp((homeFraction ?: DEFAULT_HOME) * width)
            x = home
        } else {
            home = clamp(home)
            x = clamp(x)
        }
    }

    /** Rincón guardado (fracción del ancho); se aplica al conocer el ancho. */
    fun restoreHome(fraction: Float) {
        homeFraction = fraction
        if (width > 0f && queue.isEmpty() && !held) {
            home = clamp(fraction * width)
            x = home
        }
    }

    fun homeFraction(): Float = if (width > 0f) home / width else homeFraction ?: DEFAULT_HOME

    // ---------- Eventos ----------

    fun onTap(now: Long) {
        touch(now)
        if (asleep) {
            val waking = (queue.firstOrNull() as? Step.Hold)?.pose == MascotPose.WAKE
            if (waking) {
                // Segundo toque mientras se frota los ojos: se despierta de verdad.
                asleep = false
                snoozeUntil = 0L
                replaceQueue(Step.Hold(MascotPose.WAVE, WAVE_MS))
            } else {
                // Despertar gruñón: si no insistes, vuelve a dormirse.
                replaceQueue(Step.Hold(MascotPose.WAKE, WAKE_MS))
            }
            return
        }
        when ((queue.firstOrNull() as? Step.Hold)?.pose) {
            // Con el helado no se distrae: sigue comiendo (y un toque nunca se lo tira).
            MascotPose.ICE_CREAM, MascotPose.ICE_CREAM_DROP -> return
            // La pillaste leyendo: se gira sorprendida y la página vuelve a su sitio. (Si se ríe
            // trepando no está leyendo: saluda desde allí, como con cualquier otro toque.)
            MascotPose.BACK_UP, MascotPose.BACK_DOWN, MascotPose.LAUGH -> if (y == 0f) {
                replaceQueue(Step.Hold(MascotPose.SURPRISE, SURPRISE_MS))
                return
            }
            else -> Unit
        }
        if ((queue.firstOrNull() as? Step.Hold)?.pose?.atEdge == true) {
            // La pillaste asomándose: sale de golpe y saluda.
            while ((queue.firstOrNull() as? Step.Hold)?.pose?.atEdge == true) queue.removeFirst()
            stepStart = null
            val comeOut = queue.firstOrNull()
            if (comeOut is Step.Walk || comeOut is Step.Climb) {
                queue.add(1, Step.Hold(MascotPose.WAVE, WAVE_MS))
            } else {
                queue.addFirst(Step.Hold(MascotPose.WAVE, WAVE_MS))
            }
            return
        }
        if (queue.firstOrNull() is Step.Seek) {
            // La encontraste en el escondite.
            queue.removeFirst()
            stepStart = null
            queue.addFirst(Step.Hold(MascotPose.WAVE, WAVE_MS))
            queue.addFirst(Step.Hold(MascotPose.SURPRISE, SURPRISE_MS))
            return
        }
        taps.addLast(now)
        while (taps.isNotEmpty() && now - taps.first() > ANNOY_WINDOW_MS) taps.removeFirst()
        if (taps.size >= ANNOY_TAPS) {
            taps.clear()
            getAngry()
            return
        }
        if ((queue.firstOrNull() as? Step.Hold)?.pose != MascotPose.WAVE) {
            stepStart = null
            queue.addFirst(Step.Hold(MascotPose.WAVE, WAVE_MS))
        }
    }

    fun onGrab(now: Long) {
        touch(now)
        held = true
        asleep = false
        snoozeUntil = 0L
        clearQueue()
        // La UI la toma desde la altura a la que estaba; al soltarla cae al suelo.
        y = 0f
    }

    /** Soltada en [xDp]: cae al suelo en esa posición. */
    fun onDrop(now: Long, xDp: Float) {
        touch(now)
        held = false
        x = clamp(xDp)
        val inCenter = x > width / 3 && x < width * 2 / 3
        if (level == MascotLevel.NAUGHTY && inCenter) {
            // No le gusta el centro: protesta y se va a su rincón (el borde más cercano).
            val corner = clamp(if (x < width / 2) width * CORNER else width * (1 - CORNER))
            replaceQueue(Step.Hold(MascotPose.ANGRY, ANGRY_MS), Step.Walk(corner), Step.SetHome(corner))
        } else {
            home = x
        }
    }

    /** El usuario está desplazando la página: se esconde tras la barra. */
    fun onScroll(now: Long) {
        // Es su propio empujón: ni se esconde ni cuenta como lectura del usuario.
        if (now < ownScrollUntil) return
        lastUserScroll = now
        if (y > 0f || queue.any(::isExploreStep)) {
            // Estaba explorando: se esconde tras la barra al instante (sin caída que ver) y luego
            // vuelve a su rincón.
            clearQueue()
            y = 0f
            queue += Step.Walk(home)
        }
        if (pushed || queue.any(::isReadingStep)) {
            // El usuario tomó la página: se deja donde la puso y se acaba la lectura compartida.
            pushed = false
            queue.removeAll(::isReadingStep)
            stepStart = null
        }
        hiddenUntil = now + HIDE_AFTER_SCROLL_MS
        if (now >= snoozeUntil) {
            touch(now)
            if (asleep) {
                asleep = false
                queue.clear(); stepStart = null
            }
        }
    }

    /** El bloqueo cortó un anuncio, una redirección o una ventana emergente. */
    fun onBlocked(now: Long) {
        if (asleep || held) return
        touch(now)
        stepStart = null
        queue.addFirst(Step.Hold(MascotPose.SURPRISE, SURPRISE_MS))
    }

    /** «Dormir 1 hora»: duerme y no hace travesuras; un toque doble la despierta antes. */
    fun snooze(now: Long, ms: Long = SNOOZE_MS) {
        snoozeUntil = now + ms
        clearQueue()
        fallAsleep()
    }

    /**
     * Se guardó un favorito: a veces le saca una foto a la página. Como mucho una vez cada
     * [PHOTO_COOLDOWN_MS], para que no se vuelva pesado.
     */
    fun onBookmarked(now: Long) {
        if (asleep || held) return
        val last = lastPhotoAt
        if (last != null && now - last < PHOTO_COOLDOWN_MS) return
        if (random.nextInt(PHOTO_ODDS) != 0) return
        lastPhotoAt = now
        touch(now)
        stepStart = null
        queue.addFirst(Step.Hold(MascotPose.CAMERA, PHOTO_MS))
    }

    // ---------- Reloj ----------

    /**
     * Avanza el comportamiento hasta [now].
     * @param busy hay una traducción en curso (carga de la página o imágenes en cola).
     * @param tabCount pestañas abiertas (la travesura del contador).
     * @param counterX posición del contador de pestañas en dp.
     * @param page hay una página cargada que se puede desplazar hacia abajo y nada lo impide
     *   (teclado, modo «Mejorar»…): es cuando puede leer contigo y empujarla.
     * @param climbArea altura en dp hasta la que podría trepar (0 = no puede); el nivel la reduce
     *   (Juguetona sube menos).
     */
    fun tick(
        now: Long,
        busy: Boolean = false,
        tabCount: Int = 0,
        counterX: Float? = null,
        page: Boolean = false,
        climbArea: Float = 0f,
    ): MascotFrame {
        climbLimit = climbArea * climbFactorFor(level)
        val f = advance(now, busy, tabCount, counterX, page)
        lastPose = f.pose
        return f
    }

    private fun advance(now: Long, busy: Boolean, tabCount: Int, counterX: Float?, page: Boolean): MascotFrame {
        val dt = (now - (lastTick ?: now)).coerceIn(0L, MAX_DT_MS)
        lastTick = now
        if (lastActivity == null) lastActivity = now
        if (nextMischiefAt == null) nextMischiefAt = now + firstMischiefDelay()
        if (busy && now >= snoozeUntil) {
            lastActivity = now
            if (asleep && queue.isEmpty()) asleep = false
        }

        if (held) return frame(MascotPose.SURPRISE)

        val hidden = now < hiddenUntil
        if (!hidden) {
            abortClimbIfTooHigh()
            advanceQueue(now, dt, busy, page)
            // Nunca se queda en el aire ni fuera de la pantalla sin nada que hacer.
            if (queue.isEmpty() && (y > 0f || x != clamp(x))) queue += Step.Walk(home)
        }

        if (asleep && snoozeUntil in 1..now) {
            snoozeUntil = 0L
            asleep = false
            lastActivity = now
        }
        val idleFor = now - (lastActivity ?: now)
        if (!asleep && queue.isEmpty() && !busy && idleFor >= SLEEP_AFTER_MS) fallAsleep()

        if (!asleep && !busy && !hidden && queue.isEmpty()) maybeMischief(now, tabCount, counterX, page)

        if (hidden) {
            // Mientras duerme con «Dormir 1 hora» no se asoma: simplemente no estorba.
            return if (asleep) frame(MascotPose.SLEEP, visible = false) else frame(MascotPose.PEEK)
        }
        val step = queue.firstOrNull()
        return when {
            step is Step.Walk || step is Step.Climb -> frame(MascotPose.WALK)
            step is Step.Away -> frame(MascotPose.IDLE, visible = false)
            step is Step.Hold -> frame(step.pose)
            step is Step.Vanish -> frame(MascotPose.IDLE, visible = false)
            step is Step.Seek -> frame(MascotPose.PEEK)
            asleep -> frame(MascotPose.SLEEP)
            busy -> frame(MascotPose.SEARCH)
            else -> frame(MascotPose.IDLE)
        }
    }

    /** True si la UI debe llamar a [tick] en cada fotograma (camina); si no, basta con poca frecuencia. */
    fun needsFrames(): Boolean = !held && queue.firstOrNull().let { it is Step.Walk || it is Step.Climb }

    private fun advanceQueue(now: Long, dt: Long, busy: Boolean, page: Boolean) {
        // Varios pasos instantáneos pueden resolverse en el mismo tick.
        repeat(MAX_STEPS_PER_TICK) {
            val step = queue.firstOrNull() ?: return
            if (stepStart == null && step is Step.Hold && step.pose == MascotPose.ICE_CREAM_DROP &&
                lastPose != MascotPose.ICE_CREAM
            ) {
                // Regla: el helado solo se cae justo después de estar comiéndolo. Si algo se
                // interpuso (una reacción, esconderse), ese final ya no tiene sentido.
                queue.removeFirst()
                return@repeat
            }
            // Caminar es por el suelo: si estaba arriba, primero salta.
            if (step is Step.Walk && y > 0f) fall()
            val start = stepStart ?: now.also { stepStart = it }
            val done = when (step) {
                is Step.Walk -> walkTowards(step.to, dt)
                is Step.Climb -> climbTowards(step.toX, step.toY, dt)
                is Step.Fall -> { fall(); true }
                is Step.Away -> (now - start >= step.ms).also {
                    if (it) {
                        edgeRight = step.right
                        y = step.y
                        x = if (step.right) width - EMERGE_DP else EMERGE_DP
                    }
                }
                is Step.Hold -> now - start >= step.ms
                is Step.Seek -> now - start >= step.ms
                is Step.Vanish -> (now - start >= step.ms).also { if (it) x = clamp(step.to) }
                is Step.SetHome -> { home = clamp(step.to); true }
                is Step.PushPage -> {
                    if (busy || !page || pushed) {
                        // Ya no es buen momento (traducción, la página cambió…): no empuja.
                        queue.removeAll(::isReadingStep)
                        stepStart = null
                        return
                    }
                    pushed = true
                    pushes++
                    pendingPage = PageCommand.Push(step.dp)
                    ownScrollUntil = now + OWN_SCROLL_MS
                    true
                }
                is Step.ReturnPage -> { givePageBack(now); true }
            }
            if (!done) return
            queue.removeFirst()
            stepStart = null
            if (step is Step.Hold && step.pose == MascotPose.WAKE) {
                // Terminó de frotarse los ojos sin que insistieras: sigue durmiendo.
                return
            }
        }
    }

    /** Devuelve true al llegar. */
    private fun walkTowards(target: Float, dt: Long): Boolean {
        val to = clamp(target)
        val step = WALK_SPEED_DP_PER_S * dt / 1000f
        val distance = to - x
        if (distance != 0f) facingRight = distance > 0
        return if (abs(distance) <= step) {
            walked += abs(distance)
            x = to
            true
        } else {
            x += if (distance > 0) step else -step
            walked += step
            false
        }
    }

    /** Devuelve true al llegar. Sin márgenes: puede salir de la pantalla. */
    private fun climbTowards(toX: Float, toY: Float, dt: Long): Boolean {
        val dx = toX - x
        val dy = toY - y
        val distance = hypot(dx, dy)
        val step = WALK_SPEED_DP_PER_S * dt / 1000f
        if (abs(dx) > 0.01f) facingRight = dx > 0
        return if (distance <= step) {
            walked += distance
            x = toX
            y = toY
            true
        } else {
            x += dx / distance * step
            y += dy / distance * step
            walked += step
            false
        }
    }

    /** Cae al suelo (la UI anima la caída desde [fallFrom]). */
    private fun fall() {
        if (y <= 0f) return
        fallFrom = y
        y = 0f
        falls++
    }

    /**
     * El límite de altura bajó (pasó del inicio a una página, apareció el teclado…) y ya no cabe
     * donde está o a donde iba: se deja caer y vuelve a su rincón.
     */
    private fun abortClimbIfTooHigh() {
        val limit = climbLimit + 1f
        val tooHigh = y > limit || queue.any {
            (it is Step.Climb && it.toY > limit) || (it is Step.Away && it.y > limit)
        }
        if (!tooHigh) return
        clearQueue()
        fall()
        queue += Step.Walk(home)
    }

    private fun getAngry() {
        val steps = mutableListOf<Step>(Step.Hold(MascotPose.ANGRY, ANGRY_MS))
        if (level.ordinal >= MascotLevel.PLAYFUL.ordinal && width > 0f) {
            // Se aleja ofendida y al rato vuelve a su rincón.
            val away = clamp(if (x > width / 2) x - WALK_AWAY_DP else x + WALK_AWAY_DP)
            steps += Step.Walk(away)
            steps += Step.Hold(MascotPose.IDLE, SULK_MS)
            steps += Step.Walk(home)
        }
        replaceQueue(*steps.toTypedArray())
    }

    private fun maybeMischief(now: Long, tabCount: Int, counterX: Float?, page: Boolean) {
        val next = nextMischiefAt ?: return
        if (now < next || width <= 0f) return
        val cooldown = cooldownFor(level) ?: return
        nextMischiefAt = now + jitter(cooldown)
        if (mischiefs >= maxMischiefsFor(level)) return

        // Leer contigo y trepar solo si no acabas de desplazar la página tú.
        val quiet = lastUserScroll?.let { now - it >= READ_QUIET_MS } ?: true
        val options = buildList {
            add(Mischief.WANDER)
            add(Mischief.HIDE_AND_SEEK)
            add(Mischief.ICE_CREAM)
            add(Mischief.PEEK_OUT)
            if (quiet && climbLimit >= CLIMB_MIN_DP) add(Mischief.EXPLORE)
            if (page && quiet) add(Mischief.READ_ALONG)
            if (level == MascotLevel.NAUGHTY && counterX != null && tabCount >= MANY_TABS) add(Mischief.TAB_COUNTER)
        }
        mischiefs++
        when (options[random.nextInt(options.size)]) {
            Mischief.WANDER -> {
                val to = farPoint(minDistance = WANDER_MIN_DP, maxDistance = WANDER_MAX_DP)
                queue += Step.Walk(to)
                queue += Step.Hold(MascotPose.IDLE, random.nextLong(WANDER_REST_MS.first, WANDER_REST_MS.last))
                queue += Step.Walk(home)
            }
            Mischief.HIDE_AND_SEEK -> {
                val to = farPoint(minDistance = width / 3, maxDistance = width)
                queue += Step.Vanish(to, VANISH_MS)
                queue += Step.Seek(SEEK_MS)
                queue += Step.Walk(home)
            }
            Mischief.TAB_COUNTER -> {
                queue += Step.Walk(counterX!!)
                queue += Step.Hold(MascotPose.ANGRY, ANGRY_MS)
                queue += Step.Hold(MascotPose.IDLE, COUNTER_STAY_MS)
                queue += Step.Walk(home)
            }
            Mischief.ICE_CREAM -> {
                queue += Step.Hold(MascotPose.ICE_CREAM, ICE_CREAM_MS)
                // El final triste va pegado al de comer: nunca se encola suelto.
                if (random.nextInt(DROP_ODDS) == 0) queue += Step.Hold(MascotPose.ICE_CREAM_DROP, DROP_MS)
            }
            Mischief.READ_ALONG -> {
                queue += Step.Hold(MascotPose.BACK_UP, READ_UP_MS)
                queue += Step.Hold(MascotPose.BACK_DOWN, READ_DOWN_MS)
                if (pushes < maxPushesFor(level) && random.nextInt(PUSH_ODDS) == 0) {
                    queue += Step.Hold(MascotPose.BACK_UP, PUSH_WINDUP_MS)
                    queue += Step.PushPage(PUSH_DP)
                    queue += Step.Hold(MascotPose.LAUGH, LAUGH_MS)
                    queue += Step.ReturnPage
                }
            }
            Mischief.PEEK_OUT -> {
                // Sale caminando por un lado y al rato se asoma por uno de los dos.
                queue += Step.Climb(offscreenX(random.nextBoolean()), 0f)
                peekBack(random.nextBoolean(), 0f)
                queue += Step.Walk(home)
            }
            Mischief.EXPLORE -> explore()
        }
    }

    private enum class Mischief { WANDER, HIDE_AND_SEEK, TAB_COUNTER, ICE_CREAM, READ_ALONG, PEEK_OUT, EXPLORE }

    /**
     * Explorar: sube en zigzag hasta una pared, descansa y hace algo, y decide al azar si sube
     * más (hasta [maxClimbsFor] subidas) o baja, en zigzag o de un salto. En la pared, a veces
     * sale de la pantalla y se asoma después por un borde, a otra altura.
     *
     * Todo se encola de una vez; [abortClimbIfTooHigh] y [onScroll] la bajan si deja de caber.
     */
    private fun explore() {
        val lo = margin
        val hi = width - margin
        var cx = x
        var cy = y
        var climbs = 0
        var exits = 0

        // La primera vez, a la pared más cercana; para subir más, a cualquiera de las dos.
        fun climb(wallRight: Boolean): Boolean {
            val points = ClimbPlanner.up(cx, cy, climbLimit, lo, hi, wallRight, random)
            if (points.isEmpty()) return false
            points.forEach { queue += Step.Climb(it.x, it.y) }
            cx = points.last().x
            cy = points.last().y
            climbs++
            return true
        }

        if (!climb(wallRight = cx > (lo + hi) / 2)) return
        while (true) {
            queue += Step.Hold(MascotPose.IDLE, random.nextLong(EDGE_REST_MS.first, EDGE_REST_MS.last))
            val atWall = cx <= lo + 0.5f || cx >= hi - 0.5f
            if (atWall && exits == 0 && random.nextInt(EXIT_ODDS) == 0) {
                exits++
                queue += Step.Climb(offscreenX(cx > (lo + hi) / 2), cy)
                // Reaparece a otra altura (si es muy bajita, en el suelo).
                val again = random.nextFloat() * climbLimit
                cy = if (again < ClimbPlanner.LEG_MIN_DP) 0f else again
                cx = peekBack(random.nextBoolean(), cy)
                if (cy == 0f) break
                continue
            }
            queue += Step.Hold(EDGE_ACTIONS[random.nextInt(EDGE_ACTIONS.size)], EDGE_ACTION_MS)
            if (climbs < maxClimbsFor(level) && random.nextBoolean() && climb(random.nextBoolean())) continue
            if (random.nextBoolean()) {
                ClimbPlanner.down(cx, cy, lo, hi, random).forEach { queue += Step.Climb(it.x, it.y) }
            } else {
                queue += Step.Fall
                queue += Step.Hold(MascotPose.SURPRISE, JUMP_MS)
            }
            break
        }
        queue += Step.Walk(home)
    }

    /**
     * Encola el asomarse por un borde: fuera de la pantalla un rato, un ojo, media cara, casi
     * entera, y sale caminando. Devuelve la x a la que sale.
     */
    private fun peekBack(right: Boolean, atY: Float): Float {
        queue += Step.Away(random.nextLong(AWAY_MS.first, AWAY_MS.last), right, atY)
        queue += Step.Hold(MascotPose.EDGE_1, EDGE_1_MS)
        queue += Step.Hold(MascotPose.EDGE_2, EDGE_2_MS)
        queue += Step.Hold(MascotPose.EDGE_3, EDGE_3_MS)
        val out = if (right) width - margin - COME_OUT_DP else margin + COME_OUT_DP
        queue += if (atY > 0f) Step.Climb(out, atY) else Step.Walk(out)
        return out
    }

    /** Del todo fuera de la pantalla, por la derecha o la izquierda. */
    private fun offscreenX(right: Boolean): Float = if (right) width + OUT_DP else -OUT_DP

    private fun isExploreStep(step: Step): Boolean =
        step is Step.Climb || step is Step.Fall || step is Step.Away ||
            (step is Step.Hold && step.pose.atEdge)

    private fun isReadingStep(step: Step): Boolean = when (step) {
        is Step.PushPage, Step.ReturnPage -> true
        is Step.Hold -> step.pose == MascotPose.BACK_UP || step.pose == MascotPose.BACK_DOWN ||
            step.pose == MascotPose.LAUGH
        else -> false
    }

    /** Se tapa con la cobija y se duerme. */
    private fun fallAsleep() {
        asleep = true
        stepStart = null
        queue.addFirst(Step.Hold(MascotPose.BLANKET, BLANKET_MS))
    }

    /** Si la página quedó empujada, la devuelve a su sitio. */
    private fun givePageBack(now: Long?) {
        if (!pushed) return
        pushed = false
        pendingPage = PageCommand.Return
        ownScrollUntil = (now ?: lastTick ?: 0L) + OWN_SCROLL_MS
    }

    /** Vacía la cola; lo que interrumpa una travesura nunca deja la página movida. */
    private fun clearQueue() {
        givePageBack(null)
        queue.clear()
        stepStart = null
    }

    /** Punto al azar a una distancia de [minDistance]–[maxDistance] de la posición actual. */
    private fun farPoint(minDistance: Float, maxDistance: Float): Float {
        val lo = margin
        val hi = width - margin
        val candidates = (0 until 8).map { lo + random.nextFloat() * (hi - lo) }
        return candidates.firstOrNull { abs(it - x) in minDistance..maxDistance }
            ?: candidates.maxBy { abs(it - x) }
    }

    private fun firstMischiefDelay(): Long = (cooldownFor(level) ?: COOLDOWN_PLAYFUL_MS) / 2

    private fun jitter(ms: Long): Long = (ms * (0.75 + random.nextDouble() * 0.5)).toLong()

    private fun replaceQueue(vararg steps: Step) {
        clearQueue()
        queue.addAll(steps)
    }

    private fun touch(now: Long) {
        lastActivity = now
    }

    private fun clamp(v: Float): Float =
        if (width <= 0f) v else v.coerceIn(margin, (width - margin).coerceAtLeast(margin))

    private fun frame(pose: MascotPose, visible: Boolean = true): MascotFrame {
        val slope = (queue.firstOrNull() as? Step.Climb)?.let { c ->
            when {
                pose != MascotPose.WALK -> 0
                c.toY > y + 0.01f -> 1
                c.toY < y - 0.01f -> -1
                else -> 0
            }
        } ?: 0
        return MascotFrame(pose, x, facingRight, visible, walked, home, y, slope, edgeRight, falls, fallFrom)
    }

    companion object {
        const val DEFAULT_HOME = 0.85f
        const val CORNER = 0.15f

        const val WALK_SPEED_DP_PER_S = 26f
        const val WAVE_MS = 1_500L
        const val WAKE_MS = 2_500L
        const val SURPRISE_MS = 1_200L
        const val ANGRY_MS = 2_200L
        const val SULK_MS = 8_000L
        const val WALK_AWAY_DP = 110f
        const val HIDE_AFTER_SCROLL_MS = 1_200L
        const val SLEEP_AFTER_MS = 90_000L
        const val SNOOZE_MS = 60 * 60_000L
        const val ANNOY_TAPS = 5
        const val ANNOY_WINDOW_MS = 4_000L

        const val COOLDOWN_PLAYFUL_MS = 5 * 60_000L
        const val COOLDOWN_NAUGHTY_MS = 2 * 60_000L
        const val MAX_MISCHIEFS_PLAYFUL = 6
        const val MAX_MISCHIEFS_NAUGHTY = 15
        const val MANY_TABS = 8

        const val WANDER_MIN_DP = 60f
        const val WANDER_MAX_DP = 160f
        val WANDER_REST_MS = 4_000L..8_000L
        const val VANISH_MS = 1_500L
        const val SEEK_MS = 20_000L
        const val COUNTER_STAY_MS = 8_000L

        const val BLANKET_MS = 2_000L
        const val ICE_CREAM_MS = 5_000L
        const val DROP_MS = 2_500L
        /** El helado se cae 1 de cada [DROP_ODDS] veces. */
        const val DROP_ODDS = 4

        const val PHOTO_MS = 1_800L
        /** Foto al guardar un favorito: 1 de cada [PHOTO_ODDS] veces, como mucho cada 2 min. */
        const val PHOTO_ODDS = 2
        const val PHOTO_COOLDOWN_MS = 2 * 60_000L

        const val READ_UP_MS = 4_000L
        const val READ_DOWN_MS = 3_000L
        /** Sin scroll del usuario en este rato antes de ponerse a leer contigo. */
        const val READ_QUIET_MS = 5_000L
        /** Termina empujando la página 1 de cada [PUSH_ODDS] lecturas. */
        const val PUSH_ODDS = 3
        const val PUSH_WINDUP_MS = 700L
        /** Unas dos líneas de texto. */
        const val PUSH_DP = 60f
        const val LAUGH_MS = 2_000L
        /** Lo que tarda la página en moverse: el scroll de ese rato es el suyo. */
        const val OWN_SCROLL_MS = 1_000L
        const val MAX_PUSHES_PLAYFUL = 2
        const val MAX_PUSHES_NAUGHTY = 4

        /** Altura mínima disponible para salir a explorar. */
        const val CLIMB_MIN_DP = 100f
        /** Juguetona sube hasta esta fracción de la altura que permite la pantalla. */
        const val CLIMB_FACTOR_PLAYFUL = 0.7f
        const val MAX_CLIMBS_PLAYFUL = 1
        const val MAX_CLIMBS_NAUGHTY = 3
        val EDGE_REST_MS = 3_000L..6_000L
        const val EDGE_ACTION_MS = 2_000L
        /** Lo que hace en la pared antes de decidir (el dibujo de asomarse es sobre la barra). */
        val EDGE_ACTIONS = listOf(MascotPose.WAVE, MascotPose.SEARCH, MascotPose.LAUGH, MascotPose.CAMERA)
        /** En la pared, 1 de cada [EXIT_ODDS] veces se va por el costado. */
        const val EXIT_ODDS = 3
        const val JUMP_MS = 900L
        val AWAY_MS = 3_000L..6_000L
        const val EDGE_1_MS = 1_500L
        const val EDGE_2_MS = 1_500L
        const val EDGE_3_MS = 2_000L
        /** Centro de la osita en el dibujo de casi entera, desde el borde: de ahí sale caminando. */
        const val EMERGE_DP = 4f
        /** Más allá del borde, para salir de la pantalla del todo. */
        const val OUT_DP = 48f
        /** Lo que camina hacia dentro al salir de detrás del borde. */
        const val COME_OUT_DP = 60f

        private const val MAX_DT_MS = 250L
        private const val MAX_STEPS_PER_TICK = 4

        /** Cada cuánto, de media, hace una travesura; null = nunca. */
        fun cooldownFor(level: MascotLevel): Long? = when (level) {
            MascotLevel.OFF, MascotLevel.CALM -> null
            MascotLevel.PLAYFUL -> COOLDOWN_PLAYFUL_MS
            MascotLevel.NAUGHTY -> COOLDOWN_NAUGHTY_MS
        }

        fun climbFactorFor(level: MascotLevel): Float = when (level) {
            MascotLevel.OFF, MascotLevel.CALM -> 0f
            MascotLevel.PLAYFUL -> CLIMB_FACTOR_PLAYFUL
            MascotLevel.NAUGHTY -> 1f
        }

        fun maxClimbsFor(level: MascotLevel): Int = when (level) {
            MascotLevel.OFF, MascotLevel.CALM -> 0
            MascotLevel.PLAYFUL -> MAX_CLIMBS_PLAYFUL
            MascotLevel.NAUGHTY -> MAX_CLIMBS_NAUGHTY
        }

        fun maxPushesFor(level: MascotLevel): Int = when (level) {
            MascotLevel.OFF, MascotLevel.CALM -> 0
            MascotLevel.PLAYFUL -> MAX_PUSHES_PLAYFUL
            MascotLevel.NAUGHTY -> MAX_PUSHES_NAUGHTY
        }

        fun maxMischiefsFor(level: MascotLevel): Int = when (level) {
            MascotLevel.OFF, MascotLevel.CALM -> 0
            MascotLevel.PLAYFUL -> MAX_MISCHIEFS_PLAYFUL
            MascotLevel.NAUGHTY -> MAX_MISCHIEFS_NAUGHTY
        }
    }
}
