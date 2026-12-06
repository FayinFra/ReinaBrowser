package com.astar.reina.ui.browser

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astar.reina.core.UrlResolver
import com.astar.reina.ui.theme.LocalReinaColors

/** Selector de pestañas a pantalla completa: cuadrícula de tarjetas con miniatura. */
@Composable
fun TabSwitcher(
    tabs: List<BrowserTab>,
    activeId: Long?,
    onSelect: (Long) -> Unit,
    onClose: (Long) -> Unit,
    onNewTab: () -> Unit,
    onCloseAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalReinaColors.current
    var menu by remember { mutableStateOf(false) }
    var confirmCloseAll by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    LaunchedEffect(Unit) {
        val index = tabs.indexOfFirst { it.id == activeId }
        if (index > 0) grid.scrollToItem(index)
    }

    Box(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = colors.ink) }
                Text(
                    if (tabs.size == 1) "1 pestaña" else "${tabs.size} pestañas",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Más opciones", tint = colors.ink) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Cerrar todas las pestañas") },
                            leadingIcon = { Icon(Icons.Rounded.Close, null) },
                            onClick = { menu = false; confirmCloseAll = true },
                        )
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = grid,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(tabs, key = { it.id }) { tab ->
                    TabCard(tab, active = tab.id == activeId, onClick = { onSelect(tab.id) }, onClose = { onClose(tab.id) })
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = onNewTab,
            icon = { Icon(Icons.Rounded.Add, null) },
            text = { Text("Nueva pestaña") },
            containerColor = colors.newTab,
            contentColor = colors.ink,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
        )
    }

    if (confirmCloseAll) {
        AlertDialog(
            onDismissRequest = { confirmCloseAll = false },
            title = { Text("¿Cerrar todas las pestañas?") },
            text = { Text("Se cerrarán ${tabs.size} pestañas. Tus favoritos y «Continuar leyendo» no cambian.") },
            confirmButton = { TextButton(onClick = { confirmCloseAll = false; onCloseAll() }) { Text("Cerrar todas") } },
            dismissButton = { TextButton(onClick = { confirmCloseAll = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun TabCard(tab: BrowserTab, active: Boolean, onClick: () -> Unit, onClose: () -> Unit) {
    val colors = LocalReinaColors.current
    val state by tab.state.collectAsStateWithLifecycle()
    val thumbnail by tab.thumbnail.collectAsStateWithLifecycle()
    val favicon by tab.favicon.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(16.dp)
    val onHome = !state.hasPage || state.showHome
    val title = when {
        !state.hasPage -> "Nueva pestaña"
        state.title.isNotBlank() -> state.title
        else -> UrlResolver.displayHost(state.url)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(if (active) 2.dp else 1.dp, if (active) colors.onAccent else colors.card, shape)
            .clickable(onClickLabel = "Abrir pestaña", onClick = onClick),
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
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Close, "Cerrar $title", tint = colors.muted, modifier = Modifier.size(18.dp))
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
private fun LinkMenuItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalReinaColors.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = colors.ink)
        Spacer(Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
    }
}
