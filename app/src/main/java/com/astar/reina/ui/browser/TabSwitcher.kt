package com.astar.reina.ui.browser

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astar.reina.core.UrlResolver
import com.astar.reina.ui.theme.LocalReinaColors

/** Operaciones sobre los grupos de pestañas que ofrece el selector. */
class TabGroupActions(
    /** Crea el grupo y devuelve su id (null si el nombre no vale). */
    val create: (name: String, color: Int, tabIds: Collection<Long>) -> Long?,
    /** Cambia nombre y color; false si el nombre no vale. */
    val edit: (groupId: Long, name: String, color: Int) -> Boolean,
    val add: (groupId: Long, tabIds: Collection<Long>) -> Unit,
    val remove: (tabId: Long) -> Unit,
    val delete: (groupId: Long) -> Unit,
)

/** Selección múltiple de pestañas: para un grupo nuevo ([target] null) o para añadir a [target]. */
private data class TabSelection(val target: Long?, val ids: Set<Long>)

/** Diálogo de grupo abierto: grupo nuevo con [tabIds], o editar [group]. */
private sealed interface GroupNaming {
    data class New(val tabIds: Set<Long>) : GroupNaming
    data class Edit(val group: TabGroup) : GroupNaming
}

/**
 * Selector de pestañas a pantalla completa: chips para filtrar por grupo y cuadrícula de
 * tarjetas con miniatura. La pulsación larga en una tarjeta la añade o quita de un grupo.
 */
@Composable
fun TabSwitcher(
    tabs: List<BrowserTab>,
    activeId: Long?,
    groups: List<TabGroup>,
    groupOf: Map<Long, Long>,
    onSelect: (Long) -> Unit,
    onClose: (Long) -> Unit,
    onNewTab: (group: Long?) -> Unit,
    onCloseAll: () -> Unit,
    onDismiss: () -> Unit,
    groupActions: TabGroupActions,
) {
    val colors = LocalReinaColors.current
    var menu by remember { mutableStateOf(false) }
    var confirmCloseAll by remember { mutableStateOf(false) }
    var chosenFilter by remember { mutableStateOf<TabFilter>(TabFilter.All) }
    var selection by remember { mutableStateOf<TabSelection?>(null) }
    var naming by remember { mutableStateOf<GroupNaming?>(null) }
    var pickGroupFor by remember { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf<TabGroup?>(null) }

    val filter = TabGroupRules.resolveFilter(chosenFilter, groups)
    val currentGroup = (filter as? TabFilter.Group)?.let { f -> groups.firstOrNull { it.id == f.id } }
    val byId = tabs.associateBy { it.id }
    val order = tabs.map { it.id }
    val sel = selection
    val shown = when {
        sel == null -> TabGroupRules.visible(order, groupOf, filter)
        sel.target == null -> order
        else -> order.filter { groupOf[it] != sel.target }
    }.mapNotNull(byId::get)

    val grid = rememberLazyGridState()
    LaunchedEffect(Unit) {
        val index = tabs.indexOfFirst { it.id == activeId }
        if (index > 0) grid.scrollToItem(index)
    }

    Box(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            if (sel != null) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selection = null }) { Icon(Icons.Rounded.Close, "Cancelar selección", tint = colors.ink) }
                    Column(Modifier.weight(1f)) {
                        Text(
                            when (sel.ids.size) { 0 -> "Elige pestañas"; 1 -> "1 seleccionada"; else -> "${sel.ids.size} seleccionadas" },
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                        )
                        val targetName = sel.target?.let { t -> groups.firstOrNull { it.id == t }?.name }
                        Text(
                            if (targetName != null) "Añadir a «$targetName»" else "Grupo nuevo",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                    }
                    TextButton(
                        enabled = sel.ids.isNotEmpty(),
                        onClick = {
                            val target = sel.target
                            if (target == null) naming = GroupNaming.New(sel.ids)
                            else groupActions.add(target, sel.ids)
                            selection = null
                        },
                    ) { Text(if (sel.target == null) "Siguiente" else "Añadir") }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = colors.ink) }
                    Text(
                        if (shown.size == 1) "1 pestaña" else "${shown.size} pestañas",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Más opciones", tint = colors.ink) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (currentGroup != null) {
                                DropdownMenuItem(
                                    text = { Text("Añadir pestañas") },
                                    leadingIcon = { Icon(Icons.Rounded.Add, null) },
                                    enabled = tabs.any { groupOf[it.id] != currentGroup.id },
                                    onClick = { menu = false; selection = TabSelection(currentGroup.id, emptySet()) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Editar grupo") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                    onClick = { menu = false; naming = GroupNaming.Edit(currentGroup) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Eliminar grupo") },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                    onClick = { menu = false; confirmDelete = currentGroup },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Nuevo grupo") },
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                                onClick = { menu = false; selection = TabSelection(null, emptySet()) },
                            )
                            DropdownMenuItem(
                                text = { Text("Cerrar todas las pestañas") },
                                leadingIcon = { Icon(Icons.Rounded.Close, null) },
                                onClick = { menu = false; confirmCloseAll = true },
                            )
                        }
                    }
                }
                GroupChips(
                    tabs = order,
                    groups = groups,
                    groupOf = groupOf,
                    filter = filter,
                    onFilter = { chosenFilter = it },
                    onNewGroup = { selection = TabSelection(null, emptySet()) },
                )
            }
            if (shown.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (sel != null) "Todas las pestañas ya están en este grupo" else "No hay pestañas sin grupo",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = grid,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(shown, key = { it.id }) { tab ->
                        val groupId = groupOf[tab.id]
                        TabCard(
                            tab = tab,
                            active = tab.id == activeId,
                            groupLabel = if (filter == TabFilter.All && sel == null) groups.firstOrNull { it.id == groupId } else null,
                            selected = sel?.let { tab.id in it.ids },
                            grouped = groupId != null,
                            onClick = {
                                if (sel != null) {
                                    selection = sel.copy(ids = if (tab.id in sel.ids) sel.ids - tab.id else sel.ids + tab.id)
                                } else onSelect(tab.id)
                            },
                            onClose = { onClose(tab.id) },
                            onAddToGroup = { pickGroupFor = tab.id },
                            onRemoveFromGroup = { groupActions.remove(tab.id) },
                        )
                    }
                }
            }
        }
        if (sel == null) {
            ExtendedFloatingActionButton(
                onClick = { onNewTab(currentGroup?.id) },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(if (currentGroup != null) "Nueva pestaña en el grupo" else "Nueva pestaña") },
                containerColor = colors.newTab,
                contentColor = colors.ink,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
            )
        }
    }

    if (confirmCloseAll) {
        AlertDialog(
            onDismissRequest = { confirmCloseAll = false },
            title = { Text("¿Cerrar todas las pestañas?") },
            text = {
                val groupsNote = if (groups.isNotEmpty()) " Los grupos también se eliminan." else ""
                Text("Se cerrarán ${tabs.size} pestañas.$groupsNote Tus favoritos y «Continuar leyendo» no cambian.")
            },
            confirmButton = { TextButton(onClick = { confirmCloseAll = false; onCloseAll() }) { Text("Cerrar todas") } },
            dismissButton = { TextButton(onClick = { confirmCloseAll = false }) { Text("Cancelar") } },
        )
    }

    confirmDelete?.let { group ->
        val count = groupOf.count { it.value == group.id }
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("¿Eliminar «${group.name}»?") },
            text = {
                Text(
                    if (count == 1) "La pestaña del grupo no se cierra: pasa a «Sin grupo»."
                    else "Sus $count pestañas no se cierran: pasan a «Sin grupo».",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = null; groupActions.delete(group.id) }) { Text("Eliminar grupo") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancelar") } },
        )
    }

    pickGroupFor?.let { tabId ->
        PickGroupDialog(
            groups = groups.filter { it.id != groupOf[tabId] },
            onPick = { groupActions.add(it.id, listOf(tabId)); pickGroupFor = null },
            onNewGroup = { naming = GroupNaming.New(setOf(tabId)); pickGroupFor = null },
            onDismiss = { pickGroupFor = null },
        )
    }

    naming?.let { n ->
        when (n) {
            is GroupNaming.New -> GroupDialog(
                title = "Grupo nuevo",
                confirmLabel = "Crear",
                initialName = "",
                initialColor = GroupColors.firstFree(groups.map { it.color }),
                groups = groups,
                except = null,
                onConfirm = { name, color ->
                    val id = groupActions.create(name, color, n.tabIds)
                    if (id != null) {
                        chosenFilter = TabFilter.Group(id)
                        naming = null
                    }
                },
                onDismiss = { naming = null },
            )
            is GroupNaming.Edit -> GroupDialog(
                title = "Editar grupo",
                confirmLabel = "Guardar",
                initialName = n.group.name,
                initialColor = n.group.color,
                groups = groups,
                except = n.group.id,
                onConfirm = { name, color -> if (groupActions.edit(n.group.id, name, color)) naming = null },
                onDismiss = { naming = null },
            )
        }
    }
}

/** Fila de filtros: Todas · Sin grupo · cada grupo con su número de pestañas · Grupo nuevo. */
@Composable
private fun GroupChips(
    tabs: List<Long>,
    groups: List<TabGroup>,
    groupOf: Map<Long, Long>,
    filter: TabFilter,
    onFilter: (TabFilter) -> Unit,
    onNewGroup: () -> Unit,
) {
    val colors = LocalReinaColors.current
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = colors.accent,
        selectedLabelColor = colors.onAccent,
        selectedLeadingIconColor = colors.onAccent,
    )
    val row = rememberLazyListState()
    // Lleva a la vista el chip elegido (p. ej. el de un grupo recién creado, al final de la fila).
    val selectedIndex = when (filter) {
        TabFilter.All -> 0
        TabFilter.Ungrouped -> 1
        is TabFilter.Group -> 2 + groups.indexOfFirst { it.id == filter.id }
    }
    LaunchedEffect(selectedIndex, groups.size) { row.animateScrollToItem(selectedIndex.coerceAtLeast(0)) }
    LazyRow(
        state = row,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item { FilterChip(
            selected = filter == TabFilter.All,
            onClick = { onFilter(TabFilter.All) },
            label = { Text("Todas") },
            colors = chipColors,
        ) }
        if (groups.isNotEmpty()) item {
            FilterChip(
                selected = filter == TabFilter.Ungrouped,
                onClick = { onFilter(TabFilter.Ungrouped) },
                label = { Text("Sin grupo") },
                colors = chipColors,
            )
        }
        items(groups, key = { it.id }) { group ->
            val count = tabs.count { groupOf[it] == group.id }
            val selected = filter == TabFilter.Group(group.id)
            val fill = groupColor(group.color)
            val content = groupContentColor(group.color)
            // Sin elegir: tinte suave y borde del color; elegido: relleno completo.
            FilterChip(
                selected = selected,
                onClick = { onFilter(TabFilter.Group(group.id)) },
                label = { Text("${group.name} $count", maxLines = 1) },
                leadingIcon = { Icon(Icons.Rounded.Folder, null, Modifier.size(18.dp)) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = fill.copy(alpha = 0.35f),
                    labelColor = colors.ink,
                    iconColor = colors.ink,
                    selectedContainerColor = fill,
                    selectedLabelColor = content,
                    selectedLeadingIconColor = content,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = fill,
                    selectedBorderColor = colors.ink.copy(alpha = 0.5f),
                    borderWidth = 1.5.dp,
                    selectedBorderWidth = 1.dp,
                ),
            )
        }
        item {
            FilterChip(
                selected = false,
                onClick = onNewGroup,
                label = { Text("Grupo") },
                leadingIcon = { Icon(Icons.Rounded.Add, "Nuevo", Modifier.size(18.dp)) },
                colors = chipColors,
            )
        }
    }
}

@Composable
private fun PickGroupDialog(
    groups: List<TabGroup>,
    onPick: (TabGroup) -> Unit,
    onNewGroup: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Añadir a grupo") },
        text = {
            Column {
                groups.forEach { group ->
                    MenuRow(leading = { GroupDot(group.color) }, label = group.name) { onPick(group) }
                }
                LinkMenuItem(Icons.Rounded.CreateNewFolder, "Grupo nuevo…", onNewGroup)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun TabCard(
    tab: BrowserTab,
    active: Boolean,
    groupLabel: TabGroup?,
    /** Null fuera del modo de selección. */
    selected: Boolean?,
    grouped: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
    onAddToGroup: () -> Unit,
    onRemoveFromGroup: () -> Unit,
) {
    val colors = LocalReinaColors.current
    val state by tab.state.collectAsStateWithLifecycle()
    val thumbnail by tab.thumbnail.collectAsStateWithLifecycle()
    val favicon by tab.favicon.collectAsStateWithLifecycle()
    var cardMenu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val onHome = !state.hasPage || state.showHome
    val title = when {
        !state.hasPage -> "Nueva pestaña"
        state.title.isNotBlank() -> state.title
        else -> UrlResolver.displayHost(state.url)
    }
    val highlighted = selected ?: active
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.panel)
                .border(if (highlighted) 2.dp else 1.dp, if (highlighted) colors.onAccent else colors.card, shape)
                .combinedClickable(
                    onClickLabel = if (selected != null) "Seleccionar pestaña" else "Abrir pestaña",
                    onLongClickLabel = "Opciones de grupo",
                    onLongClick = if (selected == null) ({ cardMenu = true }) else null,
                    onClick = onClick,
                ),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val icon = favicon
                if (icon != null && !onHome) {
                    Image(icon.asImageBitmap(), null, Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)))
                } else {
                    Icon(if (onHome) Icons.Rounded.Home else Icons.Rounded.Public, null, tint = colors.muted, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.size(6.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected == null) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Cerrar $title", tint = colors.muted, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            if (selected) "Seleccionada" else "Sin seleccionar",
                            tint = if (selected) colors.onAccent else colors.muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().aspectRatio(0.72f).background(if (onHome) colors.accent else colors.card),
                contentAlignment = Alignment.Center,
            ) {
                val thumb = thumbnail
                when {
                    onHome -> Icon(Icons.Rounded.Home, null, tint = colors.onAccent, modifier = Modifier.size(40.dp))
                    thumb != null -> Image(
                        thumb.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> Text(
                        UrlResolver.displayHost(state.url),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                        maxLines = 2,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                if (groupLabel != null) {
                    Row(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(groupColor(groupLabel.color))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val content = groupContentColor(groupLabel.color)
                        Icon(Icons.Rounded.Folder, null, tint = content, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(
                            groupLabel.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        DropdownMenu(expanded = cardMenu, onDismissRequest = { cardMenu = false }) {
            DropdownMenuItem(
                text = { Text(if (grouped) "Mover a otro grupo…" else "Añadir a grupo…") },
                leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                onClick = { cardMenu = false; onAddToGroup() },
            )
            if (grouped) {
                DropdownMenuItem(
                    text = { Text("Quitar del grupo") },
                    leadingIcon = { Icon(Icons.Rounded.FolderOff, null) },
                    onClick = { cardMenu = false; onRemoveFromGroup() },
                )
            }
            DropdownMenuItem(
                text = { Text("Cerrar pestaña") },
                leadingIcon = { Icon(Icons.Rounded.Close, null) },
                onClick = { cardMenu = false; onClose() },
            )
        }
    }
}

/** Menú de pulsación larga sobre un enlace. */
@Composable
fun LinkMenu(
    url: String,
    onOpenInNewTab: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalReinaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(url, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column {
                LinkMenuItem(Icons.Rounded.Tab, "Abrir en pestaña nueva") { onOpenInNewTab(); onDismiss() }
                LinkMenuItem(Icons.Rounded.ContentCopy, "Copiar enlace") { onCopy(); onDismiss() }
                LinkMenuItem(Icons.Rounded.Share, "Compartir enlace") { onShare(); onDismiss() }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun LinkMenuItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalReinaColors.current
    MenuRow(leading = { Icon(icon, null, tint = colors.ink) }, label = label, onClick = onClick)
}

@Composable
private fun MenuRow(leading: @Composable () -> Unit, label: String, onClick: () -> Unit) {
    val colors = LocalReinaColors.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { leading() }
        Spacer(Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
    }
}
