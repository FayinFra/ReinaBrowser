package com.astar.reina.ui.browser

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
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

/** Título de una pestaña para tarjetas, búsqueda y avisos. */
fun tabTitle(state: BrowserUiState): String = when {
    !state.hasPage -> "Nueva pestaña"
    state.title.isNotBlank() -> state.title
    else -> UrlResolver.displayHost(state.url)
}

private fun tabCount(count: Int) = if (count == 1) "1 pestaña" else "$count pestañas"

/**
 * Selector de pestañas a pantalla completa, siempre en dos columnas. La pantalla principal mezcla
 * pestañas sueltas y grupos (una tarjeta con mosaico por grupo) y tiene buscador; al tocar un grupo
 * se entra en él, con su color de fondo en toda la pantalla.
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
    /** Grupo en el que se abre (desde la tira de la barra); null = pantalla principal. */
    initialGroup: Long? = null,
) {
    val colors = LocalReinaColors.current
    var menu by remember { mutableStateOf(false) }
    var confirmCloseAll by remember { mutableStateOf(false) }
    var openGroupId by remember { mutableStateOf(initialGroup) }
    var query by remember { mutableStateOf("") }
    var selection by remember { mutableStateOf<TabSelection?>(null) }
    var naming by remember { mutableStateOf<GroupNaming?>(null) }
    var pickGroupFor by remember { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf<TabGroup?>(null) }

    // Un grupo que ya no existe (se eliminó o se cerró su última pestaña) devuelve a la principal.
    val openGroup = groups.firstOrNull { it.id == openGroupId }
    val byId = tabs.associateBy { it.id }
    val order = tabs.map { it.id }
    val sel = selection
    val searching = sel == null && openGroup == null && query.isNotBlank()
    val shown: List<TabItem> = when {
        sel != null -> order.filter { sel.target == null || groupOf[it] != sel.target }.map(TabItem::Single)
        openGroup != null -> order.filter { groupOf[it] == openGroup.id }.map(TabItem::Single)
        searching -> TabGroupRules.search(
            tabs.map { t -> t.state.value.let { TabText(t.id, tabTitle(it), it.url) } }, query,
        ).map(TabItem::Single)
        else -> TabGroupRules.items(order, groupOf, groups)
    }

    // Dentro de un grupo, o al añadirle pestañas, toda la pantalla lleva su color.
    val tint = if (sel != null) groups.firstOrNull { it.id == sel.target } else openGroup
    val background = tint?.let { groupColor(it.color) } ?: colors.background
    val content = tint?.let { groupContentColor(it.color) } ?: colors.ink
    val secondary = if (tint != null) content.copy(alpha = 0.8f) else colors.muted
    SystemBarIcons(dark = if (tint == null) !colors.isDark else GroupColors.contentFor(tint.color) == GroupColors.DARK_CONTENT)

    BackHandler(enabled = sel != null || openGroup != null || query.isNotEmpty()) {
        when {
            sel != null -> selection = null
            openGroup != null -> openGroupId = null
            else -> query = ""
        }
    }

    // Cada vista (principal, grupo, búsqueda, selección) tiene su posición; la principal la conserva.
    val mainGrid = rememberLazyGridState()
    val viewKey = when {
        sel != null -> "sel"
        openGroup != null -> "group-${openGroup.id}"
        searching -> "search"
        else -> null
    }
    val grid = if (viewKey == null) mainGrid else key(viewKey) { rememberLazyGridState() }
    LaunchedEffect(viewKey) {
        if (sel != null || searching) return@LaunchedEffect
        val index = shown.indexOfFirst { activeId != null && activeId in it }
        if (index > 0 && grid.layoutInfo.visibleItemsInfo.none { it.index == index }) grid.scrollToItem(index)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(background)
            .pointerInput(Unit) {} // los toques en los huecos no llegan a la página de detrás
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            if (sel != null) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selection = null }) { Icon(Icons.Rounded.Close, "Cancelar selección", tint = content) }
                    Column(Modifier.weight(1f)) {
                        Text(
                            when (sel.ids.size) { 0 -> "Elige pestañas"; 1 -> "1 seleccionada"; else -> "${sel.ids.size} seleccionadas" },
                            style = MaterialTheme.typography.titleMedium,
                            color = content,
                        )
                        Text(
                            if (tint != null) "Añadir a «${tint.name}»" else "Grupo nuevo",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondary,
                        )
                    }
                    TextButton(
                        enabled = sel.ids.isNotEmpty(),
                        colors = if (tint == null) ButtonDefaults.textButtonColors() else ButtonDefaults.textButtonColors(
                            contentColor = content,
                            disabledContentColor = content.copy(alpha = 0.5f),
                        ),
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
                    IconButton(onClick = { if (openGroup != null) openGroupId = null else onDismiss() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, if (openGroup != null) "Volver a todas las pestañas" else "Volver", tint = content)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            openGroup?.name ?: tabCount(tabs.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (openGroup != null) {
                            Text(tabCount(shown.size), style = MaterialTheme.typography.bodySmall, color = secondary)
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Más opciones", tint = content) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (openGroup != null) {
                                GroupMenuItems(
                                    canAdd = shown.size < tabs.size,
                                    onAdd = { menu = false; selection = TabSelection(openGroup.id, emptySet()) },
                                    onEdit = { menu = false; naming = GroupNaming.Edit(openGroup) },
                                    onDelete = { menu = false; confirmDelete = openGroup },
                                )
                            } else {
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
                }
                if (openGroup == null) TabSearchField(query) { query = it }
            }
            if (shown.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (sel != null) "Todas las pestañas ya están en este grupo" else "Ninguna pestaña coincide con «${query.trim()}»",
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondary,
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
                    items(
                        shown,
                        key = { if (it is TabItem.Group) "g${it.group.id}" else "t${(it as TabItem.Single).tabId}" },
                    ) { item ->
                        when (item) {
                            is TabItem.Group -> GroupCard(
                                group = item.group,
                                tabs = item.tabIds.mapNotNull(byId::get),
                                active = activeId != null && activeId in item,
                                canAdd = item.tabIds.size < tabs.size,
                                onOpen = { openGroupId = item.group.id },
                                onAdd = { selection = TabSelection(item.group.id, emptySet()) },
                                onEdit = { naming = GroupNaming.Edit(item.group) },
                                onDelete = { confirmDelete = item.group },
                            )
                            is TabItem.Single -> byId[item.tabId]?.let { tab ->
                                val groupId = groupOf[tab.id]
                                TabCard(
                                    tab = tab,
                                    active = tab.id == activeId,
                                    activeBorder = if (tint != null) content else colors.onAccent,
                                    ringGap = tint != null,
                                    // Fuera de su grupo (búsqueda, selección) se indica a cuál pertenece.
                                    groupLabel = if (openGroup == null || sel != null) groups.firstOrNull { it.id == groupId } else null,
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
            }
        }
        if (sel == null && !searching) {
            ExtendedFloatingActionButton(
                onClick = { onNewTab(openGroup?.id) },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(if (openGroup != null) "Nueva pestaña en el grupo" else "Nueva pestaña") },
                // En un grupo, los colores invertidos: se distingue sobre cualquier fondo.
                containerColor = if (openGroup != null) content else colors.newTab,
                contentColor = if (openGroup != null) background else colors.ink,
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
                Text("Se cerrarán ${tabs.size} pestañas.$groupsNote Tus favoritos no cambian.")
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
                        openGroupId = id
                        query = ""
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

/**
 * Iconos de las barras del sistema oscuros o claros según el fondo, y sin el velo que Android pone
 * tras los botones, para que el color llegue hasta abajo.
 */
@Composable
private fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    // Al salir, los del tema (que puede haber cambiado entretanto).
    val darkTheme by rememberUpdatedState(LocalReinaColors.current.isDark)
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    DisposableEffect(controller) {
        val contrast = Build.VERSION.SDK_INT >= 29 && window.isNavigationBarContrastEnforced
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        onDispose {
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
            if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = contrast
        }
    }
    LaunchedEffect(controller, dark) {
        controller.isAppearanceLightStatusBars = dark
        controller.isAppearanceLightNavigationBars = dark
    }
}

@Composable
private fun TabSearchField(query: String, onChange: (String) -> Unit) {
    val colors = LocalReinaColors.current
    val focus = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text("Buscar en las pestañas") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Borrar búsqueda") }
        }),
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.card,
            unfocusedContainerColor = colors.card,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
    )
}

@Composable
private fun GroupMenuItems(canAdd: Boolean, onAdd: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    DropdownMenuItem(
        text = { Text("Añadir pestañas") },
        leadingIcon = { Icon(Icons.Rounded.Add, null) },
        enabled = canAdd,
        onClick = onAdd,
    )
    DropdownMenuItem(
        text = { Text("Editar grupo") },
        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
        onClick = onEdit,
    )
    DropdownMenuItem(
        text = { Text("Eliminar grupo") },
        leadingIcon = { Icon(Icons.Rounded.Delete, null) },
        onClick = onDelete,
    )
}

/** Tarjeta de un grupo, rellena con su color: nombre, número de pestañas, menú y mosaico de 2×2. */
@Composable
private fun GroupCard(
    group: TabGroup,
    tabs: List<BrowserTab>,
    active: Boolean,
    canAdd: Boolean,
    onOpen: () -> Unit,
    onAdd: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalReinaColors.current
    val fill = groupColor(group.color)
    val content = groupContentColor(group.color)
    val shape = RoundedCornerShape(16.dp)
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .border(if (active) 3.dp else 1.dp, if (active) colors.onAccent else content.copy(alpha = 0.15f), shape)
            .combinedClickable(
                onClickLabel = "Abrir grupo",
                onLongClickLabel = "Opciones de grupo",
                onLongClick = { menu = true },
                onClick = onOpen,
            ),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                group.name,
                style = MaterialTheme.typography.labelLarge,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                "${tabs.size}",
                style = MaterialTheme.typography.labelMedium,
                color = content,
                modifier = Modifier.semantics { contentDescription = tabCount(tabs.size) },
            )
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.MoreVert, "Opciones de «${group.name}»", tint = content, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Abrir grupo") },
                        leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                        onClick = { menu = false; onOpen() },
                    )
                    GroupMenuItems(
                        canAdd = canAdd,
                        onAdd = { menu = false; onAdd() },
                        onEdit = { menu = false; onEdit() },
                        onDelete = { menu = false; onDelete() },
                    )
                }
            }
        }
        // Misma proporción que la miniatura de una pestaña suelta: las filas mezcladas cuadran.
        val mosaic = TabGroupRules.mosaic(tabs.map { it.id })
        Column(
            Modifier
                .fillMaxWidth()
                .aspectRatio(PREVIEW_RATIO)
                .padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
                .clearAndSetSemantics {},
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (row in 0..1) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (column in 0..1) {
                        val cell = row * 2 + column
                        val tab = if (cell < mosaic.shown.size) tabs[cell] else null
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(content.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (tab != null) {
                                MosaicTile(tab)
                            } else if (mosaic.extra > 0) {
                                Text("+${mosaic.extra}", style = MaterialTheme.typography.titleMedium, color = content)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Pestaña dentro del mosaico: miniatura con el icono del sitio encima. */
@Composable
private fun MosaicTile(tab: BrowserTab) {
    val colors = LocalReinaColors.current
    val state by tab.state.collectAsStateWithLifecycle()
    val favicon by tab.favicon.collectAsStateWithLifecycle()
    TabPreview(tab, state, compact = true)
    val icon = favicon
    if (icon != null && !state.onHome) {
        Box(Modifier.fillMaxSize().padding(6.dp)) {
            Image(
                icon.asImageBitmap(), null,
                Modifier.clip(RoundedCornerShape(6.dp)).background(colors.panel).padding(3.dp).size(16.dp),
            )
        }
    }
}

internal val BrowserUiState.onHome: Boolean get() = !hasPage || showHome

/** Miniatura de la pestaña; sin ella, el icono del inicio o el nombre del sitio. */
@Composable
private fun TabPreview(tab: BrowserTab, state: BrowserUiState, compact: Boolean) {
    val colors = LocalReinaColors.current
    val thumbnail by tab.thumbnail.collectAsStateWithLifecycle()
    Box(
        Modifier.fillMaxSize().background(if (state.onHome) colors.accent else colors.card),
        contentAlignment = Alignment.Center,
    ) {
        val thumb = thumbnail
        when {
            state.onHome -> Icon(
                Icons.Rounded.Home, null, tint = colors.onAccent, modifier = Modifier.size(if (compact) 24.dp else 40.dp),
            )
            thumb != null -> Image(
                thumb.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Text(
                UrlResolver.displayHost(state.url),
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(if (compact) 6.dp else 12.dp),
            )
        }
    }
}

/** Ancho entre alto de la vista previa de una tarjeta. */
private const val PREVIEW_RATIO = 0.72f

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
    activeBorder: Color,
    /** Borde separado de la tarjeta (pantallas con el color de un grupo). */
    ringGap: Boolean,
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
    val favicon by tab.favicon.collectAsStateWithLifecycle()
    var cardMenu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val onHome = state.onHome
    val title = tabTitle(state)
    val highlighted = selected ?: active
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                // Sobre el color de un grupo, un hueco separa el borde de la tarjeta: si no, el
                // borde claro de los fondos oscuros se confunde con ella.
                .then(if (highlighted && ringGap) Modifier.border(3.dp, activeBorder, RoundedCornerShape(20.dp)).padding(6.dp) else Modifier)
                .clip(shape)
                .background(colors.panel)
                .then(
                    if (highlighted && ringGap) Modifier
                    else Modifier.border(if (highlighted) 3.dp else 1.dp, if (highlighted) activeBorder else colors.card, shape),
                )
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
                Modifier.fillMaxWidth().aspectRatio(PREVIEW_RATIO),
                contentAlignment = Alignment.Center,
            ) {
                TabPreview(tab, state, compact = false)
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
    actions: LinkActions,
    onDismiss: () -> Unit,
) {
    val colors = LocalReinaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(url, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column { LinkMenuItems(actions, onDismiss) }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

class LinkActions(val onOpenInNewTab: () -> Unit, val onOpenInGroup: () -> Unit, val onCopy: () -> Unit, val onShare: () -> Unit)

@Composable
internal fun LinkMenuItems(actions: LinkActions, onDismiss: () -> Unit) {
    LinkMenuItem(Icons.Rounded.Tab, "Abrir en una pestaña nueva") { actions.onOpenInNewTab(); onDismiss() }
    LinkMenuItem(Icons.Rounded.Folder, "Abrir en pestaña nueva en grupo") { actions.onOpenInGroup(); onDismiss() }
    LinkMenuItem(Icons.Rounded.ContentCopy, "Copiar enlace") { actions.onCopy(); onDismiss() }
    LinkMenuItem(Icons.Rounded.Share, "Compartir enlace") { actions.onShare(); onDismiss() }
}

@Composable
internal fun LinkMenuItem(icon: ImageVector, label: String, onClick: () -> Unit) {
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
