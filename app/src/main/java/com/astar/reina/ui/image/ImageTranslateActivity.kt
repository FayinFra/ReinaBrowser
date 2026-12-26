package com.astar.reina.ui.image

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.astar.reina.ReinaApp
import com.astar.reina.data.provider.ModelManager
import com.astar.reina.ui.theme.LocalReinaColors
import com.astar.reina.ui.theme.ReinaTheme
import kotlinx.coroutines.launch

/** Traduce una imagen compartida desde otra app (SEND image/\*) o abre una del historial. */
class ImageTranslateActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val source: Uri? = if (intent.action == Intent.ACTION_SEND) {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                ?: intent.data
        } else null
        // Solo se acepta la clave desde dentro de la app (historial).
        val key = intent.getStringExtra(EXTRA_RENDERED_KEY)?.takeIf { intent.action == null && KEY_REGEX.matches(it) }
        if (source == null && key == null) return finish()

        val container = (application as ReinaApp).container
        setContent {
            val vm: ImageTranslateViewModel = viewModel(
                factory = viewModelFactory { initializer { ImageTranslateViewModel(container, applicationContext, source, key) } }
            )
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings ?: return@setContent
            ReinaTheme(s.theme, s.darkMode) { ImageScreen(vm, onClose = ::finish) }
        }
    }

    companion object {
        private const val EXTRA_RENDERED_KEY = "com.astar.reina.RENDERED_KEY"
        private val KEY_REGEX = Regex("^[0-9a-f]{40}$")

        fun forRendered(context: Context, key: String): Intent =
            Intent(context, ImageTranslateActivity::class.java).putExtra(EXTRA_RENDERED_KEY, key)
    }
}

@Composable
private fun ImageScreen(vm: ImageTranslateViewModel, onClose: () -> Unit) {
    val colors = LocalReinaColors.current
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var showOriginal by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Cerrar", tint = colors.ink) }
                Text(
                    if (showOriginal) "Imagen original" else "Imagen traducida",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                val ready = state as? ImageState.Ready
                if (ready != null) {
                    IconButton(onClick = {
                        scope.launch {
                            val file = vm.exportForSharing()
                            if (file == null) { snackbar.showSnackbar("No se pudo preparar la imagen"); return@launch }
                            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                            val send = Intent(Intent.ACTION_SEND)
                                .setType(context.contentResolver.getType(uri) ?: "image/*")
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            context.startActivity(Intent.createChooser(send, "Compartir imagen traducida"))
                        }
                    }) { Icon(Icons.Rounded.Share, "Compartir", tint = colors.ink) }
                    if (Build.VERSION.SDK_INT >= 29) {
                        IconButton(onClick = {
                            scope.launch {
                                snackbar.showSnackbar(
                                    if (vm.saveToGallery()) "Guardada en Imágenes › Reina" else "No se pudo guardar"
                                )
                            }
                        }) { Icon(Icons.Rounded.Download, "Guardar en galería", tint = colors.ink) }
                    }
                }
            }

            when (val s = state) {
                ImageState.Loading -> Centered {
                    CircularProgressIndicator(color = colors.onAccent)
                    Spacer(Modifier.height(16.dp))
                    Text("Leyendo y traduciendo el texto…", color = colors.muted)
                }
                is ImageState.Ready -> {
                    val shown = if (showOriginal && s.original != null) s.original else s.translated
                    val bitmap = remember(shown) { shown.asImageBitmap() }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        if (s.original != null) {
                            Text(
                                "Mantén pulsada la imagen para ver la original.",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.muted,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        Image(
                            bitmap,
                            contentDescription = if (showOriginal) "Imagen original" else "Imagen traducida",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .pointerInput(s.original) {
                                    if (s.original != null) detectTapGestures(onLongPress = { showOriginal = !showOriginal })
                                },
                        )
                    }
                }
                is ImageState.NeedsModel -> Centered {
                    val names = s.languages.joinToString(" y ") { ModelManager.displayName(it) }
                    Text(
                        buildString {
                            append("Para traducir se necesita el modelo de $names (≈30 MB, una sola vez).")
                            if (!s.onWifi) append("\nNo estás en Wi-Fi: se usarán datos móviles.")
                        },
                        color = colors.ink,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    if (s.downloading) CircularProgressIndicator(color = colors.onAccent)
                    else Button(onClick = vm::downloadModels) { Text("Descargar") }
                }
                is ImageState.Message -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(s.text, style = MaterialTheme.typography.bodyLarge, color = colors.ink, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = onClose) { Text("Cerrar") }
                    s.original?.let { original ->
                        Spacer(Modifier.height(16.dp))
                        Image(
                            remember(original) { original.asImageBitmap() },
                            contentDescription = "Imagen compartida",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}
