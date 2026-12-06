package com.astar.reina.ui.bookmarks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.astar.reina.domain.model.Bookmark
import com.astar.reina.ui.theme.LocalReinaColors
import com.astar.reina.ui.theme.MonoSmall

/** Alta (bookmark == null) o edición de un favorito. */
@Composable
fun BookmarkEditDialog(
    bookmark: Bookmark?,
    onDismiss: () -> Unit,
    onSave: (title: String, url: String) -> Unit,
) {
    var title by remember { mutableStateOf(bookmark?.title.orEmpty()) }
    var url by remember { mutableStateOf(bookmark?.url.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (bookmark == null) "Nuevo favorito" else "Editar favorito") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("Nombre") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("Dirección") }, singleLine = true,
                    placeholder = { Text("ejemplo.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = url.isNotBlank(), onClick = { onSave(title, url) }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Lista para ordenar, editar y eliminar favoritos. */
@Composable
fun BookmarksEditorDialog(
    bookmarks: List<Bookmark>,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onMove: (Bookmark, Int) -> Unit,
) {
    val colors = LocalReinaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Favoritos") },
        text = {
            if (bookmarks.isEmpty()) {
                Text("Aún no tienes favoritos.", color = colors.muted)
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(bookmarks, key = { _, b -> b.id }) { index, b ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(b.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(b.url, style = MonoSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onMove(b, -1) }, enabled = index > 0) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "Subir")
                            }
                            IconButton(onClick = { onMove(b, 1) }, enabled = index < bookmarks.lastIndex) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Bajar")
                            }
                            IconButton(onClick = { onEdit(b) }) { Icon(Icons.Rounded.Edit, "Editar") }
                            IconButton(onClick = { onDelete(b) }) { Icon(Icons.Rounded.Delete, "Eliminar") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } },
        dismissButton = { TextButton(onClick = onAdd) { Text("Añadir") } },
    )
}
