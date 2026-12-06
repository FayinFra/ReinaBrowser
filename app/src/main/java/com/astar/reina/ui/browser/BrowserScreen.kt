package com.astar.reina.ui.browser

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astar.reina.data.provider.ModelManager
import com.astar.reina.domain.model.Bookmark
import com.astar.reina.ui.bookmarks.BookmarkEditDialog
import com.astar.reina.ui.bookmarks.BookmarksEditorDialog
import com.astar.reina.ui.history.HistoryActivity
import com.astar.reina.ui.settings.SettingsActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import com.astar.reina.ui.home.HomeScreen
import com.astar.reina.ui.theme.LocalReinaColors
import com.astar.reina.domain.model.MascotLevel
import com.astar.reina.ui.mascot.MascotActions
import com.astar.reina.ui.mascot.MascotOverlay
import com.astar.reina.ui.mascot.PagePusher
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import androidx.compose.runtime.snapshotFlow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen(vm: BrowserViewModel) {
    val context = LocalContext.current
    val colors = LocalReinaColors.current
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val reading by vm.reading.collectAsStateWithLifecycle()
    val downloaded by vm.downloadedModels.collectAsStateWithLifecycle()
    val downloading by vm.downloadingModels.collectAsStateWithLifecycle()
    val modelPrompt by vm.modelPrompt.collectAsStateWithLifecycle()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val tabGroups by vm.groups.collectAsStateWithLifecycle()
    val groupOf by vm.groupOf.collectAsStateWithLifecycle()
    val activeTab by vm.activeTab.collectAsStateWithLifecycle()
    val adBlock by vm.adBlock.collectAsStateWithLifecycle()
    val imeVisible = WindowInsets.isImeVisible
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            val result = snackbar.showSnackbar(
                message = m.text,
                actionLabel = m.actionLabel,
                withDismissAction = m.actionLabel != null,
                duration = if (m.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) m.action?.invoke()
        }
    }

    var linkMenu by remember { mutableStateOf<String?>(null) }
    var showTabs by rememberSaveable { mutableStateOf(false) }

    val pool = remember { WebViewPool(context, vm) { linkMenu = it } }
    DisposableEffect(pool) {
        vm.onBeforeTabSwitch = pool::captureThumbnail
        onDispose {
            vm.onBeforeTabSwitch = null
            pool.saveAndDestroyAll()
        }
    }
    PoolLifecycle(pool)
    val scrolls = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val pagePusher = remember(pool) { PagePusher(pool::activeWebView) }
    // La foto de la mascota espera a que se cierre el aviso «Añadido a favoritos», que la taparía.
    val mascotBookmarked = remember(vm, snackbar) {
        vm.mascotBookmarked.onEach {
            delay(300) // el aviso se muestra un instante después del evento
            snapshotFlow { snackbar.currentSnackbarData }.first { it == null }
        }
    }
    val density = LocalDensity.current
    DisposableEffect(pool) {
        pool.onScrolled = { scrolls.tryEmit(Unit) }
        onDispose { pool.onScrolled = null }
    }
    LaunchedEffect(tabs) { pool.retain(tabs.map { it.id }.toSet()) }
    LaunchedEffect(adBlock) { pool.applyCosmetic(adBlock) }
    LaunchedEffect(Unit) { vm.loads.collect { load -> pool.peek(load.tabId)?.loadUrl(load.url) } }

    val tab = activeTab
    val webView: WebView? = tab?.let { t -> remember(t.id) { pool.obtain(t) } }
    LaunchedEffect(tab?.id) { tab?.let { pool.activate(it.id) } }

    val voiceIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
    }
    val voiceAvailable = remember { context.packageManager.queryIntentActivities(voiceIntent, 0).isNotEmpty() }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(vm::openInActiveTab)
        }
    }

    var bookmarkDialog by remember { mutableStateOf<BookmarkDialog?>(null) }
    var showBookmarksEditor by remember { mutableStateOf(false) }

    fun back() {
        when {
            state.showHome -> if (state.hasPage) vm.returnToPage() else vm.closeIfOpened()
            webView?.canGoBack() == true -> webView.goBack()
            // Sin historial: si otra pestaña la abrió se vuelve a ella; si no, a la pantalla de inicio.
            !vm.closeIfOpened() -> vm.goHome()
        }
    }

    val canCloseToOpener = tab?.openerId != null && tabs.any { it.id == tab.openerId }
    BackHandler(enabled = !state.showHome || state.hasPage || canCloseToOpener) { back() }

    fun shareLink(url: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        context.startActivity(Intent.createChooser(send, "Compartir enlace"))
    }

    val actions = BottomPanelActions(
        onSubmit = vm::openInActiveTab,
        onVoice = if (voiceAvailable) ({ voiceLauncher.launch(voiceIntent) }) else null,
        onToggleTranslate = vm::toggleTranslate,
        onBack = ::back,
        onForward = { if (webView?.canGoForward() == true) webView.goForward() },
        onReload = { webView?.reload() },
        onShare = { shareLink(state.url) },
        onBookmark = { if (state.showHome) showBookmarksEditor = true else vm.toggleBookmark() },
        onNewTab = { vm.newTab(group = null) },
        onShowTabs = {
            tab?.let(pool::captureThumbnail)
            showTabs = true
        },
        onReturnToPage = vm::returnToPage,
        onAutoTranslateChange = { vm.setAutoTranslate(it) },
        onTranslateImagesChange = vm::setTranslateImages,
        onHistory = { context.startActivity(Intent(context, HistoryActivity::class.java)) },
        onImprove = vm::startImprove,
        onSettings = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
        onToggleSiteAdBlock = {
            vm.toggleSiteAdBlock()?.let { config ->
                pool.applyCosmetic(config)
                webView?.reload()
            }
        },
    )

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .imePadding()
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (tab != null && webView != null) {
                    key(tab.id) {
                        AndroidView(
                            factory = { webView.also { (it.parent as? ViewGroup)?.removeView(it) } },
                            modifier = Modifier.fillMaxSize().statusBarsPadding(),
                        )
                    }
                }
                if (state.showHome) {
                    HomeScreen(
                        theme = settings.theme,
                        bookmarks = bookmarks,
                        reading = reading,
                        onContinueReading = vm::continueReading,
                        onRemoveReading = { vm.removeReading(it) },
                        featuredModels = BrowserViewModel.FEATURED_MODELS,
                        downloadedModels = downloaded,
                        downloadingModels = downloading,
                        onThemeChange = { vm.setTheme(it) },
                        onOpen = vm::openInActiveTab,
                        onAddBookmark = { bookmarkDialog = BookmarkDialog(null) },
                        onEditBookmark = { bookmarkDialog = BookmarkDialog(it) },
                        onDeleteBookmark = { vm.deleteBookmark(it.id) },
                        onMoveBookmark = { b, delta -> vm.moveBookmark(b.id, delta) },
                        onEditBookmarks = { showBookmarksEditor = true },
                        onModelClick = { vm.requestModels(setOf(it)) },
                    )
                }
                if (settings.mascotLevel != MascotLevel.OFF) {
                    MascotOverlay(
                        level = settings.mascotLevel,
                        home = settings.mascotHome,
                        shown = !showTabs && !imeVisible,
                        busy = state.improving ||
                            !state.showHome && state.translateEnabled && (state.progress < 100 || state.imagesBusy > 0),
                        tabCount = tabs.size,
                        scrolls = scrolls,
                        blocked = vm.mascotBlocked,
                        bookmarked = mascotBookmarked,
                        actions = MascotActions(
                            onHomeChange = vm::saveMascotHome,
                            onDisable = vm::disableMascot,
                            onOpenSettings = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
                            canPushPage = {
                                !state.showHome && state.hasPage && state.progress >= 100 &&
                                    !state.improveMode && !state.improving && pagePusher.canPush()
                            },
                            onPushPage = { dp -> pagePusher.push((dp * density.density).roundToInt()) },
                            onReturnPage = pagePusher::giveBack,
                        ),
                    )
                }
                if (!showTabs) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                if (!state.showHome && (state.improveMode || state.improving)) {
                    ImproveBanner(
                        improving = state.improving,
                        provider = vm.cloudProviderName,
                        onCancel = vm::cancelImprove,
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
                    )
                }
            }
            BottomPanel(
                state = state,
                isBookmarked = vm.isBookmarked(state.url, bookmarks),
                autoTranslate = settings.autoTranslate,
                translateImages = settings.translateImages,
                adBlockHere = vm.adBlockHere(adBlock, state.url),
                tabCount = tabs.size,
                actions = actions,
                modifier = Modifier.navigationBarsPadding(),
            )
        }

        if (showTabs) {
            BackHandler { showTabs = false }
            TabSwitcher(
                tabs = tabs,
                activeId = tab?.id,
                groups = tabGroups,
                groupOf = groupOf,
                onSelect = { vm.selectTab(it); showTabs = false },
                onClose = vm::closeTab,
                onNewTab = { group -> vm.newTab(group = group); showTabs = false },
                onCloseAll = { vm.closeAllTabs(); showTabs = false },
                onDismiss = { showTabs = false },
                groupActions = TabGroupActions(
                    create = vm::createGroup,
                    edit = vm::editGroup,
                    add = vm::addToGroup,
                    remove = { vm.removeFromGroup(listOf(it)) },
                    delete = vm::deleteGroup,
                ),
            )
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
        }
    }

    linkMenu?.let { url ->
        LinkMenu(
            url = url,
            onOpenInNewTab = { vm.openInBackground(url) },
            onCopy = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("Enlace", url))
            },
            onShare = { shareLink(url) },
            onDismiss = { linkMenu = null },
        )
    }
    modelPrompt?.let { prompt ->
        ModelDownloadDialog(prompt, onConfirm = vm::confirmModelDownload, onDismiss = vm::dismissModelPrompt)
    }
    bookmarkDialog?.let { dialog ->
        BookmarkEditDialog(
            bookmark = dialog.bookmark,
            onDismiss = { bookmarkDialog = null },
            onSave = { title, url ->
                if (dialog.bookmark == null) vm.addBookmark(title, url) else vm.updateBookmark(dialog.bookmark.id, title, url)
                bookmarkDialog = null
            },
        )
    }
    if (showBookmarksEditor) {
        BookmarksEditorDialog(
            bookmarks = bookmarks,
            onDismiss = { showBookmarksEditor = false },
            onAdd = { bookmarkDialog = BookmarkDialog(null) },
            onEdit = { bookmarkDialog = BookmarkDialog(it) },
            onDelete = { vm.deleteBookmark(it.id) },
            onMove = { b, delta -> vm.moveBookmark(b.id, delta) },
        )
    }
}

private data class BookmarkDialog(val bookmark: Bookmark?)

@Composable
private fun ImproveBanner(improving: Boolean, provider: String, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalReinaColors.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.ink.copy(alpha = 0.92f))
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (improving) {
            CircularProgressIndicator(Modifier.size(18.dp), color = colors.panel, strokeWidth = 2.dp)
            Spacer(Modifier.size(10.dp))
        }
        Text(
            if (improving) "Mejorando con $provider…" else "Toca el párrafo que quieres mejorar",
            color = colors.panel,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp),
        )
        if (!improving) TextButton(onClick = onCancel) { Text("Cancelar", color = colors.accent) }
    }
}

/** Pausa/reanuda la WebView visible con la Activity. Las WebViews las destruye el [WebViewPool]. */
@Composable
private fun PoolLifecycle(pool: WebViewPool) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, pool) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> pool.onActivityResume()
                Lifecycle.Event.ON_PAUSE -> pool.onActivityPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun ModelDownloadDialog(prompt: ModelPrompt, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val names = prompt.languages.joinToString(" y ") { ModelManager.displayName(it) }
    val size = if (prompt.languages.size > 1) "≈30 MB cada uno" else "≈30 MB"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Descargar modelo de $names") },
        text = {
            Text(
                buildString {
                    append("Se necesita para traducir en el dispositivo, sin conexión y sin costo ($size). Solo se descarga una vez.")
                    if (!prompt.onUnmeteredNetwork) append("\n\nNo estás en Wi-Fi: se usarán datos móviles.")
                }
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Descargar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ahora no") } },
    )
}
