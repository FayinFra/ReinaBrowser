package com.astar.reina.ui.home

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.astar.reina.R
import com.astar.reina.data.provider.ModelManager
import com.astar.reina.core.UrlResolver
import com.astar.reina.domain.model.Bookmark
import com.astar.reina.domain.model.ReadingEntry
import com.astar.reina.domain.model.ThemeId
import com.astar.reina.ui.theme.LocalReinaColors
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Spanish: Locale = Locale.forLanguageTag("es")

/** El inicio se dibuja sobre un fondo de imagen (HomeWallpaper). */
private val LocalOverWallpaper = staticCompositionLocalOf { false }

/** Sobre un fondo de imagen, el texto pequeño lleva una pastilla del color del tema para leerse. */
@Composable
private fun Modifier.legibleOnWallpaper(): Modifier {
    if (!LocalOverWallpaper.current) return this
    val colors = LocalReinaColors.current
    return this
        .clip(RoundedCornerShape(8.dp))
        .background(colors.background.copy(alpha = 0.85f))
        .padding(horizontal = 8.dp, vertical = 3.dp)
}

@Composable
fun HomeScreen(
    theme: ThemeId,
    bookmarks: List<Bookmark>,
    reading: List<ReadingEntry>,
    onContinueReading: (ReadingEntry) -> Unit,
    onRemoveReading: (ReadingEntry) -> Unit,
    featuredModels: List<String>,
    downloadedModels: Set<String>,
    downloadingModels: Set<String>,
    onThemeChange: (ThemeId) -> Unit,
    onOpen: (String) -> Unit,
    onAddBookmark: () -> Unit,
    onEditBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Bookmark) -> Unit,
    onMoveBookmark: (Bookmark, Int) -> Unit,
    onEditBookmarks: () -> Unit,
    onModelClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Hay un fondo de imagen detrás (HomeWallpaper): sin color de fondo propio. */
    overWallpaper: Boolean = false,
) {
    val colors = LocalReinaColors.current
    CompositionLocalProvider(LocalOverWallpaper provides overWallpaper) {
    Column(
        modifier
            .fillMaxSize()
            .then(if (overWallpaper) Modifier else Modifier.background(colors.background))
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Header(theme, onThemeChange)
        Spacer(Modifier.height(28.dp))

        val now = remember { LocalDateTime.now() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatDate(now), style = MaterialTheme.typography.bodySmall, color = colors.muted)
            Spacer(Modifier.size(8.dp))
            Text(
                "Tema ${theme.label}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onAccent,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(greeting(now.hour), style = MaterialTheme.typography.headlineLarge, color = colors.ink)
        Spacer(Modifier.height(4.dp))
        ModelStatusLine(featuredModels, downloadedModels, downloadingModels, onModelClick)

        if (reading.isNotEmpty()) {
            Spacer(Modifier.height(32.dp))
            Text("Continuar leyendo", style = MaterialTheme.typography.titleSmall, color = colors.ink)
            Spacer(Modifier.height(10.dp))
            ContinueReadingRow(reading, onContinueReading, onRemoveReading)
        }

        Spacer(Modifier.height(36.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Favoritos", style = MaterialTheme.typography.titleSmall, color = colors.ink, modifier = Modifier.weight(1f))
            if (bookmarks.isNotEmpty()) {
                TextButton(onClick = onEditBookmarks) {
                    Text("Editar", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        FavoritesGrid(bookmarks, onOpen, onAddBookmark, onEditBookmark, onDeleteBookmark, onMoveBookmark)
        if (bookmarks.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Guarda tus sitios con el botón de marcador mientras navegas, o tócalo en «Añadir».",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier.legibleOnWallpaper(),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

@Composable
private fun Header(theme: ThemeId, onThemeChange: (ThemeId) -> Unit) {
    val colors = LocalReinaColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.drawable.ic_crown), contentDescription = null, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.size(10.dp))
        Text("Reina", style = MaterialTheme.typography.titleMedium, color = colors.ink, modifier = Modifier.weight(1f))
        Row(
            Modifier.clip(CircleShape).background(colors.card).padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ThemeId.entries.forEach { id ->
                val swatch = com.astar.reina.ui.theme.reinaColorsFor(id).swatch
                val selected = id == theme
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(swatch)
                        .then(if (selected) Modifier.border(1.5.dp, colors.ink, CircleShape) else Modifier)
                        .clickable { onThemeChange(id) }
                        .semantics { contentDescription = "Tema ${id.label}" }
                )
            }
        }
    }
}

@Composable
private fun ModelStatusLine(
    featured: List<String>,
    downloaded: Set<String>,
    downloading: Set<String>,
    onModelClick: (String) -> Unit,
) {
    val colors = LocalReinaColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Traducción a español", style = MaterialTheme.typography.bodySmall, color = colors.muted)
        featured.forEach { lang ->
            val status = when (lang) {
                in downloading -> "…"
                in downloaded -> "✓"
                else -> "↓"
            }
            val missing = lang !in downloaded && lang !in downloading
            Text(" · ", style = MaterialTheme.typography.bodySmall, color = colors.muted)
            Text(
                "${ModelManager.displayName(lang)} $status",
                style = MaterialTheme.typography.bodySmall,
                color = if (missing) colors.onAccent else colors.muted,
                modifier = if (missing) Modifier.clickable { onModelClick(lang) } else Modifier,
            )
        }
    }
}

@Composable
private fun FavoritesGrid(
    bookmarks: List<Bookmark>,
    onOpen: (String) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onMove: (Bookmark, Int) -> Unit,
) {
    val cells: List<Bookmark?> = bookmarks + null // null = tesela «Añadir»
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        cells.chunked(COLUMNS).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEachIndexed { colIndex, bookmark ->
                    val index = rowIndex * COLUMNS + colIndex
                    Box(Modifier.weight(1f)) {
                        if (bookmark == null) {
                            AddTile(onAdd)
                        } else {
                            FavoriteTile(
                                bookmark = bookmark,
                                colorIndex = index,
                                isFirst = index == 0,
                                isLast = index == bookmarks.lastIndex,
                                onOpen = { onOpen(bookmark.url) },
                                onEdit = { onEdit(bookmark) },
                                onDelete = { onDelete(bookmark) },
                                onMove = { onMove(bookmark, it) },
                            )
                        }
                    }
                }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteTile(
    bookmark: Bookmark,
    colorIndex: Int,
    isFirst: Boolean,
    isLast: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val colors = LocalReinaColors.current
    var menu by remember { mutableStateOf(false) }
    val icon = remember(bookmark.iconPng) {
        bookmark.iconPng?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.tiles[colorIndex % colors.tiles.size])
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "Opciones"),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)))
            } else {
                Text(
                    bookmark.title.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Editar") }, onClick = { menu = false; onEdit() })
                if (!isFirst) DropdownMenuItem(text = { Text("Mover antes") }, onClick = { menu = false; onMove(-1) })
                if (!isLast) DropdownMenuItem(text = { Text("Mover después") }, onClick = { menu = false; onMove(1) })
                DropdownMenuItem(text = { Text("Eliminar") }, onClick = { menu = false; onDelete() })
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            bookmark.title,
            style = MaterialTheme.typography.labelMedium,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.legibleOnWallpaper(),
        )
    }
}

@Composable
private fun ContinueReadingRow(
    entries: List<ReadingEntry>,
    onOpen: (ReadingEntry) -> Unit,
    onRemove: (ReadingEntry) -> Unit,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        entries.forEachIndexed { index, entry -> ReadingCard(entry, index, { onOpen(entry) }, { onRemove(entry) }) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReadingCard(entry: ReadingEntry, colorIndex: Int, onOpen: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalReinaColors.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .width(176.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.tiles[colorIndex % colors.tiles.size])
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "Opciones")
                .padding(14.dp)
        ) {
            Text(
                entry.title,
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                UrlResolver.displayHost(entry.url),
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { entry.progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                color = colors.ink.copy(alpha = 0.7f),
                trackColor = colors.panel.copy(alpha = 0.7f),
                drawStopIndicator = {},
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "${(entry.progress * 100).toInt()} % leído",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Quitar de la lista") }, onClick = { menu = false; onRemove() })
        }
    }
}

@Composable
private fun AddTile(onAdd: () -> Unit) {
    val colors = LocalReinaColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, colors.muted.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Añadir favorito", tint = colors.muted)
        }
        Spacer(Modifier.height(6.dp))
        Text("Añadir", style = MaterialTheme.typography.labelMedium, color = colors.muted, modifier = Modifier.legibleOnWallpaper())
    }
}

private const val COLUMNS = 4

private fun greeting(hour: Int) = when (hour) {
    in 6..11 -> "Buenos días"
    in 12..19 -> "Buenas tardes"
    else -> "Buenas noches"
}

private fun formatDate(now: LocalDateTime): String =
    now.format(DateTimeFormatter.ofPattern("EEE, d MMM", Spanish))
        .replace(".", "")
        .replaceFirstChar { it.titlecase(Spanish) }
