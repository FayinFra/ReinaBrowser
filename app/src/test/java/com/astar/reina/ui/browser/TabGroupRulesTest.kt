package com.astar.reina.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabGroupRulesTest {
    private val lectura = TabGroup(10, "Lectura", GroupColors.PALETTE[0])
    private val recetas = TabGroup(20, "Recetas", GroupColors.PALETTE[1])

    @Test fun validatesNames() {
        val groups = listOf(lectura, recetas)
        assertEquals(GroupNameError.EMPTY, TabGroupRules.validateName("   ", groups))
        assertEquals(GroupNameError.TOO_LONG, TabGroupRules.validateName("x".repeat(31), groups))
        assertEquals(GroupNameError.DUPLICATE, TabGroupRules.validateName("  lectura ", groups))
        assertNull(TabGroupRules.validateName("Patrones", groups))
        // Renombrar un grupo con su mismo nombre (otra capitalización) es válido.
        assertNull(TabGroupRules.validateName("LECTURA", groups, except = 10))
        assertEquals("Mis  recetas".let(TabGroupRules::cleanName), "Mis recetas")
    }

    @Test fun newGroupGathersAtFirstMember() {
        val result = TabGroupRules.assign(listOf(1, 2, 3, 4), emptyMap(), moving = listOf(4, 2), group = 10)
        assertEquals(listOf(1L, 2L, 4L, 3L), result.order)
        assertEquals(mapOf(2L to 10L, 4L to 10L), result.groupOf)
    }

    @Test fun addingToExistingGroupGoesToItsEnd() {
        val groupOf = mapOf(2L to 10L, 3L to 10L)
        val result = TabGroupRules.assign(listOf(1, 2, 3, 4, 5), groupOf, moving = listOf(1), group = 10)
        assertEquals(listOf(2L, 3L, 1L, 4L, 5L), result.order)
        assertEquals(10L, result.groupOf[1L])
    }

    @Test fun movingBetweenGroupsKeepsBothContiguous() {
        val groupOf = mapOf(1L to 10L, 2L to 10L, 3L to 20L, 4L to 20L)
        val result = TabGroupRules.assign(listOf(1, 2, 3, 4), groupOf, moving = listOf(1), group = 20)
        assertEquals(listOf(2L, 3L, 4L, 1L), result.order)
        assertEquals(mapOf(2L to 10L, 3L to 20L, 4L to 20L, 1L to 20L), result.groupOf)
    }

    @Test fun removingFromGroupLeavesTabRightAfterIt() {
        val groupOf = mapOf(2L to 10L, 3L to 10L, 4L to 10L)
        val result = TabGroupRules.assign(listOf(1, 2, 3, 4, 5), groupOf, moving = listOf(3), group = null)
        assertEquals(listOf(1L, 2L, 4L, 3L, 5L), result.order)
        assertNull(result.groupOf[3L])
    }

    @Test fun deletingGroupKeepsTabsUngrouped() {
        val order = listOf(1L, 2L, 3L)
        val groupOf = mapOf(1L to 10L, 2L to 10L, 3L to 20L)
        val members = order.filter { groupOf[it] == 10L }
        val result = TabGroupRules.assign(order, groupOf, members, group = null)
        assertEquals(order, result.order)
        assertEquals(mapOf(3L to 20L), result.groupOf)
        assertEquals(listOf(recetas), TabGroupRules.pruneEmpty(listOf(lectura, recetas), result.groupOf))
    }

    @Test fun emptyGroupDisappears() {
        val groupOf = mapOf(1L to 10L)
        val afterClose = groupOf - 1L
        val groups = TabGroupRules.pruneEmpty(listOf(lectura, recetas), afterClose)
        assertEquals(emptyList<TabGroup>(), groups)
    }

    @Test fun eachGroupIsOneItemInGlobalOrder() {
        val groupOf = mapOf(2L to 10L, 3L to 10L, 5L to 20L)
        val items = TabGroupRules.items(listOf(1, 2, 3, 4, 5), groupOf, listOf(recetas, lectura))
        assertEquals(
            listOf(TabItem.Single(1), TabItem.Group(lectura, listOf(2, 3)), TabItem.Single(4), TabItem.Group(recetas, listOf(5))),
            items,
        )
        assertEquals(1, items.indexOfFirst { 3L in it })
        // Un grupo desconocido no hace desaparecer la pestaña.
        assertEquals(listOf(TabItem.Single(1)), TabGroupRules.items(listOf(1), mapOf(1L to 99L), listOf(lectura)))
    }

    @Test fun mosaicShowsFourOrThreePlusRest() {
        assertEquals(GroupMosaic(listOf(1), 0), TabGroupRules.mosaic(listOf(1)))
        assertEquals(GroupMosaic(listOf(1, 2, 3, 4), 0), TabGroupRules.mosaic(listOf(1, 2, 3, 4)))
        assertEquals(GroupMosaic(listOf(1, 2, 3), 2), TabGroupRules.mosaic(listOf(1, 2, 3, 4, 5)))
    }

    @Test fun searchIgnoresCaseAccentsAndScheme() {
        val tabs = listOf(
            TabText(1, "Pan de plátano fácil", "https://recetas.example/pan"),
            TabText(2, "Episode 12", "https://www.webtoons.com/en/romance"),
            TabText(3, "신의 탑", "https://comic.naver.com/list"),
        )
        assertEquals(listOf(1L), TabGroupRules.search(tabs, "PLATANO pan"))
        assertEquals(listOf(2L), TabGroupRules.search(tabs, " webtoons  12 "))
        assertEquals(listOf(3L), TabGroupRules.search(tabs, "신의"))
        assertEquals(emptyList<Long>(), TabGroupRules.search(tabs, "https"))
        assertEquals(emptyList<Long>(), TabGroupRules.search(tabs, "platano webtoons"))
    }

    @Test fun reopenRestoresPositionAndGroup() {
        val groupOf = mapOf(2L to 10L, 4L to 10L)
        val inGroup = TabGroupRules.reopen(listOf(1, 2, 4, 5), groupOf, tabId = 3, index = 2, group = 10)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), inGroup.order)
        assertEquals(10L, inGroup.groupOf[3L])
        // Se cerraron otras entretanto: el índice ya no existe.
        val atEnd = TabGroupRules.reopen(listOf(1), emptyMap(), tabId = 3, index = 7, group = null)
        assertEquals(listOf(1L, 3L), atEnd.order)
        assertNull(atEnd.groupOf[3L])
    }

    @Test fun newTabInGroupFromOutsideGoesToItsEnd() {
        val order = listOf(1L, 2L, 3L, 4L)
        val groupOf = mapOf(2L to 10L, 3L to 10L)
        // Desde la 1 (sin grupo, antes del grupo) y desde la 4 (después): siempre tras la 3.
        assertEquals(3, TabGroupRules.insertionIndex(order, groupOf, emptyMap(), opener = 1, group = 10))
        assertEquals(3, TabGroupRules.insertionIndex(order, groupOf, emptyMap(), opener = 4, group = 10))
        assertEquals(3, TabGroupRules.insertionIndex(order, groupOf, emptyMap(), opener = null, group = 10))
    }

    @Test fun newTabGoesNextToItsOpenerAndSiblings() {
        val order = listOf(1L, 2L, 3L, 4L)
        val groupOf = mapOf(1L to 10L, 2L to 10L, 3L to 10L)
        assertEquals(1, TabGroupRules.insertionIndex(order, groupOf, emptyMap(), opener = 1, group = 10))
        assertEquals(2, TabGroupRules.insertionIndex(order, groupOf, mapOf(2L to 1L), opener = 1, group = 10))
        // Sin grupo o sin pestaña de origen conocida.
        assertEquals(4, TabGroupRules.insertionIndex(order, emptyMap(), emptyMap(), opener = null, group = null))
        assertEquals(4, TabGroupRules.insertionIndex(order, emptyMap(), emptyMap(), opener = 99, group = null))
    }

    @Test fun arrangeFixesScatteredGroups() {
        val groupOf = mapOf(1L to 10L, 3L to 10L)
        assertEquals(listOf(1L, 3L, 2L, 4L), TabGroupRules.arrange(listOf(1, 2, 3, 4), groupOf))
    }

    @Test fun autoNameTakesTheFirstFreeOne() {
        fun groups(vararg names: String) = names.mapIndexed { i, n -> TabGroup(i + 1L, n, 0) }
        assertEquals("Grupo", TabGroupRules.autoName(emptyList()))
        assertEquals("Grupo 2", TabGroupRules.autoName(groups("Recetas", "GRUPO")))
        assertEquals("Grupo 2", TabGroupRules.autoName(groups("Grupo", "Grupo 3")))
    }
}
