package com.astar.reina.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabDropRulesTest {
    private val lectura = TabGroup(10, "Lectura", GroupColors.PALETTE[0])
    private val recetas = TabGroup(20, "Recetas", GroupColors.PALETTE[1])
    private val lecturaItem = TabItem.Group(lectura, listOf(2, 3))
    private val recetasItem = TabItem.Group(recetas, listOf(5))
    private fun tab(id: Long) = TabItem.Single(id)
    private fun main(dragged: TabItem, over: TabItem?) =
        TabDropRules.action(dragged, over?.let(DropTarget::Card), openGroupSize = null)

    @Test fun looseTabsMakeOrJoinGroups() {
        assertEquals(DropAction.NewGroup(tabId = 1, target = 4), main(tab(1), tab(4)))
        assertEquals(DropAction.AddToGroup(1, lectura), main(tab(1), lecturaItem))
        assertNull(main(tab(1), null))
        assertNull(main(tab(1), tab(1)))
    }

    @Test fun groupsOnlyChangePlace() {
        assertEquals(DropAction.Reorder(listOf(2, 3), listOf(1)), main(lecturaItem, tab(1)))
        assertEquals(DropAction.Reorder(listOf(2, 3), listOf(5)), main(lecturaItem, recetasItem))
        assertNull(main(lecturaItem, lecturaItem))
        assertNull(TabDropRules.action(lecturaItem, DropTarget.OutOfGroup, openGroupSize = null))
    }

    @Test fun insideAGroupTabsReorderOrLeave() {
        assertEquals(DropAction.Reorder(listOf(2), listOf(3)), TabDropRules.action(tab(2), DropTarget.Card(tab(3)), 2))
        assertEquals(DropAction.TakeOut(2, emptiesGroup = false), TabDropRules.action(tab(2), DropTarget.OutOfGroup, 2))
        assertEquals(DropAction.TakeOut(5, emptiesGroup = true), TabDropRules.action(tab(5), DropTarget.OutOfGroup, 1))
        // En la pantalla principal la barra de arriba no hace nada.
        assertNull(TabDropRules.action(tab(1), DropTarget.OutOfGroup, null))
    }

    @Test fun reorderTakesTheTargetsPlace() {
        val order = listOf<Long>(1, 2, 3, 4, 5)
        assertEquals(listOf<Long>(2, 3, 1, 4, 5), TabDropRules.reorder(order, listOf(1), listOf(3)))
        assertEquals(listOf<Long>(1, 4, 2, 3, 5), TabDropRules.reorder(order, listOf(4), listOf(2)))
        // Un grupo se mueve entero y pasa por encima de otro grupo sin partirlo.
        assertEquals(listOf<Long>(3, 4, 1, 2, 5), TabDropRules.reorder(order, listOf(1, 2), listOf(3, 4)))
        assertEquals(listOf<Long>(1, 4, 5, 2, 3), TabDropRules.reorder(order, listOf(4, 5), listOf(2, 3)))
        assertEquals(order, TabDropRules.reorder(order, listOf(1), listOf(9)))
        assertEquals(order, TabDropRules.reorder(order, listOf(1, 2), listOf(2)))
    }

    @Test fun undoRecoversTheOrderAndTheDeletedGroup() {
        val before = TabLayout(listOf(1, 5, 4), mapOf(5L to 20L), listOf(recetas))
        val now = TabLayout(listOf(1, 5, 4), emptyMap(), emptyList())
        assertEquals(before, TabDropRules.restore(before, now))
    }

    @Test fun undoKeepsWhatChangedMeanwhile() {
        val before = TabLayout(listOf(1, 2, 3, 4), mapOf(2L to 10L, 3L to 10L), listOf(lectura))
        // Se añadió la 4, se cerró la 1, se abrió la 6 en el grupo y se cambió el nombre.
        val renamed = lectura.copy(name = "Webtoons")
        val now = TabLayout(listOf(2, 3, 4, 6), mapOf(2L to 10L, 3L to 10L, 4L to 10L, 6L to 10L), listOf(renamed))
        assertEquals(
            TabLayout(listOf(2, 3, 4, 6), mapOf(2L to 10L, 3L to 10L, 6L to 10L), listOf(renamed)),
            TabDropRules.restore(before, now),
        )
    }

    @Test fun undoDoesNotDuplicateAGroupName() {
        val before = TabLayout(listOf(1, 5), mapOf(5L to 20L), listOf(recetas))
        val other = TabGroup(30, "recetas", 0)
        val now = TabLayout(listOf(1, 5), mapOf(1L to 30L), listOf(other))
        assertEquals(TabLayout(listOf(1, 5), emptyMap(), listOf(other)), TabDropRules.restore(before, now))
    }
}
