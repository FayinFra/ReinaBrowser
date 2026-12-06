package com.astar.reina.ui.browser

/** Grupo de pestañas con nombre y color (ARGB) elegidos por el usuario. */
data class TabGroup(val id: Long, val name: String, val color: Int)

/** Qué pestañas muestra el selector. */
sealed interface TabFilter {
    data object All : TabFilter
    data object Ungrouped : TabFilter
    data class Group(val id: Long) : TabFilter
}

enum class GroupNameError { EMPTY, TOO_LONG, DUPLICATE }

/** Resultado de mover pestañas entre grupos: el orden nuevo y la pertenencia nueva (solo agrupadas). */
data class GroupAssignment(val order: List<Long>, val groupOf: Map<Long, Long>)

/**
 * Reglas puras de los grupos de pestañas (probadas en unit tests). Una pestaña pertenece a un
 * grupo como máximo; las de un mismo grupo se mantienen contiguas en el orden global, y un grupo
 * sin pestañas deja de existir.
 */
object TabGroupRules {
    const val MAX_NAME_LENGTH = 30

    fun cleanName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")

    /** Error del nombre [raw] o null si es válido. [except] es el grupo que se renombra. */
    fun validateName(raw: String, groups: List<TabGroup>, except: Long? = null): GroupNameError? {
        val name = cleanName(raw)
        return when {
            name.isEmpty() -> GroupNameError.EMPTY
            name.length > MAX_NAME_LENGTH -> GroupNameError.TOO_LONG
            groups.any { it.id != except && it.name.equals(name, ignoreCase = true) } -> GroupNameError.DUPLICATE
            else -> null
        }
    }

    /**
     * Junta las pestañas de cada grupo donde aparece su primera pestaña, sin cambiar el orden
     * relativo dentro del grupo ni el de las pestañas sin grupo.
     */
    fun arrange(order: List<Long>, groupOf: Map<Long, Long>): List<Long> {
        val members = order.groupBy { groupOf[it] }
        val emitted = HashSet<Long>()
        val result = ArrayList<Long>(order.size)
        for (id in order) {
            val group = groupOf[id]
            if (group == null) result += id
            else if (emitted.add(group)) result += members.getValue(group)
        }
        return result
    }

    /**
     * Pasa [moving] al grupo [group] (null = sin grupo). Al entrar en un grupo que ya tiene
     * pestañas se colocan al final de él; al salir quedan junto al grupo que dejan (antes
     * si eran su primera pestaña, después si no).
     */
    fun assign(order: List<Long>, groupOf: Map<Long, Long>, moving: Collection<Long>, group: Long?): GroupAssignment {
        val movingSet = moving.toSet().intersect(order.toSet())
        val newGroupOf = groupOf.toMutableMap()
        movingSet.forEach { if (group == null) newGroupOf.remove(it) else newGroupOf[it] = group }
        var newOrder = order
        if (group != null) {
            val rest = order.filterNot { it in movingSet }
            val lastMember = rest.indexOfLast { groupOf[it] == group }
            if (lastMember >= 0) {
                newOrder = rest.toMutableList().apply { addAll(lastMember + 1, order.filter { it in movingSet }) }
            }
        }
        return GroupAssignment(arrange(newOrder, newGroupOf), newGroupOf.filterKeys { it in order })
    }

    /** Grupos que aún tienen alguna pestaña. */
    fun pruneEmpty(groups: List<TabGroup>, groupOf: Map<Long, Long>): List<TabGroup> {
        val used = groupOf.values.toSet()
        return groups.filter { it.id in used }
    }

    /** Pestañas que muestra [filter], en el orden global. */
    fun visible(order: List<Long>, groupOf: Map<Long, Long>, filter: TabFilter): List<Long> = when (filter) {
        TabFilter.All -> order
        TabFilter.Ungrouped -> order.filter { groupOf[it] == null }
        is TabFilter.Group -> order.filter { groupOf[it] == filter.id }
    }

    /** El filtro de un grupo que ya no existe vuelve a «Todas». */
    fun resolveFilter(filter: TabFilter, groups: List<TabGroup>): TabFilter =
        if (filter is TabFilter.Group && groups.none { it.id == filter.id }) TabFilter.All else filter
}
