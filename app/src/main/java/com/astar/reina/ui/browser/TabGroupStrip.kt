package com.astar.reina.ui.browser

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astar.reina.core.UrlResolver
import com.astar.reina.ui.theme.LocalReinaColors

/**
 * Tira de la barra inferior con las pestañas del grupo de la activa, sobre el color del grupo:
 * un toque cambia de pestaña, la activa lleva un aro con ✕, «⌃» abre el grupo en el selector y
 * «＋» crea una pestaña en él.
 */
@Composable
fun TabGroupStrip(
    group: TabGroup,
    tabs: List<BrowserTab>,
    activeId: Long?,
    onSelect: (Long) -> Unit,
    onClose: (Long) -> Unit,
    onOpenGroup: () -> Unit,
    onNewTab: () -> Unit,
) {
    val content = groupContentColor(group.color)
    val row = rememberLazyListState()
    val activeIndex = tabs.indexOfFirst { it.id == activeId }
    LaunchedEffect(group.id, activeId, tabs.size) {
        if (activeIndex < 0) return@LaunchedEffect
        val info = row.layoutInfo
        val fits = info.visibleItemsInfo.any {
            it.index == activeIndex && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset
        }
        // Deja asomar la anterior, para que se note que la fila sigue.
        if (!fits) row.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
    }
    Row(
        Modifier.fillMaxWidth().background(groupColor(group.color)).height(48.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onOpenGroup) {
            Icon(Icons.Rounded.KeyboardArrowUp, "Ver el grupo «${group.name}»", tint = content)
        }
        LazyRow(
            state = row,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(tabs, key = { it.id }) { tab ->
                StripTab(tab, tab.id == activeId, content, onSelect = { onSelect(tab.id) }, onClose = { onClose(tab.id) })
            }
        }
        IconButton(onClick = onNewTab) {
            Icon(Icons.Rounded.Add, "Nueva pestaña en «${group.name}»", tint = content)
        }
    }
}

@Composable
private fun StripTab(tab: BrowserTab, active: Boolean, content: Color, onSelect: () -> Unit, onClose: () -> Unit) {
    val state by tab.state.collectAsStateWithLifecycle()
    val title = tabTitle(state)
    if (active) {
        Row(
            Modifier.height(40.dp).clip(CircleShape).border(2.dp, content, CircleShape).padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.semantics { contentDescription = title; selected = true }) { SiteBadge(tab, state) }
            Box(
                Modifier.size(width = 36.dp, height = 40.dp).clickable(onClickLabel = "Cerrar pestaña", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, "Cerrar $title", tint = content, modifier = Modifier.size(18.dp))
            }
        }
    } else {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "Ir a la pestaña", onClick = onSelect)
                .semantics { contentDescription = title },
            contentAlignment = Alignment.Center,
        ) { SiteBadge(tab, state) }
    }
}

/** Icono del sitio en un círculo; sin él, la inicial del sitio (o la casa, en el inicio). */
@Composable
private fun SiteBadge(tab: BrowserTab, state: BrowserUiState) {
    val colors = LocalReinaColors.current
    val favicon by tab.favicon.collectAsStateWithLifecycle()
    Box(Modifier.size(32.dp).clip(CircleShape).background(colors.panel), contentAlignment = Alignment.Center) {
        val icon = favicon
        when {
            state.onHome -> Icon(Icons.Rounded.Home, null, tint = colors.onAccent, modifier = Modifier.size(20.dp))
            icon != null -> Image(icon.asImageBitmap(), null, Modifier.size(20.dp))
            else -> Text(
                UrlResolver.displayHost(state.url).firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onAccent,
            )
        }
    }
}
