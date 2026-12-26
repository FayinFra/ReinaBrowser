package com.astar.reina.ui.browser

import android.app.Activity
import android.content.pm.ActivityInfo
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.astar.reina.core.UrlResolver
import com.astar.reina.data.download.DownloadInfo
import com.astar.reina.ui.theme.LocalReinaColors

@Composable
fun DownloadDialog(info: DownloadInfo, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val size = if (info.size > 0) " (${Formatter.formatShortFileSize(context, info.size)})" else ""
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Descargar este archivo?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(info.name + size)
                Text("Desde ${UrlResolver.displayHost(info.url)}", style = MaterialTheme.typography.bodySmall)
                if (info.isApp) {
                    Text(
                        "Es una app. Instálala solo si confías en este sitio: puede dañar el teléfono o robar datos.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Descargar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Pulsación larga sobre una imagen; [linkActions] si además es un enlace. */
@Composable
fun ImageMenuDialog(
    menu: ImageMenu,
    onToggle: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    linkActions: LinkActions?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (menu.image.translated) "Imagen traducida" else "Imagen", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                if (menu.image.canToggle) {
                    LinkMenuItem(Icons.Rounded.Translate, if (menu.image.translated) "Ver original" else "Ver traducida") { onToggle(); onDismiss() }
                }
                LinkMenuItem(Icons.Rounded.Download, "Guardar imagen") { onSave(); onDismiss() }
                LinkMenuItem(Icons.Rounded.Share, "Compartir imagen") { onShare(); onDismiss() }
                if (linkActions != null) {
                    HorizontalDivider()
                    LinkMenuItems(linkActions, onDismiss)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** La página se cerró dos veces seguidas por falta de memoria: no se recarga sola. */
@Composable
fun PageGone(onReload: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalReinaColors.current
    Column(
        modifier.fillMaxSize().background(colors.background).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Esta página se cerró", style = MaterialTheme.typography.titleMedium, color = colors.ink)
        Text(
            "Necesita más memoria de la que hay libre. Cerrar otras apps puede ayudar.",
            style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center,
        )
        Button(onClick = onReload) { Text("Recargar") }
    }
}

/** Video a pantalla completa: sin barras del sistema, gira con el teléfono y no se apaga la pantalla. */
@Composable
fun FullscreenVideo(view: View, onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val activity = LocalContext.current as? Activity
    DisposableEffect(view) {
        val window = activity?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val orientation = activity?.requestedOrientation
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            bars?.show(WindowInsetsCompat.Type.systemBars())
            if (orientation != null) activity.requestedOrientation = orientation
        }
    }
    AndroidView(
        factory = { view.also { (it.parent as? ViewGroup)?.removeView(it) } },
        modifier = Modifier.fillMaxSize().background(Color.Black),
    )
}
