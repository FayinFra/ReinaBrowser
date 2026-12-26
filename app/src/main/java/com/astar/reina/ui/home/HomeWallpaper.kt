package com.astar.reina.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.astar.reina.data.image.HomeBackgroundStore
import com.astar.reina.ui.theme.LocalReinaColors

/**
 * Fondo de la pantalla de inicio: la imagen [name] recortada a pantalla completa y un velo del
 * color del tema, más denso arriba (saludo) y abajo (favoritos), para que el texto se lea.
 * Mientras se decodifica se ve el color del tema.
 */
@Composable
fun HomeWallpaper(store: HomeBackgroundStore, name: String, modifier: Modifier = Modifier) {
    val colors = LocalReinaColors.current
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val width = constraints.maxWidth
        var bitmap by remember(name) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(name, width) { bitmap = store.load(name, width)?.asImageBitmap() }
        Crossfade(bitmap, animationSpec = tween(FADE_MS), label = "fondo") { image ->
            if (image != null) {
                Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    *(if (colors.isDark) DARK_VEIL else LIGHT_VEIL)
                        .map { (stop, alpha) -> stop to colors.background.copy(alpha = alpha) }
                        .toTypedArray(),
                )
            )
        )
    }
}

private const val FADE_MS = 250
/** Altura (0 = arriba) y opacidad del velo. */
private val LIGHT_VEIL = listOf(0f to 0.70f, 0.35f to 0.25f, 1f to 0.45f)

/** Casi todos los fondos son claros: con texto claro encima, el velo oscuro tiene que tapar más. */
private val DARK_VEIL = listOf(0f to 0.82f, 0.30f to 0.76f, 0.55f to 0.45f, 1f to 0.50f)
