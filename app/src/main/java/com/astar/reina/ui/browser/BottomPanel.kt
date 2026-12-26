package com.astar.reina.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.astar.reina.core.UrlResolver
import com.astar.reina.ui.theme.LocalReinaColors
import com.astar.reina.ui.theme.MonoMedium

class BottomPanelActions(
    val onSubmit: (String) -> Unit,
    val onVoice: (() -> Unit)?,
    val onToggleTranslate: () -> Unit,
    val onBack: () -> Unit,
    val onForward: () -> Unit,
    val onReload: () -> Unit,
    val onShare: () -> Unit,
    val onBookmark: () -> Unit,
    val onNewTab: () -> Unit,
    val onShowTabs: () -> Unit,
    val onReturnToPage: () -> Unit,
    val onAutoTranslateChange: (Boolean) -> Unit,
    val onTranslateImagesChange: (Boolean) -> Unit,
    val onHistory: () -> Unit,
    val onDownloads: () -> Unit,
    val onImprove: () -> Unit,
    val onSettings: () -> Unit,
    val onToggleSiteAdBlock: () -> Unit,
    /** Se empezó o se dejó de editar la dirección (su teclado no oculta la barra). */
    val onAddressEditing: (Boolean) -> Unit = {},
)

@Composable
fun BottomPanel(
    state: BrowserUiState,
    isBookmarked: Boolean,
    autoTranslate: Boolean,
    translateImages: Boolean,
    /** Bloqueo en el sitio actual; null = no aplica (sin página o bloqueo apagado en Ajustes). */
    adBlockHere: Boolean?,
    tabCount: Int,
    actions: BottomPanelActions,
    modifier: Modifier = Modifier,
    /** Tira de pestañas del grupo, de borde a borde sobre la dirección. */
    groupStrip: (@Composable () -> Unit)? = null,
) {
    val colors = LocalReinaColors.current
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(26.dp),
        color = colors.panel,
        shadowElevation = 6.dp,
    ) {
        Column {
            groupStrip?.invoke()
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                if (!state.showHome && state.progress in 0..99) {
                    LinearProgressIndicator(
                        progress = { state.progress / 100f },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(2.dp),
                        color = colors.onAccent,
                        trackColor = colors.card,
                    )
                    Spacer(Modifier.height(4.dp))
                }
                AddressBar(state, actions)
                Spacer(Modifier.height(6.dp))
                NavRow(state, isBookmarked, autoTranslate, translateImages, adBlockHere, tabCount, actions)
            }
        }
    }
}

@Composable
private fun AddressBar(state: BrowserUiState, actions: BottomPanelActions) {
    val colors = LocalReinaColors.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf(TextFieldValue("")) }
    // Solo se sale del modo edición al PERDER el foco, no por el aviso inicial "sin foco".
    var hadFocus by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val showField = state.showHome || editing

    // Atrás mientras se edita la dirección: cancelar la edición, no navegar.
    BackHandler(enabled = editing) {
        editing = false
        focusManager.clearFocus()
    }

    LaunchedEffect(state.showHome) {
        if (state.showHome) value = TextFieldValue("")
        // Sin foco automático: el teclado solo aparece cuando el usuario toca la barra.
        focusManager.clearFocus()
    }
    LaunchedEffect(editing) { actions.onAddressEditing(editing) }
    LaunchedEffect(editing) {
        if (editing) {
            value = TextFieldValue(state.url, TextRange(0, state.url.length))
            focusRequester.requestFocus()
            keyboard?.show()
        } else {
            hadFocus = false
        }
    }

    fun submit() {
        val text = value.text
        if (text.isBlank()) return
        focusManager.clearFocus()
        editing = false
        value = TextFieldValue("")
        actions.onSubmit(text)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(colors.card)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showField) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) {
                    Text("Buscar o escribir URL", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                }
                BasicTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.onAccent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged {
                            if (it.isFocused) {
                                hadFocus = true
                            } else if (hadFocus) {
                                hadFocus = false
                                editing = false
                            }
                        },
                )
            }
            when {
                value.text.isNotEmpty() -> IconButton(onClick = { value = TextFieldValue("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Borrar", tint = colors.muted)
                }
                actions.onVoice != null && !editing -> IconButton(onClick = actions.onVoice) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Dictar", tint = colors.ink, modifier = Modifier.size(20.dp))
                }
            }
        } else {
            Row(
                Modifier.weight(1f).clickable { editing = true }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isInsecure) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = colors.warning, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("No seguro", style = MaterialTheme.typography.labelSmall, color = colors.warning)
                    Spacer(Modifier.size(8.dp))
                } else {
                    Icon(Icons.Rounded.Lock, contentDescription = "Conexión segura", tint = colors.muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(8.dp))
                }
                Text(
                    UrlResolver.displayHost(state.url),
                    style = MonoMedium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TranslateToggle(state, actions.onToggleTranslate)
        }
    }
}

@Composable
private fun TranslateToggle(state: BrowserUiState, onToggle: () -> Unit) {
    val colors = LocalReinaColors.current
    val active = state.translateEnabled && state.translationSupported
    val label = if (active) "Mostrar original" else "Traducir página"
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
    if (active && state.imagesBusy > 0) {
        // Indicador discreto: hay imágenes traduciéndose.
        CircularProgressIndicator(
            modifier = Modifier.size(40.dp),
            color = colors.onAccent,
            strokeWidth = 2.dp,
            trackColor = colors.accent,
        )
    }
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) colors.accent else colors.card)
            .clickable(enabled = state.translationSupported, onClickLabel = label, onClick = onToggle)
            .alpha(if (state.translationSupported) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Translate,
            contentDescription = label,
            tint = if (active) colors.onAccent else colors.muted,
            modifier = Modifier.size(20.dp),
        )
    }
    }
}

@Composable
private fun NavRow(
    state: BrowserUiState,
    isBookmarked: Boolean,
    autoTranslate: Boolean,
    translateImages: Boolean,
    adBlockHere: Boolean?,
    tabCount: Int,
    actions: BottomPanelActions,
) {
    val colors = LocalReinaColors.current
    var menu by remember { mutableStateOf(false) }
    val onPage = !state.showHome
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        val backEnabled = if (onPage) true else state.hasPage
        IconButton(onClick = { if (onPage) actions.onBack() else actions.onReturnToPage() }, enabled = backEnabled) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = if (onPage) "Atrás" else "Volver a la página",
                tint = if (backEnabled) colors.ink else colors.muted.copy(alpha = 0.4f),
            )
        }
        IconButton(onClick = actions.onBookmark) {
            Icon(
                if (onPage && isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                contentDescription = when {
                    !onPage -> "Editar favoritos"
                    isBookmarked -> "Quitar de favoritos"
                    else -> "Añadir a favoritos"
                },
                tint = colors.ink,
            )
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(colors.newTab).clickable(onClickLabel = "Nueva pestaña", onClick = actions.onNewTab),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Nueva pestaña", tint = colors.ink)
        }
        val tabsLabel = if (tabCount == 1) "1 pestaña abierta" else "$tabCount pestañas abiertas"
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Ver pestañas", onClick = actions.onShowTabs)
                .semantics { contentDescription = tabsLabel },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(24.dp).border(1.5.dp, colors.ink.copy(alpha = 0.7f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (tabCount > 99) ":D" else tabCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink,
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = "Más opciones", tint = colors.ink)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (onPage) {
                    DropdownMenuItem(
                        text = { Text("Adelante") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) },
                        enabled = state.canGoForward,
                        onClick = { menu = false; actions.onForward() },
                    )
                    DropdownMenuItem(
                        text = { Text("Recargar") },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                        onClick = { menu = false; actions.onReload() },
                    )
                    DropdownMenuItem(
                        text = { Text("Compartir enlace") },
                        leadingIcon = { Icon(Icons.Rounded.Share, null) },
                        onClick = { menu = false; actions.onShare() },
                    )
                    DropdownMenuItem(
                        text = { Text("Mejorar traducción") },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                        enabled = !state.improving,
                        onClick = { menu = false; actions.onImprove() },
                    )
                    if (adBlockHere != null) {
                        DropdownMenuItem(
                            text = { Text("Bloquear anuncios aquí") },
                            leadingIcon = { Icon(Icons.Rounded.Block, null) },
                            trailingIcon = { Checkbox(checked = adBlockHere, onCheckedChange = null) },
                            onClick = { menu = false; actions.onToggleSiteAdBlock() },
                        )
                    }
                    HorizontalDivider()
                }
                DropdownMenuItem(
                    text = { Text("Traducir automáticamente") },
                    trailingIcon = { Checkbox(checked = autoTranslate, onCheckedChange = null) },
                    onClick = { menu = false; actions.onAutoTranslateChange(!autoTranslate) },
                )
                DropdownMenuItem(
                    text = { Text("Traducir imágenes") },
                    trailingIcon = { Checkbox(checked = translateImages, onCheckedChange = null) },
                    onClick = { menu = false; actions.onTranslateImagesChange(!translateImages) },
                )
                DropdownMenuItem(
                    text = { Text("Historial de traducciones") },
                    leadingIcon = { Icon(Icons.Rounded.History, null) },
                    onClick = { menu = false; actions.onHistory() },
                )
                DropdownMenuItem(
                    text = { Text("Descargas") },
                    leadingIcon = { Icon(Icons.Rounded.Download, null) },
                    onClick = { menu = false; actions.onDownloads() },
                )
                DropdownMenuItem(
                    text = { Text("Ajustes") },
                    leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                    onClick = { menu = false; actions.onSettings() },
                )
            }
        }
    }
}
