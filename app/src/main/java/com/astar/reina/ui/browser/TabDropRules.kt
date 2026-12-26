package com.astar.reina.ui.browser

/** Sitio del selector sobre el que se suelta una tarjeta arrastrada. */
sealed interface DropTarget {
    data class Card(val item: TabItem) : DropTarget

    /** La barra de arriba, dentro de un grupo. */
    data object OutOfGroup : DropTarget
}

/** Lo que pasa al soltar. */
sealed interface DropAction {
    /** Diálogo «Grupo nuevo» con las dos pestañas, en el sitio de [target]. */
    data class NewGroup(val tabId: Long, val target: Long) : DropAction
    data class AddToGroup(val tabId: Long, val group: TabGroup) : DropAction

    /** [moving] (una pestaña o un grupo entero) ocupa el sitio de [target]. */
    data class Reorder(val moving: List<Long>, val target: List<Long>) : DropAction

    /** [emptiesGroup]: era la última, así que el grupo desaparece y se avisa antes. */
    data class TakeOut(val tabId: Long, val emptiesGroup: Boolean) : DropAction
}

/** Orden y grupos de las pestañas en un momento dado, para «Deshacer». */
data class TabLayout(val order: List<Long>, val groupOf: Map<Long, Long>, val groups: List<TabGroup>)

/** Reglas puras de arrastrar y soltar en el selector (probadas en unit tests). */
object TabDropRules {
    /**
     * Acción al soltar [dragged] en [target]; null = la tarjeta vuelve a su sitio. [openGroupSize]
     * es el número de pestañas del grupo abierto, o null en la pantalla principal.
     */
    fun action(dragged: TabItem, target: DropTarget?, openGroupSize: Int?): DropAction? {
        if (target == null) return null
        if (target is DropTarget.OutOfGroup) {
            if (openGroupSize == null || dragged !is TabItem.Single) return null
            return DropAction.TakeOut(dragged.tabId, emptiesGroup = openGroupSize <= 1)
        }
        val item = (target as DropTarget.Card).item
        if (item.key == dragged.key) return null
        return when {
            // Los grupos solo cambian de sitio; dentro de un grupo, las pestañas también.
            dragged is TabItem.Group || openGroupSize != null -> DropAction.Reorder(dragged.ids, item.ids)
            item is TabItem.Group -> DropAction.AddToGroup((dragged as TabItem.Single).tabId, item.group)
            else -> DropAction.NewGroup((dragged as TabItem.Single).tabId, (item as TabItem.Single).tabId)
        }
    }

    /**
     * [moving] pasa a ocupar el sitio de [target]: antes de él si venía de más abajo, después si
     * venía de más arriba. Los dos son bloques contiguos de [order].
     */
    fun reorder(order: List<Long>, moving: List<Long>, target: List<Long>): List<Long> {
        val block = order.filter { it in moving }
        val from = order.indexOfFirst { it in moving }
        val to = order.indexOfFirst { it in target }
        if (from < 0 || to < 0 || moving.any { it in target }) return order
        val rest = order.filterNot { it in moving }
        val index = if (from < to) rest.indexOfLast { it in target } + 1 else rest.indexOfFirst { it in target }
        return rest.toMutableList().apply { addAll(index, block) }
    }

    /**
     * Vuelve de [now] a [before]. Lo que cambió entretanto se respeta: las pestañas cerradas no
     * vuelven, las nuevas se quedan (al final) y un grupo editado conserva su edición. Un grupo que
     * desapareció se recupera, salvo que ya haya otro con su nombre.
     */
    fun restore(before: TabLayout, now: TabLayout): TabLayout {
        val alive = now.order.toSet()
        val known = before.order.toSet()
        val current = now.groups.associateBy { it.id }
        val groups = before.groups.mapNotNull { group ->
            current[group.id] ?: group.takeIf { TabGroupRules.validateName(it.name, now.groups) == null }
        } + now.groups.filter { g -> before.groups.none { it.id == g.id } }
        val ids = groups.map { it.id }.toSet()
        val groupOf = before.groupOf.filterKeys { it in alive } + now.groupOf.filterKeys { it !in known }
        return TabLayout(
            before.order.filter { it in alive } + now.order.filter { it !in known },
            groupOf.filterValues { it in ids },
            groups,
        )
    }
}
