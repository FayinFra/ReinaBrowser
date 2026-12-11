package com.astar.reina.ui.home

import com.astar.reina.domain.model.HomeBackgroundRotation
import com.astar.reina.domain.model.HomeBackgroundRotation.DAILY
import com.astar.reina.domain.model.HomeBackgroundRotation.EACH_OPEN
import com.astar.reina.domain.model.HomeBackgroundRotation.HOURLY
import com.astar.reina.domain.model.HomeBackgroundRotation.OFF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class HomeBackgroundPickerTest {

    @Test fun nothingWithoutBackgroundsOrWhenOff() {
        assertNull(HomeBackgroundPicker.pick(0, DAILY, 100, null))
        assertNull(HomeBackgroundPicker.pick(5, OFF, 100, null))
        assertEquals(0, HomeBackgroundPicker.pick(1, EACH_OPEN, 100, 0))
        assertEquals(0, HomeBackgroundPicker.pick(1, DAILY, 100, null))
    }

    @Test fun eachRoundShowsEveryBackgroundOnce() {
        for (count in 3..7) {
            for (round in 0L..20L) {
                val seen = (0 until count).map { HomeBackgroundPicker.forPeriod(count, round * count + it) }
                assertEquals("count=$count round=$round", (0 until count).toSet(), seen.toSet())
            }
        }
    }

    @Test fun neverTheSameTwoPeriodsInARow() {
        for (count in 2..6) {
            var last = HomeBackgroundPicker.forPeriod(count, 20_000)
            for (period in 20_001L..20_400L) {
                val now = HomeBackgroundPicker.forPeriod(count, period)
                assertNotEquals("count=$count period=$period", last, now)
                last = now
            }
        }
    }

    @Test fun stableWithinAPeriod() {
        val a = HomeBackgroundPicker.pick(5, DAILY, 20_432, previous = 3)
        val b = HomeBackgroundPicker.pick(5, DAILY, 20_432, previous = null)
        assertEquals(a, b)
    }

    @Test fun eachOpenNeverRepeatsThePrevious() {
        val random = Random(7)
        var previous: Int? = null
        val seen = HashSet<Int>()
        repeat(300) {
            val now = HomeBackgroundPicker.pick(4, EACH_OPEN, 0, previous, random)!!
            assertNotEquals(previous, now)
            seen += now
            previous = now
        }
        assertEquals(setOf(0, 1, 2, 3), seen)
    }

    @Test fun periodsAreLocalDaysOrHours() {
        val dayStart = 20_432L * 86_400
        assertEquals(20_432L, HomeBackgroundPicker.periodOf(DAILY, dayStart))
        assertEquals(20_432L, HomeBackgroundPicker.periodOf(DAILY, dayStart + 86_399))
        assertEquals(20_433L, HomeBackgroundPicker.periodOf(DAILY, dayStart + 86_400))
        assertEquals(20_432L * 24 + 13, HomeBackgroundPicker.periodOf(HOURLY, dayStart + 13 * 3_600 + 59))
        assertEquals(HomeBackgroundPicker.periodOf(DAILY, dayStart), HomeBackgroundPicker.periodOf(HomeBackgroundRotation.EACH_OPEN, dayStart))
    }
}
