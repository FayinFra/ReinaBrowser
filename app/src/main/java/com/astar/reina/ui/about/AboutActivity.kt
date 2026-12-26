package com.astar.reina.ui.about

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astar.reina.R
import com.astar.reina.ReinaApp
import com.astar.reina.ui.theme.LocalReinaColors
import com.astar.reina.ui.theme.ReinaTheme

/**
 * «Acerca de Reina». Los textos y la foto son recursos: los genéricos están en `src/generic/res`
 * y, si existe, `src/personal/res` (fuera de git) los reemplaza (ver app/build.gradle.kts).
 */
class AboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ReinaApp).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings ?: return@setContent
            ReinaTheme(s.theme, s.darkMode) { AboutScreen(onClose = ::finish) }
        }
    }
}

/** Foto recortada en círculo con el borde difuminado (degradado radial como máscara). */
@Composable
private fun SoftCirclePhoto(res: Int, description: String, background: Color) {
    Image(
        painterResource(res),
        contentDescription = description,
        modifier = Modifier
            .size(240.dp)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawCircle(background)
                drawContent()
                drawRect(
                    Brush.radialGradient(
                        0f to Color.Black,
                        0.80f to Color.Black,
                        1f to Color.Transparent,
                        center = center,
                        radius = size.minDimension / 2,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    )
}

@Composable
private fun AboutScreen(onClose: () -> Unit) {
    val colors = LocalReinaColors.current
    val context = LocalContext.current
    val version = runCatching {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName
    }.getOrNull().orEmpty()

    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = colors.ink) }
            Text("Acerca de Reina", style = MaterialTheme.typography.titleMedium, color = colors.ink)
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(132.dp).clip(CircleShape).background(colors.swatch), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_crown_large), contentDescription = null, modifier = Modifier.size(84.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("Reina", style = MaterialTheme.typography.headlineLarge, color = colors.ink)
            Text(
                "Navegador traductor",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            Spacer(Modifier.height(28.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.panel)
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.about_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onAccent,
                    textAlign = TextAlign.Center,
                )
                stringArrayResource(R.array.about_paragraphs).forEach { paragraph ->
                    Text(
                        paragraph,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                        color = colors.ink,
                        textAlign = TextAlign.Center,
                    )
                }
                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = colors.warning.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(R.string.about_closing),
                        style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                        color = colors.muted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.about_signature),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onAccent,
                        textAlign = TextAlign.Center,
                    )
                }
                if (booleanResource(R.bool.about_has_photo)) {
                    Spacer(Modifier.height(4.dp))
                    SoftCirclePhoto(R.drawable.about_photo, stringResource(R.string.about_photo_description), colors.accent)
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                "Hecha a mano, sin anuncios ni rastreadores.\nTraduce en tu teléfono; la nube, solo cuando tú la pides.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                textAlign = TextAlign.Center,
            )
            if (version.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text("Versión $version", style = MaterialTheme.typography.labelSmall, color = colors.muted)
            }
        }
    }
}
