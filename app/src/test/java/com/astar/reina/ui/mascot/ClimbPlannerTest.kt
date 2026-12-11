package com.astar.reina.ui.mascot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class ClimbPlannerTest {
    private val lo = 40f
    private val hi = 360f

    private fun checkZigzag(startX: Float, startY: Float, points: List<ClimbPlanner.Point>, up: Boolean) {
        var px = startX
        var py = startY
        var lastDir = 0
        for (p in points) {
            assertTrue("dentro de los bordes: $p", p.x in lo..hi)
            // Cada tramo sube (o baja) de verdad, en diagonal (nunca en vertical) y en zigzag.
            val dy = if (up) p.y - py else py - p.y
            assertTrue("tramo de $dy dp", dy > 0f && dy <= ClimbPlanner.LEG_MAX_DP * 1.2f)
            assertTrue("avanza de lado: ${p.x - px}", abs(p.x - px) >= ClimbPlanner.STRIP_MIN_DP * 0.25f)
            val dir = if (p.x > px) 1 else -1
            assertTrue("cambia de sentido", dir != lastDir)
            lastDir = dir
            px = p.x
            py = p.y
        }
    }

    @Test fun climbsInAZigzagAndEndsAtTheChosenWall() {
        for (seed in 1..300) {
            val r = Random(seed)
            val startX = lo + r.nextFloat() * (hi - lo)
            val wallRight = r.nextBoolean()
            val points = ClimbPlanner.up(startX, 0f, maxY = 300f, lo = lo, hi = hi, wallRight = wallRight, random = r)
            assertTrue(points.size >= 2)
            checkZigzag(startX, 0f, points, up = true)
            points.dropLast(1).zipWithNext().forEach { (a, b) ->
                assertTrue(b.y - a.y >= ClimbPlanner.LEG_MIN_DP * 0.8f)
            }
            assertEquals(if (wallRight) hi else lo, points.last().x, 0f)
            assertTrue(points.last().y in 2 * ClimbPlanner.LEG_MIN_DP..3 * ClimbPlanner.LEG_MAX_DP)
        }
    }

    @Test fun staysNearTheWallInsteadOfCrossingTheScreen() {
        // Desde su rincón (cerca de la pared derecha) zigzaguea en una franja junto a ella.
        repeat(100) { s ->
            val points = ClimbPlanner.up(340f, 0f, 300f, lo, hi, wallRight = true, random = Random(s))
            assertTrue(points.all { hi - it.x <= ClimbPlanner.STRIP_MAX_DP })
        }
    }

    @Test fun neverGoesAboveTheLimit() {
        repeat(50) { s ->
            val points = ClimbPlanner.up(200f, 100f, maxY = 190f, lo = lo, hi = hi, wallRight = true, random = Random(s))
            assertTrue(points.isNotEmpty())
            assertTrue(points.all { it.y <= 190f })
        }
        // Sin sitio para un tramo: no sube.
        assertTrue(ClimbPlanner.up(200f, 150f, 180f, lo, hi, wallRight = true, random = Random(3)).isEmpty())
    }

    @Test fun climbsDownToTheFloorInAZigzag() {
        for (seed in 1..100) {
            val points = ClimbPlanner.down(hi, 230f, lo, hi, Random(seed))
            assertTrue(points.size >= 2)
            checkZigzag(hi, 230f, points, up = false)
            assertEquals(0f, points.last().y, 0f)
        }
        assertTrue(ClimbPlanner.down(200f, 0f, lo, hi, Random(1)).isEmpty())
    }
}
