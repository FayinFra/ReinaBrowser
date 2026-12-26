package com.astar.reina.ui.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.astar.reina.ReinaApp
import com.astar.reina.data.adblock.BlocklistInfo
import com.astar.reina.data.settings.Secret
import com.astar.reina.domain.QuotaPeriod
import com.astar.reina.domain.QuotaStatus
import com.astar.reina.domain.model.AppSettings
import com.astar.reina.domain.model.DarkMode
import com.astar.reina.domain.model.HomeBackgroundRotation
import com.astar.reina.domain.model.MascotLevel
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.SearchEngine
import com.astar.reina.ui.about.AboutActivity
import com.astar.reina.ui.components.label
import com.astar.reina.ui.theme.LocalReinaColors
import com.astar.reina.ui.theme.ReinaTheme
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ReinaApp).container
        setContent {
            val vm: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(container) } })
            val settings by vm.settings.collectAsStateWithLifecycle()
            val s = settings ?: return@setContent
            ReinaTheme(s.theme, s.darkMode) { SettingsScreen(vm, s, onClose = ::finish) }
        }
    }
}

private val Spanish = Locale.forLanguageTag("es")

@Composable
private fun SettingsScreen(vm: SettingsViewModel, s: AppSettings, onClose: () -> Unit) {
    val colors = LocalReinaColors.current
    val secrets by vm.secrets.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = colors.ink) }
            Text("Ajustes", style = MaterialTheme.typography.titleMedium, color = colors.ink)
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Section("Navegación") {
                Text("Buscador", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchEngine.entries.forEach { e ->
                        FilterChip(selected = e == s.searchEngine, onClick = { vm.setSearchEngine(e) }, label = { Text(e.label) })
                    }
                }
                SwitchRow("Traducir automáticamente", "Las páginas se abren ya traducidas.", s.autoTranslate, vm::setAutoTranslate)
                SwitchRow("Traducir imágenes", "Lee y traduce el texto dentro de las imágenes.", s.translateImages, vm::setTranslateImages)
                SwitchRow(
                    "Ocultar la barra al desplazar",
                    "La barra se esconde al bajar por la página y vuelve al subir.",
                    s.autoHideToolbar,
                    vm::setAutoHideToolbar,
                )
            }

            Section("Apariencia") {
                Text("Tema", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkMode.entries.forEach { m ->
                        FilterChip(selected = m == s.darkMode, onClick = { vm.setDarkMode(m) }, label = { Text(m.label) })
                    }
                }
                SwitchRow(
                    "Oscurecer también las páginas",
                    "Con el tema oscuro, oscurece los sitios que no tienen modo oscuro propio. Apágalo si alguno se ve raro.",
                    s.darkenPages,
                    vm::setDarkenPages,
                )
            }

            Section("Inicio") {
                Text("Fondo de la pantalla de inicio", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                // FlowRow: en pantallas estrechas los cuatro chips no caben en una fila.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HomeBackgroundRotation.entries.forEach { r ->
                        FilterChip(selected = r == s.homeBackground, onClick = { vm.setHomeBackground(r) }, label = { Text(r.label) })
                    }
                }
            }

            BookmarksSection(vm)

            Section("Mascota") {
                Text(
                    "Nivel de travesuras. Siempre se esconde mientras lees, y con una pulsación larga sobre ella puedes dormirla o desactivarla.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                MascotLevel.entries.forEach { level ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.setMascotLevel(level) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = level == s.mascotLevel, onClick = { vm.setMascotLevel(level) })
                        Column(Modifier.weight(1f)) {
                            Text(level.label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                            Text(level.description, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                        }
                    }
                }
            }

            AdBlockSection(vm, s)

            Section("Traducción en la nube") {
                SwitchRow(
                    "Usar la nube bajo demanda",
                    "Solo cuando eliges «Mejorar traducción», «Mejorar con la nube» o, si lo activas, en imágenes. " +
                        "Las páginas completas siempre se traducen en el teléfono.",
                    s.cloudEnabled,
                    vm::setCloudEnabled,
                )
                if (s.cloudEnabled) {
                    Text("Proveedor", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    SettingsViewModel.CLOUD_PROVIDERS.forEach { p ->
                        ProviderRow(
                            provider = p,
                            selected = p == s.cloudProvider,
                            configured = vm.isConfigured(p, s, secrets),
                            onSelect = { vm.setProvider(p) },
                        )
                    }
                    ProviderConfig(vm, s, secrets, test)
                    SwitchRow(
                        "Texto de imágenes con la nube",
                        "Mejor calidad en webtoons coreanos, pero gasta cuota: un capítulo son ~5 000–8 000 caracteres.",
                        s.cloudImages,
                        vm::setCloudImages,
                    )
                }
                Text(
                    "Privacidad: el texto que mejores se envía al proveedor elegido. Con la nube apagada, nada sale del teléfono.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }

            Section("Consumo de cuota") {
                quota.forEach { QuotaRow(it) }
                Text(
                    "Reina corta al 90 % del límite gratuito y cuenta solo lo que envía ella. " +
                        "Si usas la misma clave en otro sitio, el panel del proveedor es la referencia real.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }

            AboutRow()
        }
    }
}

@Composable
private fun BookmarksSection(vm: SettingsViewModel) {
    val colors = LocalReinaColors.current
    val result by vm.backupResult.collectAsStateWithLifecycle()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportBookmarks) }
    // Cada app de archivos declara el JSON a su manera: se muestran todos y se valida el contenido.
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importBookmarks) }
    Section("Favoritos") {
        Text(
            "Guarda una copia para no perderlos si cambias de teléfono. Al importar solo se añaden los que falten.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { export.launch("reina-favoritos-${LocalDate.now()}.json") }) { Text("Exportar") }
            OutlinedButton(onClick = { import.launch(arrayOf("*/*")) }) { Text("Importar") }
        }
        result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.ink) }
    }
}

@Composable
private fun AdBlockSection(vm: SettingsViewModel, s: AppSettings) {
    val colors = LocalReinaColors.current
    val info by vm.blocklist.collectAsStateWithLifecycle()
    val update by vm.blocklistUpdate.collectAsStateWithLifecycle()
    Section("Bloqueo de anuncios") {
        SwitchRow(
            "Bloquear anuncios y redirecciones",
            "Oculta anuncios e impide que las páginas te lleven a otro sitio sin que toques un enlace. " +
                "Antes de abrir Play Store u otra app, Reina siempre pregunta.",
            s.adBlock,
            vm::setAdBlock,
        )
        if (s.adBlock) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lista oisd small", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    Text(blocklistSubtitle(info), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
                if (update?.running == true) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    TextButton(onClick = vm::updateBlocklist) { Text("Actualizar") }
                }
            }
            update?.takeIf { !it.running }?.let { u ->
                Text(u.text, style = MaterialTheme.typography.bodySmall, color = if (u.ok == true) colors.muted else MaterialTheme.colorScheme.error)
            }
            if (s.adBlockExempt.isNotEmpty()) {
                Text("Sitios sin bloqueo", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                s.adBlockExempt.sorted().forEach { site ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(site, style = MaterialTheme.typography.bodyMedium, color = colors.ink, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.removeExemptSite(site) }) {
                            Icon(Icons.Rounded.Close, "Volver a bloquear en $site", tint = colors.muted)
                        }
                    }
                }
            }
            Text(
                "Si un sitio deja de funcionar, desactiva el bloqueo solo ahí desde el menú ⋯ › «Bloquear anuncios aquí».",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
    }
}

private fun blocklistSubtitle(info: BlocklistInfo?): String {
    if (info == null) return "Cargando…"
    val count = NumberFormat.getIntegerInstance(Spanish).format(info.entries)
    val date = info.lastModified?.take(10)?.let { iso ->
        runCatching {
            java.time.LocalDate.parse(iso).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Spanish))
        }.getOrNull()
    }
    return buildString {
        append("$count dominios")
        if (date != null) append(" · $date")
        if (!info.updated) append(" · incluida en la app")
    }
}

@Composable
private fun AboutRow() {
    val colors = LocalReinaColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.panel)
            .clickable { context.startActivity(android.content.Intent(context, AboutActivity::class.java)) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.astar.reina.R.drawable.ic_crown),
            contentDescription = null,
            modifier = if (colors.isDark) Modifier.size(32.dp).background(colors.swatch, CircleShape).padding(5.dp) else Modifier.size(28.dp),
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Acerca de Reina", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            Text(androidx.compose.ui.res.stringResource(com.astar.reina.R.string.about_settings_subtitle), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.muted)
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalReinaColors.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.panel).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onAccent)
        content()
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalReinaColors.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun providerSubtitle(p: ProviderId): String = when (p) {
    ProviderId.MYMEMORY -> "Sin cuenta · 5 000 caracteres/día (50 000 con correo)"
    ProviderId.AZURE -> "Clave y región · 2 millones de caracteres/mes"
    ProviderId.GOOGLE_V2 -> "Clave de API · 500 000 caracteres/mes"
    ProviderId.MLKIT -> ""
}

@Composable
private fun ProviderRow(provider: ProviderId, selected: Boolean, configured: Boolean, onSelect: () -> Unit) {
    val colors = LocalReinaColors.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.weight(1f)) {
            Text(provider.label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            Text(providerSubtitle(provider), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
        Text(
            if (configured) "Listo" else "Falta clave",
            style = MaterialTheme.typography.labelSmall,
            color = if (configured) colors.onAccent else colors.warning,
        )
    }
}

@Composable
private fun ProviderConfig(vm: SettingsViewModel, s: AppSettings, secrets: Set<Secret>, test: TestState?) {
    val colors = LocalReinaColors.current
    val p = s.cloudProvider
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (p) {
            ProviderId.MYMEMORY -> {
                SecretField(
                    label = "Correo (opcional)",
                    help = "Sube el límite a 50 000 caracteres al día. Solo se envía a MyMemory.",
                    saved = Secret.MYMEMORY_EMAIL in secrets,
                    isKey = false,
                    onSave = { vm.saveSecret(Secret.MYMEMORY_EMAIL, it) },
                    onRemove = { vm.removeSecret(Secret.MYMEMORY_EMAIL) },
                )
            }
            ProviderId.AZURE -> {
                SecretField(
                    label = "Clave de Azure Translator",
                    help = "Portal de Azure › tu recurso Translator (plan F0) › Claves y punto de conexión.",
                    saved = Secret.AZURE_KEY in secrets,
                    isKey = true,
                    onSave = { vm.saveSecret(Secret.AZURE_KEY, it) },
                    onRemove = { vm.removeSecret(Secret.AZURE_KEY) },
                )
                var region by rememberSaveable(s.azureRegion) { mutableStateOf(s.azureRegion) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = region,
                        onValueChange = { region = it },
                        label = { Text("Región (p. ej. eastus)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    if (region.trim().lowercase() != s.azureRegion) {
                        TextButton(onClick = { vm.setAzureRegion(region) }) { Text("Guardar") }
                    }
                }
            }
            ProviderId.GOOGLE_V2 -> SecretField(
                label = "Clave de API de Google Cloud",
                help = "Requiere un proyecto con la API Cloud Translation y facturación activadas.",
                saved = Secret.GOOGLE_KEY in secrets,
                isKey = true,
                onSave = { vm.saveSecret(Secret.GOOGLE_KEY, it) },
                onRemove = { vm.removeSecret(Secret.GOOGLE_KEY) },
            )
            ProviderId.MLKIT -> Unit
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { vm.test(p) }, enabled = test?.running != true && vm.isConfigured(p, s, secrets)) {
                Text("Probar")
            }
            Spacer(Modifier.size(12.dp))
            val current = test?.takeIf { it.provider == p }
            when {
                current == null -> Unit
                current.running -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.onAccent)
                else -> {
                    Icon(
                        if (current.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        null,
                        tint = if (current.ok) colors.onAccent else colors.warning,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(current.text, style = MaterialTheme.typography.bodySmall, color = colors.ink)
                }
            }
        }
    }
}

/** Nunca se muestra el valor guardado: solo si existe, para cambiarlo o borrarlo. */
@Composable
private fun SecretField(
    label: String,
    help: String,
    saved: Boolean,
    isKey: Boolean,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalReinaColors.current
    var editing by rememberSaveable(saved) { mutableStateOf(!saved) }
    var value by rememberSaveable { mutableStateOf("") }
    Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
    if (!editing) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isKey) "••••••••••••  Guardada (cifrada)" else "Guardado (cifrado)",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { value = ""; editing = true }) { Text("Cambiar") }
            TextButton(onClick = onRemove) { Text("Borrar", color = colors.warning) }
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                placeholder = { Text(if (isKey) "Pega la clave" else "tu@correo.com") },
                visualTransformation = if (isKey) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (isKey) KeyboardType.Password else KeyboardType.Email,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { onSave(value); value = ""; editing = false },
                enabled = value.isNotBlank() && (isKey || value.contains('@')),
            ) { Text("Guardar") }
            if (saved) TextButton(onClick = { value = ""; editing = false }) { Text("Cancelar") }
        }
    }
    Text(help, style = MaterialTheme.typography.bodySmall, color = colors.muted)
}

@Composable
private fun QuotaRow(q: QuotaStatus) {
    val colors = LocalReinaColors.current
    val nf = NumberFormat.getIntegerInstance(Spanish)
    val fraction = (q.used.toFloat() / q.cutoff).coerceIn(0f, 1f)
    Column {
        Row {
            Text(q.provider.label, style = MaterialTheme.typography.bodyMedium, color = colors.ink, modifier = Modifier.weight(1f))
            Text(
                "${nf.format(q.used)} / ${nf.format(q.cutoff)} ${if (q.limit.period == QuotaPeriod.DAY) "hoy" else "este mes"}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = if (fraction >= 1f) colors.warning else colors.onAccent,
            trackColor = colors.card,
            drawStopIndicator = {},
        )
    }
}
