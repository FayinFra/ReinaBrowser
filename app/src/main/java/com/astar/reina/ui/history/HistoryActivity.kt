package com.astar.reina.ui.history

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.astar.reina.ReinaApp
import com.astar.reina.core.AppContainer
import com.astar.reina.data.provider.ModelManager
import com.astar.reina.domain.model.HistoryItem
import com.astar.reina.ui.image.ImageTranslateActivity
import com.astar.reina.ui.theme.LocalReinaColors
import com.astar.reina.ui.theme.ReinaTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class HistoryViewModel(private val container: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")

    @OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
    val items: StateFlow<List<HistoryItem>?> = query.debounce(200)
        .flatMapLatest { container.history.observe(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(item: HistoryItem) = viewModelScope.launch { container.history.delete(item.id) }

    fun clear() = viewModelScope.launch { container.history.clear() }
}

/** Historial de traducciones manuales (texto seleccionado, textos e imágenes compartidos). */
class HistoryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ReinaApp).container
        setContent {
            val vm: HistoryViewModel = viewModel(factory = viewModelFactory { initializer { HistoryViewModel(container) } })
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings ?: return@setContent
            ReinaTheme(s.theme, s.darkMode) { HistoryScreen(vm, onClose = ::finish) }
        }
    }
}

@Composable
private fun HistoryScreen(vm: HistoryViewModel, onClose: () -> Unit) {
    val colors = LocalReinaColors.current
    val context = LocalContext.current
    val items by vm.items.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }

    fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Traducción", text))
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
    }

    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = colors.ink) }
            Text("Historial", style = MaterialTheme.typography.titleMedium, color = colors.ink, modifier = Modifier.weight(1f))
            if (!items.isNullOrEmpty()) {
                IconButton(onClick = { confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "Borrar todo", tint = colors.ink) }
            }
        }
        TextField(
            value = query,
            onValueChange = { vm.query.value = it },
            placeholder = { Text("Buscar en el historial") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = if (query.isNotEmpty()) ({
                IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Rounded.Close, "Limpiar") }
            }) else null,
            singleLine = true,
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = colors.card, unfocusedContainerColor = colors.card,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))

        val list = items
        when {
            list == null -> Unit
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (query.isBlank()) "Aquí aparecerán los textos que traduzcas con «Traducir con Reina» y las imágenes que compartas con Reina."
                    else "Sin resultados.",
                    color = colors.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            ) {
                items(list, key = { it.id }) { item ->
                    HistoryRow(
                        item = item,
                        expanded = expanded == item.id,
                        onClick = {
                            if (item.isImage) item.imageKey?.let { context.startActivity(ImageTranslateActivity.forRendered(context, it)) }
                            else expanded = if (expanded == item.id) null else item.id
                        },
                        onCopy = { copy(item.translatedText) },
                        onDelete = { vm.delete(item) },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("¿Borrar todo el historial?") },
            text = { Text("Se borrarán todas las traducciones guardadas. No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { vm.clear(); confirmClear = false }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun HistoryRow(
    item: HistoryItem,
    expanded: Boolean,
    onClick: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalReinaColors.current
    val date = remember(item.createdAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag("es")).format(Date(item.createdAt))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.panel)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
    ) {
        if (item.isImage) {
            val thumb = remember(item.id) {
                item.thumbnail?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
            }
            if (thumb != null) {
                Image(
                    thumb, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.width(72.dp).heightIn(max = 96.dp).height(96.dp).clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.size(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Imagen traducida", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                Spacer(Modifier.height(4.dp))
                Text(date, style = MaterialTheme.typography.labelSmall, color = colors.muted)
            }
        } else {
            Column(Modifier.weight(1f)) {
                val maxLines = if (expanded) Int.MAX_VALUE else 2
                Text(
                    item.sourceText, style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                if (expanded) {
                    SelectionContainer {
                        Text(item.translatedText, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    }
                } else {
                    Text(
                        item.translatedText, style = MaterialTheme.typography.bodyLarge, color = colors.ink,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                val lang = item.sourceLang?.let { ModelManager.displayName(it) + " → Español · " }.orEmpty()
                Text(lang + date, style = MaterialTheme.typography.labelSmall, color = colors.muted)
            }
        }
        Column {
            if (!item.isImage) IconButton(onClick = onCopy) { Icon(Icons.Rounded.ContentCopy, "Copiar", tint = colors.muted) }
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.DeleteOutline, "Eliminar", tint = colors.muted) }
        }
    }
}
