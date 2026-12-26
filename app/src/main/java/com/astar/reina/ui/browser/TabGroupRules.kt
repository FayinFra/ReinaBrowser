package com.astar.reina.ui.browser

import java.text.Normalizer

/** Grupo de pestañas con nombre y color (ARGB) elegidos por el usuario. */
data class TabGroup(val id: Long, val name: String, val color: Int)

/** Tarjeta de la pantalla principal del selector: una pestaña suelta o un grupo entero. */
sealed interface TabItem {
    data class Single(val tabId: Long) : TabItem
    data class Group(val group: TabGroup, val tabIds: List<Long>) : TabItem

    /** Identidad de la tarjeta, aunque cambie su contenido. */
    val key: String
        get() = when (this) {
            is Single -> "t$tabId"
            is Group -> "g${group.id}"
        }

    val ids: List<Long>
        get() = when (this) {
            is Single -> listOf(tabId)
            is Group -> tabIds
        }

    operator fun contains(tabId: Long): Boolean = when (this) {
        is Single -> this.tabId == tabId
        is Group -> tabId in tabIds
    }
}

/** Mosaico de una tarjeta de grupo: las pestañas que se ven y cuántas quedan en el «+N» (0 = sin él). */
data class GroupMosaic(val shown: List<Long>, val extra: Int)

/** Texto de una pestaña en el que se busca. */
data class TabText(val id: Long, val title: String, val url: String)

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
    private const val AUTO_NAME = "Grupo"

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

    /** Nombre para un grupo creado sin preguntar: «Grupo», «Grupo 2», «Grupo 3»… el primero libre. */
    fun autoName(groups: List<TabGroup>): String =
        generateSequence(1) { it + 1 }
            .map { if (it == 1) AUTO_NAME else "$AUTO_NAME $it" }
            .first { validateName(it, groups) == null }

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

    /**
     * Posición de una pestaña nueva del grupo [group] (null = sin grupo) abierta desde [opener]:
     * junto a la que la abrió, después de sus otras hijas ([openerOf]). Si la que la abrió no es
     * de ese grupo, al final del grupo, para que ni ella ni el grupo salten de sitio. Sin
     * [opener], al final de todas.
     */
    fun insertionIndex(
        order: List<Long>,
        groupOf: Map<Long, Long>,
        openerOf: Map<Long, Long>,
        opener: Long?,
        group: Long?,
    ): Int {
        if (group != null && opener?.let(groupOf::get) != group) {
            val last = order.indexOfLast { groupOf[it] == group }
            if (last >= 0) return last + 1
        }
        val index = order.indexOf(opener ?: return order.size)
        if (index < 0) return order.size
        var i = index + 1
        while (i < order.size && openerOf[order[i]] == opener) i++
        return i
    }

    /** Grupos que aún tienen alguna pestaña. */
    fun pruneEmpty(groups: List<TabGroup>, groupOf: Map<Long, Long>): List<TabGroup> {
        val used = groupOf.values.toSet()
        return groups.filter { it.id in used }
    }

    /** Tarjetas de la pantalla principal, en el orden global: cada grupo ocupa una sola. */
    fun items(order: List<Long>, groupOf: Map<Long, Long>, groups: List<TabGroup>): List<TabItem> {
        val byId = groups.associateBy { it.id }
        val members = order.groupBy { groupOf[it] }
        val emitted = HashSet<Long>()
        return order.mapNotNull { id ->
            val group = groupOf[id]?.let(byId::get)
            when {
                group == null -> TabItem.Single(id)
                emitted.add(group.id) -> TabItem.Group(group, members.getValue(group.id))
                else -> null
            }
        }
    }

    /** Hasta [MOSAIC_CELLS] pestañas se ven todas; con más, el último hueco es el «+N». */
    fun mosaic(tabIds: List<Long>): GroupMosaic =
        if (tabIds.size <= MOSAIC_CELLS) GroupMosaic(tabIds, 0)
        else GroupMosaic(tabIds.take(MOSAIC_CELLS - 1), tabIds.size - (MOSAIC_CELLS - 1))

    /**
     * Pestañas cuyo título o dirección contiene todas las palabras de [query], sin distinguir
     * mayúsculas ni acentos. El «https://» no cuenta como dirección.
     */
    fun search(tabs: List<TabText>, query: String): List<Long> {
        val words = fold(query).split(' ').filter { it.isNotEmpty() }
        return tabs.filter { tab ->
            val text = fold(tab.title + " " + tab.url.substringAfter("://"))
            words.all { it in text }
        }.map { it.id }
    }

    private fun fold(text: String): String =
        Normalizer.normalize(cleanName(text), Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase()

    /**
     * Devuelve la pestaña cerrada [tabId] a la posición [index] que tenía y a su grupo [group]
     * (null = sin grupo).
     */
    fun reopen(order: List<Long>, groupOf: Map<Long, Long>, tabId: Long, index: Int, group: Long?): GroupAssignment {
        val newOrder = order.toMutableList().apply { add(index.coerceIn(0, size), tabId) }
        val newGroupOf = if (group == null) groupOf - tabId else groupOf + (tabId to group)
        return GroupAssignment(arrange(newOrder, newGroupOf), newGroupOf)
    }

    private const val MOSAIC_CELLS = 4
    private val DIACRITICS = Regex("\\p{Mn}+")
}
