package com.astar.reina.ui.quick

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.astar.reina.MainActivity
import com.astar.reina.ReinaApp
import com.astar.reina.core.SharedText
import com.astar.reina.data.provider.ModelManager
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.ui.components.label
import com.astar.reina.ui.theme.LocalReinaColors
import com.astar.reina.ui.theme.ReinaTheme
import kotlinx.coroutines.launch

/**
 * Hoja translúcida sobre la app de origen:
 * - PROCESS_TEXT: «Traducir con Reina» en el menú de texto seleccionado.
 * - SEND text/plain: si es un enlace se abre en el navegador; si no, se traduce.
 */
class QuickTranslateActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val (text, readOnly) = when (intent.action) {
            Intent.ACTION_PROCESS_TEXT ->
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString() to
                    intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() to true
            else -> null to true
        }
        if (text.isNullOrBlank()) return finish()

        if (intent.action == Intent.ACTION_SEND) {
            SharedText.linkToOpen(text)?.let { link ->
                openInBrowser(link)
                return finish()
            }
        }
        // Reemplazar solo tiene sentido si la app de origen espera una respuesta.
        val canReplace = intent.action == Intent.ACTION_PROCESS_TEXT && !readOnly && callingActivity != null

        val container = (application as ReinaApp).container
        setContent {
            val vm: QuickTranslateViewModel =
                viewModel(factory = viewModelFactory { initializer { QuickTranslateViewModel(container, text) } })
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings ?: return@setContent
            ReinaTheme(s.theme, s.darkMode, systemBars = false) {
                QuickSheet(
                    vm = vm,
                    canReplace = canReplace,
                    onDismiss = ::finish,
                    onCopy = ::copy,
                    onReplace = { translated ->
                        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, translated))
                        finish()
                    },
                    onSearch = { url -> openInBrowser(url); finish() },
                )
            }
        }
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Traducción", text))
        // Android 13+ ya muestra su propio aviso al copiar.
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this, "Copiado", Toast.LENGTH_SHORT).show()
    }

    private fun openInBrowser(url: String) {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url), this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickSheet(
    vm: QuickTranslateViewModel,
    canReplace: Boolean,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onReplace: (String) -> Unit,
    onSearch: (String) -> Unit,
) {
    val colors = LocalReinaColors.current
    val state by vm.state.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = colors.panel) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            val done = state as? QuickState.Done
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SwapHoriz, null, tint = colors.onAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                val from = done?.sourceLang?.let(ModelManager::displayName) ?: "Detectando idioma"
                val via = done?.provider?.takeIf { it != ProviderId.MLKIT }?.let { " · ${it.label}" }.orEmpty()
                Text("$from → Español$via", style = MaterialTheme.typography.labelLarge, color = colors.muted)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                vm.original,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = colors.card)
            Spacer(Modifier.height(12.dp))

            Box(Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 360.dp)) {
                when (val s = state) {
                    QuickState.Loading -> CircularProgressIndicator(
                        Modifier.align(Alignment.Center).size(28.dp), color = colors.onAccent, strokeWidth = 3.dp,
                    )
                    is QuickState.Done -> SelectionContainer {
                        Text(
                            s.translated,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.ink,
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                        )
                    }
                    is QuickState.NeedsModel -> Column {
                        val names = s.languages.joinToString(" y ") { ModelManager.displayName(it) }
                        Text(
                            buildString {
                                append("Para traducir se necesita el modelo de $names (≈30 MB, una sola vez).")
                                if (!s.onWifi) append(" No estás en Wi-Fi: se usarán datos móviles.")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (s.downloading) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(20.dp), color = colors.onAccent, strokeWidth = 2.dp)
                                Spacer(Modifier.size(10.dp))
                                Text("Descargando…", color = colors.muted)
                            }
                        } else {
                            Button(onClick = vm::downloadModels) { Text("Descargar") }
                        }
                    }
                    is QuickState.Message -> Text(s.text, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                }
            }
            done?.note?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelMedium, color = colors.warning)
            }
            if (done != null && done.provider == ProviderId.MLKIT && vm.cloudAvailable) {
                Spacer(Modifier.height(8.dp))
                if (done.improving) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = colors.onAccent, strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                        Text("Mejorando con ${vm.cloudName}…", style = MaterialTheme.typography.labelLarge, color = colors.muted)
                    }
                } else {
                    TextButton(onClick = vm::improve) {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Mejorar con la nube (${vm.cloudName})")
                    }
                }
            }
            if (vm.truncated && done != null) {
                Spacer(Modifier.height(6.dp))
                Text("Se tradujeron los primeros 5000 caracteres.", style = MaterialTheme.typography.labelSmall, color = colors.muted)
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (done != null) {
                    OutlinedButton(onClick = { onCopy(done.translated) }) {
                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Copiar")
                    }
                    if (canReplace) Button(onClick = { onReplace(done.translated) }) { Text("Reemplazar") }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { scope.launch { onSearch(vm.searchUrl()) } }) {
                    Icon(Icons.Rounded.Language, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Buscar")
                }
            }
        }
    }
}
