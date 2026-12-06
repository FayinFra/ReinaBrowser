package com.astar.reina.ui.mascot

import com.astar.reina.domain.model.MascotLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MascotBrainTest {
    private val photoGap = MascotBrain.PHOTO_COOLDOWN_MS + 1_000
    private val width = 400f
    private val margin = 40f

    /**
     * Cerebro con reloj manual: [t] avanza con [run]. Guarda las poses mostradas y las órdenes
     * para la página, como haría la UI.
     */
    private class Clock(val brain: MascotBrain) {
        var t = 0L
        var last: MascotFrame = brain.tick(0)
        val poses = mutableListOf<MascotPose>()
        val commands = mutableListOf<PageCommand>()
        fun run(
            ms: Long,
            step: Long = 50,
            busy: Boolean = false,
            tabs: Int = 0,
            counterX: Float? = null,
            page: Boolean = false,
        ): MascotFrame {
            val end = t + ms
            while (t < end) {
                t = minOf(t + step, end)
                last = brain.tick(t, busy, tabs, counterX, page)
                if (poses.lastOrNull() != last.pose) poses += last.pose
                brain.takePageCommand()?.let { commands += it }
            }
            return last
        }

        /** Avanza hasta que aparezca [pose] (o se acabe [maxMs]); true si apareció. */
        fun runUntil(pose: MascotPose, maxMs: Long, page: Boolean = false, busy: Boolean = false): Boolean {
            val end = t + maxMs
            while (t < end) {
                if (run(50, page = page, busy = busy).pose == pose) return true
            }
            return false
        }
    }

    private fun clock(level: MascotLevel, seed: Int = 1, home: Float = 0.85f): Clock {
        val brain = MascotBrain(level, Random(seed))
        brain.restoreHome(home)
        brain.setBounds(width, margin)
        return Clock(brain)
    }

    @Test fun startsAtHomeAndRestsIdle() {
        val c = clock(MascotLevel.CALM, home = 0.5f)
        assertEquals(MascotPose.IDLE, c.run(1_000).pose)
        assertEquals(200f, c.last.x, 0.01f)
        // El rincón se mantiene dentro de los márgenes.
        val edge = clock(MascotLevel.CALM, home = 1f)
        assertEquals(width - margin, edge.last.x, 0.01f)
    }

    @Test fun tapWavesThenReturnsToIdle() {
        val c = clock(MascotLevel.CALM)
        c.brain.onTap(c.t)
        assertEquals(MascotPose.WAVE, c.run(100).pose)
        assertEquals(MascotPose.IDLE, c.run(MascotBrain.WAVE_MS).pose)
    }

    @Test fun searchesWhileBusy() {
        val c = clock(MascotLevel.CALM)
        assertEquals(MascotPose.SEARCH, c.run(500, busy = true).pose)
        assertEquals(MascotPose.IDLE, c.run(500).pose)
    }

    @Test fun hidesWhileScrollingAndComesBack() {
        val c = clock(MascotLevel.CALM)
        c.brain.onScroll(c.t)
        assertEquals(MascotPose.PEEK, c.run(500).pose)
        assertEquals(MascotPose.IDLE, c.run(MascotBrain.HIDE_AFTER_SCROLL_MS).pose)
    }

    @Test fun sleepsAfterInactivityAndWakesGrumpily() {
        val c = clock(MascotLevel.CALM)
        // Primero se tapa con la cobija y luego se duerme.
        assertEquals(MascotPose.BLANKET, c.run(MascotBrain.SLEEP_AFTER_MS + 100, step = 1_000).pose)
        assertEquals(MascotPose.SLEEP, c.run(MascotBrain.BLANKET_MS).pose)
        // Un toque: se frota los ojos y, si no insistes, vuelve a dormirse.
        c.brain.onTap(c.t)
        assertEquals(MascotPose.WAKE, c.run(100).pose)
        assertEquals(MascotPose.SLEEP, c.run(MascotBrain.WAKE_MS).pose)
        // Dos toques: se despierta y saluda.
        c.brain.onTap(c.t)
        c.run(100)
        c.brain.onTap(c.t)
        assertEquals(MascotPose.WAVE, c.run(100).pose)
        assertEquals(MascotPose.IDLE, c.run(MascotBrain.WAVE_MS).pose)
    }

    @Test fun tooManyTapsMakeHerAngry() {
        val calm = clock(MascotLevel.CALM)
        repeat(MascotBrain.ANNOY_TAPS) { calm.brain.onTap(calm.t); calm.run(200) }
        assertEquals(MascotPose.ANGRY, calm.last.pose)
        // Tranquila no se mueve sola: se le pasa sin irse.
        assertEquals(MascotPose.IDLE, calm.run(MascotBrain.ANGRY_MS).pose)
        assertEquals(calm.brain.home, calm.last.x, 0.01f)

        val playful = clock(MascotLevel.PLAYFUL)
        val start = playful.last.x
        repeat(MascotBrain.ANNOY_TAPS) { playful.brain.onTap(playful.t); playful.run(200) }
        assertEquals(MascotPose.ANGRY, playful.last.pose)
        assertEquals(MascotPose.WALK, playful.run(MascotBrain.ANGRY_MS + 100).pose)
        playful.run(5_000)
        assertEquals(start - MascotBrain.WALK_AWAY_DP, playful.last.x, 0.01f)
        // Al rato vuelve a su rincón.
        playful.run(MascotBrain.SULK_MS + 5_000)
        assertEquals(start, playful.last.x, 0.01f)
    }

    @Test fun slowTapsDoNotAnnoy() {
        val c = clock(MascotLevel.PLAYFUL)
        // Un toque cada 1,5 s nunca junta 5 en la ventana de 4 s.
        repeat(MascotBrain.ANNOY_TAPS + 2) { c.brain.onTap(c.t); c.run(1_500) }
        assertNotEquals(MascotPose.ANGRY, c.last.pose)
    }

    @Test fun walkingAdvancesDistanceAtConstantSpeed() {
        val c = clock(MascotLevel.PLAYFUL, home = 0.85f)
        repeat(MascotBrain.ANNOY_TAPS) { c.brain.onTap(c.t) }
        c.run(MascotBrain.ANGRY_MS + 50)
        val before = c.last.walked
        val f = c.run(1_000)
        assertEquals(MascotPose.WALK, f.pose)
        assertFalse(f.facingRight)
        assertEquals(MascotBrain.WALK_SPEED_DP_PER_S, f.walked - before, 1f)
        assertTrue(c.brain.needsFrames())
    }

    @Test fun grabShowsSurpriseAndDropSetsNewHome() {
        val c = clock(MascotLevel.PLAYFUL)
        c.brain.onGrab(c.t)
        assertEquals(MascotPose.SURPRISE, c.run(100).pose)
        c.brain.onDrop(c.t, 200f)
        val f = c.run(100)
        assertEquals(MascotPose.IDLE, f.pose)
        assertEquals(200f, f.x, 0.01f)
        assertEquals(200f, f.home, 0.01f)
        assertEquals(0.5f, c.brain.homeFraction(), 0.001f)
    }

    @Test fun naughtyProtestsWhenDroppedInTheCenter() {
        val c = clock(MascotLevel.NAUGHTY)
        c.brain.onGrab(c.t)
        c.brain.onDrop(c.t, 180f)
        assertEquals(MascotPose.ANGRY, c.run(100).pose)
        c.run(MascotBrain.ANGRY_MS + 10_000)
        // Se fue al borde más cercano y ese es su nuevo rincón.
        assertEquals(width * MascotBrain.CORNER, c.last.x, 0.01f)
        assertEquals(width * MascotBrain.CORNER, c.last.home, 0.01f)
    }

    @Test fun blockedAdSurprisesHer() {
        val c = clock(MascotLevel.CALM)
        c.brain.onBlocked(c.t)
        assertEquals(MascotPose.SURPRISE, c.run(100).pose)
        assertEquals(MascotPose.IDLE, c.run(MascotBrain.SURPRISE_MS).pose)
    }

    @Test fun calmNeverMisbehaves() {
        val c = clock(MascotLevel.CALM)
        // Una hora con actividad (scroll de vez en cuando para que no se duerma).
        repeat(60) {
            c.brain.onScroll(c.t)
            c.run(60_000, step = 500)
            assertEquals(MascotPose.IDLE, c.last.pose)
            assertEquals(c.brain.home, c.last.x, 0.01f)
        }
    }

    @Test fun mischiefFrequencyAndLimitDependOnLevel() {
        fun count(level: MascotLevel, minutes: Int): Int {
            val c = clock(level, seed = 7)
            repeat(minutes * 6) {
                c.brain.onScroll(c.t) // sigue despierta
                c.run(10_000, step = 250)
            }
            return c.brain.mischiefCount
        }
        val playful = count(MascotLevel.PLAYFUL, 30)
        val naughty = count(MascotLevel.NAUGHTY, 30)
        assertTrue("juguetona: $playful", playful in 3..MascotBrain.MAX_MISCHIEFS_PLAYFUL)
        assertTrue("traviesa ($naughty) más que juguetona ($playful)", naughty > playful)
        assertEquals(MascotBrain.MAX_MISCHIEFS_PLAYFUL, count(MascotLevel.PLAYFUL, 240))
        assertEquals(0, count(MascotLevel.CALM, 60))
    }

    @Test fun hideAndSeekCanBeFound() {
        // Busca una semilla cuya primera travesura sea el escondite.
        val seed = (1..50).first { s ->
            val c = clock(MascotLevel.NAUGHTY, seed = s)
            c.run(MascotBrain.COOLDOWN_NAUGHTY_MS / 2 + 100, step = 250)
            !c.last.visible
        }
        val c = clock(MascotLevel.NAUGHTY, seed = seed)
        c.run(MascotBrain.COOLDOWN_NAUGHTY_MS / 2 + 100, step = 250)
        assertFalse(c.last.visible)
        val f = c.run(MascotBrain.VANISH_MS)
        assertEquals(MascotPose.PEEK, f.pose)
        assertTrue(f.x != c.brain.home)
        c.brain.onTap(c.t)
        assertEquals(MascotPose.SURPRISE, c.run(100).pose)
        assertEquals(MascotPose.WAVE, c.run(MascotBrain.SURPRISE_MS).pose)
        assertEquals(MascotPose.WALK, c.run(MascotBrain.WAVE_MS).pose)
    }

    @Test fun naughtyVisitsTheTabCounterWhenThereAreManyTabs() {
        val visited = (1..30).any { s ->
            val c = clock(MascotLevel.NAUGHTY, seed = s)
            c.run(MascotBrain.COOLDOWN_NAUGHTY_MS / 2, step = 250, tabs = 12, counterX = 267f)
            (0 until 60).any {
                c.run(250, tabs = 12, counterX = 267f)
                abs(c.last.x - 267f) < 0.5f && c.last.pose == MascotPose.ANGRY
            }
        }
        assertTrue(visited)
    }

    @Test fun snoozeSleepsAnHourAndIgnoresScroll() {
        val c = clock(MascotLevel.NAUGHTY)
        c.brain.snooze(c.t)
        assertEquals(MascotPose.BLANKET, c.run(100).pose)
        assertEquals(MascotPose.SLEEP, c.run(MascotBrain.BLANKET_MS).pose)
        c.brain.onScroll(c.t)
        val hidden = c.run(100)
        assertFalse(hidden.visible)
        assertEquals(MascotPose.SLEEP, c.run(MascotBrain.HIDE_AFTER_SCROLL_MS).pose)
        assertTrue(c.last.visible)
        // Sin travesuras durante la siesta.
        c.run(MascotBrain.SNOOZE_MS - 10_000, step = 5_000)
        assertEquals(MascotPose.SLEEP, c.last.pose)
        assertEquals(c.brain.home, c.last.x, 0.01f)
    }

    @Test fun loweringTheLevelCancelsMischiefAndGoesHome() {
        val c = clock(MascotLevel.PLAYFUL)
        repeat(MascotBrain.ANNOY_TAPS) { c.brain.onTap(c.t) }
        c.run(MascotBrain.ANGRY_MS + 1_000)
        assertEquals(MascotPose.WALK, c.last.pose)
        c.brain.level = MascotLevel.CALM
        c.run(10_000)
        assertEquals(MascotPose.IDLE, c.last.pose)
        assertEquals(c.brain.home, c.last.x, 0.01f)
    }

    // ---------- Helado ----------

    /** Reloj justo al empezar la primera travesura (Traviesa: a la mitad del intervalo). */
    private fun atFirstMischief(seed: Int, page: Boolean = false): Clock {
        val c = clock(MascotLevel.NAUGHTY, seed = seed)
        c.run(MascotBrain.COOLDOWN_NAUGHTY_MS / 2 + 100, step = 250, page = page)
        return c
    }

    /** Semilla cuya primera travesura es el helado y termina cayéndose ([drops]) o no. */
    private fun iceCreamSeed(drops: Boolean): Int = (1..300).first { s ->
        val c = atFirstMischief(s)
        c.last.pose == MascotPose.ICE_CREAM &&
            (c.run(MascotBrain.ICE_CREAM_MS).pose == MascotPose.ICE_CREAM_DROP) == drops
    }

    @Test fun iceCreamSometimesFallsButOnlyRightAfterEating() {
        var eaten = 0
        var dropped = 0
        for (s in 1..300) {
            val c = atFirstMischief(s)
            c.run(MascotBrain.ICE_CREAM_MS + MascotBrain.DROP_MS + 1_000)
            val i = c.poses.indexOf(MascotPose.ICE_CREAM_DROP)
            if (MascotPose.ICE_CREAM in c.poses) eaten++
            if (i >= 0) {
                dropped++
                assertEquals(MascotPose.ICE_CREAM, c.poses[i - 1])
            }
        }
        // Se cae de vez en cuando, no siempre (1 de cada 4 de media).
        assertTrue("helados: $eaten, caídos: $dropped", dropped in 1 until eaten)
        assertTrue(dropped * 2 < eaten)
    }

    @Test fun dropIsSkippedIfSomethingInterruptsTheEnding() {
        val c = atFirstMischief(iceCreamSeed(drops = true))
        c.run(MascotBrain.ICE_CREAM_MS + 100)
        assertEquals(MascotPose.ICE_CREAM_DROP, c.last.pose)
        // Un bloqueo justo cuando se le cae: tras la sorpresa ya no vuelve al helado caído.
        c.brain.onBlocked(c.t)
        assertEquals(MascotPose.SURPRISE, c.run(100).pose)
        c.run(MascotBrain.SURPRISE_MS + MascotBrain.DROP_MS)
        assertEquals(MascotPose.IDLE, c.last.pose)
        assertEquals(1, c.poses.count { it == MascotPose.ICE_CREAM_DROP })
    }

    @Test fun surpriseWhileEatingResumesEatingBeforeTheDrop() {
        val c = atFirstMischief(iceCreamSeed(drops = true))
        c.brain.onBlocked(c.t)
        c.run(MascotBrain.SURPRISE_MS + 100)
        assertEquals(MascotPose.ICE_CREAM, c.last.pose)
        c.run(MascotBrain.ICE_CREAM_MS)
        assertEquals(MascotPose.ICE_CREAM_DROP, c.last.pose)
    }

    @Test fun tapWhileEatingNeverDropsTheIceCream() {
        val c = atFirstMischief(iceCreamSeed(drops = false))
        repeat(MascotBrain.ANNOY_TAPS + 2) { c.brain.onTap(c.t); c.run(200) }
        // Sigue comiendo: ni saluda, ni se enoja, ni se le cae.
        assertEquals(MascotPose.ICE_CREAM, c.last.pose)
        c.run(MascotBrain.ICE_CREAM_MS)
        assertFalse(MascotPose.ICE_CREAM_DROP in c.poses)
        assertFalse(MascotPose.ANGRY in c.poses)
    }

    // ---------- Leer contigo y empujar la página ----------

    private fun readingSeed(pushes: Boolean): Int = (1..400).first { s ->
        val c = atFirstMischief(s, page = true)
        c.last.pose == MascotPose.BACK_UP && run {
            c.run(MascotBrain.READ_UP_MS + MascotBrain.READ_DOWN_MS + MascotBrain.PUSH_WINDUP_MS + 200, page = true)
            c.commands.isNotEmpty() == pushes
        }
    }

    @Test fun readsAlongPushesThePageLaughsAndGivesItBack() {
        val c = atFirstMischief(readingSeed(pushes = true), page = true)
        // Lo que dura la travesura (y antes de que pasen 90 s sin actividad y se duerma).
        c.run(12_000, page = true)
        assertEquals(
            listOf(MascotPose.BACK_UP, MascotPose.BACK_DOWN, MascotPose.BACK_UP, MascotPose.LAUGH, MascotPose.IDLE),
            c.poses.dropWhile { it != MascotPose.BACK_UP },
        )
        assertEquals(listOf(PageCommand.Push(MascotBrain.PUSH_DP), PageCommand.Return), c.commands)
        assertEquals(1, c.brain.pushCount)
    }

    @Test fun ownScrollDoesNotHideHer() {
        val c = atFirstMischief(readingSeed(pushes = true), page = true)
        assertTrue(c.runUntil(MascotPose.LAUGH, 20_000, page = true))
        // La WebView avisa del scroll que provocó ella: ni se esconde ni corta la risa.
        c.brain.onScroll(c.t)
        assertEquals(MascotPose.LAUGH, c.run(100, page = true).pose)
        c.run(MascotBrain.LAUGH_MS, page = true)
        assertEquals(PageCommand.Return, c.commands.last())
    }

    @Test fun readingWithoutPushLeavesThePageAlone() {
        val c = atFirstMischief(readingSeed(pushes = false), page = true)
        c.run(30_000, page = true)
        assertTrue(MascotPose.BACK_DOWN in c.poses)
        assertFalse(MascotPose.LAUGH in c.poses)
        assertTrue(c.commands.isEmpty())
    }

    @Test fun tapWhileReadingTurnsHerAroundAndReturnsThePage() {
        // De espaldas, antes de empujar: solo se gira sorprendida.
        val before = atFirstMischief(readingSeed(pushes = true), page = true)
        before.brain.onTap(before.t)
        assertEquals(MascotPose.SURPRISE, before.run(100, page = true).pose)
        before.run(20_000, page = true)
        assertTrue(before.commands.isEmpty())

        // Riéndose, con la página empujada: la página vuelve enseguida.
        val after = atFirstMischief(readingSeed(pushes = true), page = true)
        assertTrue(after.runUntil(MascotPose.LAUGH, 20_000, page = true))
        after.brain.onTap(after.t)
        assertEquals(MascotPose.SURPRISE, after.run(100, page = true).pose)
        assertEquals(listOf(PageCommand.Push(MascotBrain.PUSH_DP), PageCommand.Return), after.commands)
        after.run(20_000, page = true)
        assertEquals(2, after.commands.size)
    }

    @Test fun grabbingOrLoweringTheLevelReturnsThePage() {
        val grab = atFirstMischief(readingSeed(pushes = true), page = true)
        assertTrue(grab.runUntil(MascotPose.LAUGH, 20_000, page = true))
        grab.brain.onGrab(grab.t)
        grab.run(100, page = true)
        assertEquals(PageCommand.Return, grab.commands.last())

        val calm = atFirstMischief(readingSeed(pushes = true), page = true)
        assertTrue(calm.runUntil(MascotPose.LAUGH, 20_000, page = true))
        calm.brain.level = MascotLevel.CALM
        calm.run(100, page = true)
        assertEquals(PageCommand.Return, calm.commands.last())
    }

    @Test fun userScrollTakesThePageAndEndsTheReading() {
        val c = atFirstMischief(readingSeed(pushes = true), page = true)
        assertTrue(c.runUntil(MascotPose.LAUGH, 20_000, page = true))
        c.run(MascotBrain.OWN_SCROLL_MS, page = true)
        c.brain.onScroll(c.t)
        c.run(20_000, page = true)
        // La página queda donde la puso el usuario: no hay orden de devolverla.
        assertEquals(listOf<PageCommand>(PageCommand.Push(MascotBrain.PUSH_DP)), c.commands)
        assertEquals(MascotPose.IDLE, c.last.pose)
    }

    @Test fun noPushWhileTranslating() {
        val c = atFirstMischief(readingSeed(pushes = true), page = true)
        // Empieza una traducción mientras lee: no empuja.
        c.run(MascotBrain.READ_UP_MS + MascotBrain.READ_DOWN_MS + 5_000, page = true, busy = true)
        assertTrue(c.commands.isEmpty())
        assertFalse(MascotPose.LAUGH in c.poses)
    }

    @Test fun readsOnlyWithAPageAndNotRightAfterTheUserScrolls() {
        for (s in 1..60) {
            val c = atFirstMischief(s, page = false)
            c.run(20_000)
            assertFalse("semilla $s", MascotPose.BACK_UP in c.poses)
        }
        // Con página, pero acabas de desplazarla tú: tampoco.
        for (s in 1..60) {
            val c = clock(MascotLevel.NAUGHTY, seed = s)
            c.run(MascotBrain.COOLDOWN_NAUGHTY_MS / 2 - 2_000, step = 250, page = true)
            c.brain.onScroll(c.t)
            c.run(4_000, page = true)
            assertFalse("semilla $s", MascotPose.BACK_UP in c.poses)
        }
    }

    @Test fun pushesAreLimitedPerSessionAndNeverWhenCalm() {
        fun pushes(level: MascotLevel, seed: Int): Int {
            val c = clock(level, seed = seed)
            repeat(4 * 60 * 6) { // 4 horas leyendo, con scroll de vez en cuando
                c.run(10_000, step = 250, page = true)
                if (it % 3 == 0) { c.brain.onScroll(c.t); c.run(6_000, step = 250, page = true) }
            }
            return c.brain.pushCount
        }
        for (s in 1..5) {
            assertTrue(pushes(MascotLevel.PLAYFUL, s) <= MascotBrain.MAX_PUSHES_PLAYFUL)
            assertTrue(pushes(MascotLevel.NAUGHTY, s) <= MascotBrain.MAX_PUSHES_NAUGHTY)
            assertEquals(0, pushes(MascotLevel.CALM, s))
        }
    }

    // ---------- Foto al guardar un favorito ----------

    @Test fun photoOnBookmarkIsRandomAndRare() {
        var photos = 0
        for (s in 1..40) {
            val c = clock(MascotLevel.CALM, seed = s)
            c.run(1_000)
            c.brain.onBookmarked(c.t)
            if (c.run(100).pose == MascotPose.CAMERA) {
                photos++
                assertEquals(MascotPose.IDLE, c.run(MascotBrain.PHOTO_MS).pose)
                // Otro favorito al rato: sin foto hasta pasados 2 minutos.
                repeat(10) { c.brain.onBookmarked(c.t); assertNotEquals(MascotPose.CAMERA, c.run(5_000).pose) }
            }
        }
        // Al azar: unas veces sí y otras no.
        assertTrue("fotos: $photos de 40", photos in 8..32)
    }

    @Test fun noPhotoWhileAsleep() {
        val c = clock(MascotLevel.CALM)
        c.brain.snooze(c.t)
        repeat(20) { c.brain.onBookmarked(c.t); c.run(photoGap) }
        assertFalse(MascotPose.CAMERA in c.poses)
    }

    private fun abs(v: Float) = kotlin.math.abs(v)
}
