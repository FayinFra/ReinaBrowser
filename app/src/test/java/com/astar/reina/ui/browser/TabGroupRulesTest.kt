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

    @Test fun emptyGroupDisappearsAndFilterFallsBack() {
        val groupOf = mapOf(1L to 10L)
        val afterClose = groupOf - 1L
        val groups = TabGroupRules.pruneEmpty(listOf(lectura, recetas), afterClose)
        assertEquals(emptyList<TabGroup>(), groups)
        assertEquals(TabFilter.All, TabGroupRules.resolveFilter(TabFilter.Group(10), groups))
        assertEquals(TabFilter.Ungrouped, TabGroupRules.resolveFilter(TabFilter.Ungrouped, groups))
    }

    @Test fun filtersVisibleTabs() {
        val order = listOf(1L, 2L, 3L)
        val groupOf = mapOf(2L to 10L)
        assertEquals(order, TabGroupRules.visible(order, groupOf, TabFilter.All))
        assertEquals(listOf(1L, 3L), TabGroupRules.visible(order, groupOf, TabFilter.Ungrouped))
        assertEquals(listOf(2L), TabGroupRules.visible(order, groupOf, TabFilter.Group(10)))
    }

    @Test fun arrangeFixesScatteredGroups() {
        val groupOf = mapOf(1L to 10L, 3L to 10L)
        assertEquals(listOf(1L, 3L, 2L, 4L), TabGroupRules.arrange(listOf(1, 2, 3, 4), groupOf))
    }
}
