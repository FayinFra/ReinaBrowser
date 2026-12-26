package com.astar.reina.ui.browser

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.core.content.FileProvider
import com.astar.reina.core.AcceptTypes
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.View
import android.view.ViewGroup
import com.astar.reina.domain.model.HomeBackgroundRotation
import com.astar.reina.ui.home.HomeWallpaper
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
import androidx.compose.runtime.rememberUpdatedState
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
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onEach
import androidx.compose.runtime.snapshotFlow
import android.os.SystemClock
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen(vm: BrowserViewModel) {
    val context = LocalContext.current
    val colors = LocalReinaColors.current
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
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

    // collectLatest: al cerrar o mover varias seguidas, el aviso de la última sustituye al anterior.
    LaunchedEffect(Unit) {
        val closed = vm.tabClosed.map { closed ->
            val title = tabTitle(closed.tab.state.value).let { if (it.length > 40) it.take(39).trimEnd() + "…" else it }
            UiMessage("Se cerró «$title»", "Deshacer") { vm.reopenTab(closed) }
        }
        merge(closed, vm.tabsMoved).collectLatest { m ->
            val result = snackbar.showSnackbar(m.text, m.actionLabel, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) m.action?.invoke()
        }
    }

    var fullscreen by remember { mutableStateOf<FullscreenRequest?>(null) }
    var linkMenu by remember { mutableStateOf<String?>(null) }
    var showTabs by rememberSaveable { mutableStateOf(false) }
    // Grupo en el que se abre el selector (null = pantalla principal).
    var tabsGroup by remember { mutableStateOf<Long?>(null) }
    // Un enlace de otra app no puede quedar escondido detrás del selector.
    LaunchedEffect(Unit) { vm.externalOpened.collect { showTabs = false } }

    val pool = remember { WebViewPool(context, vm) { linkMenu = it } }
    DisposableEffect(pool) {
        vm.onBeforeTabSwitch = pool::captureThumbnail
        vm.onBeforeTabClose = pool::keepState
        onDispose {
            vm.onBeforeTabSwitch = null
            vm.onBeforeTabClose = null
            pool.saveAndDestroyAll()
        }
    }
    PoolLifecycle(pool, onPause = { vm.activeTab.value?.let(pool::captureThumbnail) })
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

    // ---- Barra que se oculta al desplazar (ToolbarAutoHide) ----
    val autoHide = remember { ToolbarAutoHide() }
    var barOffset by remember { mutableFloatStateOf(0f) } // px; 0 = visible
    var barHeight by remember { mutableIntStateOf(0) } // px, con el margen de la barra del sistema
    var addressEditing by remember { mutableStateOf(false) }
    val barScope = rememberCoroutineScope()
    val barJob = remember { arrayOfNulls<Job>(1) }
    suspend fun slideBar(to: Float) {
        val from = barOffset
        if (from == to) return
        animate(from, to, animationSpec = tween(BAR_ANIMATION_MS)) { v, _ ->
            autoHide.animatedTo(v)
            barOffset = v
        }
    }
    // Al terminar el gesto (sin dedo y sin scroll durante un instante) se acomoda del todo.
    fun settleBarLater() {
        barJob[0]?.cancel()
        barJob[0] = barScope.launch {
            delay(ToolbarAutoHide.SETTLE_DELAY_MS)
            if (autoHide.isTouching) return@launch
            val from = barOffset
            val to = autoHide.settle()
            autoHide.animatedTo(from)
            slideBar(to)
        }
    }
    fun showBar() {
        barJob[0]?.cancel()
        autoHide.show()
        autoHide.animatedTo(barOffset)
        barJob[0] = barScope.launch { slideBar(0f) }
    }
    DisposableEffect(pool, pagePusher) {
        pool.onScrollDelta = { dy, y ->
            barJob[0]?.cancel()
            barOffset = autoHide.onScroll(dy, y, SystemClock.uptimeMillis(), programmatic = pagePusher.isMoving)
            settleBarLater()
        }
        pool.onTouch = { down ->
            if (down) {
                barJob[0]?.cancel()
                autoHide.onTouchDown()
            } else {
                autoHide.onTouchUp(SystemClock.uptimeMillis())
                settleBarLater()
            }
        }
        onDispose {
            pool.onScrollDelta = null
            pool.onTouch = null
        }
    }
    LaunchedEffect(barHeight) { autoHide.height = barHeight.toFloat() }
    val pageFullHeight = barOffset > 0f
    LaunchedEffect(pageFullHeight, barHeight) { autoHide.onPageResized(SystemClock.uptimeMillis()) }
    LaunchedEffect(tabs) { pool.retain(tabs.map { it.id }.toSet()) }
    LaunchedEffect(adBlock) { pool.applyCosmetic(adBlock) }
    LaunchedEffect(settings.darkenPages) { pool.darkenPages = settings.darkenPages }
    LaunchedEffect(Unit) { vm.loads.collect { load -> pool.load(load.tabId, load.url) } }

    val tab = activeTab
    val webView: WebView? = tab?.let { t ->
        // Una página que se cerró por memoria no se vuelve a crear hasta que el usuario la recargue.
        remember(t.id, pool.revision) { if (t.state.value.gone) null else pool.obtain(t) }
    }
    LaunchedEffect(tab?.id, webView) { tab?.let { pool.activate(it.id) } }

    // ---- Archivos: subir, descargar y compartir ----
    val pendingDownload by vm.files.pending.collectAsStateWithLifecycle()
    val imageMenu by vm.files.imageMenu.collectAsStateWithLifecycle()
    val fileCallback = remember { arrayOfNulls<ValueCallback<Array<Uri>>>(1) }
    // Siempre se responde, también al cancelar: si no, la página no vuelve a abrir el selector.
    fun answerFileChooser(uris: Array<Uri>?) {
        fileCallback[0]?.onReceiveValue(uris)
        fileCallback[0] = null
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        answerFileChooser(chosenFiles(context, result.data.takeIf { result.resultCode == Activity.RESULT_OK }))
    }
    val saveRequest = remember { arrayOfNulls<SaveAsRequest>(1) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        saveRequest[0]?.let { vm.files.onSaveAs(it, result.data?.data.takeIf { result.resultCode == Activity.RESULT_OK }) }
        saveRequest[0] = null
    }
    LaunchedEffect(Unit) {
        vm.files.saveAs.collect { request ->
            saveRequest[0] = request
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(request.mime).putExtra(Intent.EXTRA_TITLE, request.name)
            runCatching { saveLauncher.launch(intent) }.onFailure { vm.message("No se pudo abrir el selector de archivos.") }
        }
    }
    LaunchedEffect(Unit) {
        vm.files.shares.collect { file ->
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            val send = Intent(Intent.ACTION_SEND)
                .setType(context.contentResolver.getType(uri) ?: "image/*")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, "Compartir imagen"))
        }
    }
    DisposableEffect(pool) {
        pool.onFileChooser = { callback, params ->
            answerFileChooser(null)
            fileCallback[0] = callback
            runCatching { fileLauncher.launch(fileChooserIntent(params)) }.onFailure {
                fileCallback[0] = null
                vm.message("No se pudo abrir el selector de archivos.")
            }.isSuccess
        }
        pool.onFullscreen = { view, callback ->
            fullscreen = if (view != null && callback != null) FullscreenRequest(view, callback) else null
        }
        onDispose {
            answerFileChooser(null)
            pool.onFileChooser = null
            pool.onFullscreen = null
        }
    }
    fun leaveFullscreen() {
        val video = fullscreen
        fullscreen = null
        video?.leave()
    }
    // Al cambiar de pestaña, el video deja la pantalla completa.
    LaunchedEffect(tab?.id) { leaveFullscreen() }

    // La barra vuelve: página nueva o cambio de pestaña; queda fija en el inicio o si está
    // apagado en Ajustes. Con el teclado de un formulario de la página se oculta (deja sitio a la
    // página); con el de la barra de direcciones se queda, porque ahí se escribe.
    val barCanHide = settings.autoHideToolbar && !state.showHome
    val barForcedHidden = barCanHide && imeVisible && !addressEditing
    LaunchedEffect(barCanHide) {
        if (!barCanHide) showBar()
        autoHide.enabled = barCanHide
    }
    LaunchedEffect(barForcedHidden) {
        barJob[0]?.cancel()
        val from = barOffset
        autoHide.forcedHidden = barForcedHidden
        val to = autoHide.offset
        autoHide.animatedTo(from)
        barJob[0] = barScope.launch { slideBar(to) }
    }
    LaunchedEffect(tab?.id, state.url) { showBar() }

    // Tira del grupo de la pestaña activa; con el teclado abierto se quita para dejar sitio.
    val stripGroup = tab?.let { t -> groupOf[t.id] }?.let { id -> tabGroups.firstOrNull { it.id == id } }
        ?.takeUnless { addressEditing || imeVisible && !barForcedHidden }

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
        onReload = { if (state.gone) vm.reloadGonePage() else webView?.reload() },
        onShare = { shareLink(state.url) },
        onBookmark = { if (state.showHome) showBookmarksEditor = true else vm.toggleBookmark() },
        onNewTab = { vm.newTab(group = null) },
        onShowTabs = {
            tab?.let(pool::captureThumbnail)
            tabsGroup = null
            showTabs = true
        },
        onReturnToPage = vm::returnToPage,
        onAutoTranslateChange = { vm.setAutoTranslate(it) },
        onTranslateImagesChange = vm::setTranslateImages,
        onHistory = { context.startActivity(Intent(context, HistoryActivity::class.java)) },
        onDownloads = vm.files::openDownloads,
        onImprove = vm::startImprove,
        onSettings = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
        onAddressEditing = { addressEditing = it },
        onToggleSiteAdBlock = {
            vm.toggleSiteAdBlock()?.let { config ->
                pool.applyCosmetic(config)
                webView?.reload()
            }
        },
    )

    // La página deja sitio a la barra solo cuando esta se ve del todo; en cuanto empieza a
    // ocultarse ocupa también su sitio (sin huecos detrás), salvo la barra del sistema.
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Con el teclado abierto, imePadding ya deja el margen de la barra del sistema.
    val pageBottom = when {
        !pageFullHeight -> with(density) { barHeight.toDp() }
        imeVisible -> 0.dp
        else -> navBarInset
    }

    // Fondo del inicio: se elige cada vez que aparece el inicio (o cambia el ajuste).
    var homeBackground by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.showHome, settings.homeBackground) {
        if (state.showHome) homeBackground = vm.pickHomeBackground(settings.homeBackground)
    }
    val wallpaper = homeBackground.takeIf { state.showHome && settings.homeBackground != HomeBackgroundRotation.OFF }

    Box(Modifier.fillMaxSize()) {
        // Detrás de todo, también de la barra inferior.
        if (wallpaper != null) HomeWallpaper(vm.homeBackgrounds, wallpaper)
        Box(
            Modifier
                .fillMaxSize()
                .then(if (wallpaper != null) Modifier else Modifier.background(colors.background))
                .imePadding()
        ) {
            Box(Modifier.fillMaxSize().padding(bottom = pageBottom)) {
                if (tab != null && webView != null) {
                    key(webView) {
                        AndroidView(
                            factory = { webView.also { (it.parent as? ViewGroup)?.removeView(it) } },
                            modifier = Modifier.fillMaxSize().statusBarsPadding(),
                            // Con el fondo del inicio, la página de detrás no debe asomar.
                            update = { it.visibility = if (wallpaper != null) View.INVISIBLE else View.VISIBLE },
                        )
                    }
                }
                if (state.gone && !state.showHome) PageGone(onReload = vm::reloadGonePage)
                if (state.showHome) {
                    HomeScreen(
                        theme = settings.theme,
                        bookmarks = bookmarks,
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
                        overWallpaper = wallpaper != null,
                    )
                }
                if (settings.mascotLevel != MascotLevel.OFF) {
                    MascotOverlay(
                        level = settings.mascotLevel,
                        home = settings.mascotHome,
                        shown = !showTabs && !imeVisible && fullscreen == null,
                        busy = state.improving ||
                            !state.showHome && state.translateEnabled && (state.progress < 100 || state.imagesBusy > 0),
                        tabCount = tabs.size,
                        toolbarVisible = !pageFullHeight,
                        // Trepa más en el inicio que sobre una página, para no tapar la lectura;
                        // nada con «Mejorar», que espera un toque en el párrafo.
                        climbFraction = when {
                            state.improveMode || state.improving -> 0f
                            state.showHome -> MASCOT_CLIMB_HOME
                            else -> MASCOT_CLIMB_PAGE
                        },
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
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { barHeight = it.height }
                    .offset { IntOffset(0, barOffset.roundToInt()) }
                    .navigationBarsPadding(),
                groupStrip = stripGroup?.let { group ->
                    {
                        TabGroupStrip(
                            group = group,
                            tabs = tabs.filter { groupOf[it.id] == group.id },
                            activeId = tab?.id,
                            onSelect = vm::selectTab,
                            onClose = { vm.closeTab(it, undoable = true) },
                            onOpenGroup = {
                                tab?.let(pool::captureThumbnail)
                                tabsGroup = group.id
                                showTabs = true
                            },
                            onNewTab = { vm.newTab(group = group.id) },
                        )
                    }
                },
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
                onClose = { vm.closeTab(it, undoable = true) },
                onNewTab = { group -> vm.newTab(group = group); showTabs = false },
                onCloseAll = { vm.closeAllTabs(); showTabs = false },
                onDismiss = { showTabs = false },
                groupActions = TabGroupActions(
                    create = vm::createGroup,
                    edit = vm::editGroup,
                    add = vm::addToGroup,
                    remove = vm::removeFromGroup,
                    reorder = vm::reorderTabs,
                    delete = vm::deleteGroup,
                ),
                initialGroup = tabsGroup,
            )
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 88.dp))
        }
        fullscreen?.let { video -> key(video) { FullscreenVideo(video.view, onExit = ::leaveFullscreen) } }
    }

    fun linkActions(url: String) = LinkActions(
        onOpenInNewTab = { vm.openInBackground(url) },
        onOpenInGroup = { vm.openInGroup(url) },
        onCopy = {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Enlace", url))
        },
        onShare = { shareLink(url) },
    )
    linkMenu?.let { url -> LinkMenu(url = url, actions = linkActions(url), onDismiss = { linkMenu = null }) }
    imageMenu?.let { menu ->
        ImageMenuDialog(
            menu = menu,
            onToggle = { vm.toggleImage(menu.image.id) },
            onSave = { vm.files.saveImage(menu) },
            onShare = { vm.files.shareImage(menu) },
            linkActions = menu.image.link?.let(::linkActions),
            onDismiss = vm.files::dismissImageMenu,
        )
    }
    pendingDownload?.let { DownloadDialog(it, onConfirm = vm.files::confirmDownload, onDismiss = vm.files::dismissDownload) }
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

/** Video que pidió pantalla completa. */
private class FullscreenRequest(val view: View, private val callback: WebChromeClient.CustomViewCallback) {
    fun leave() = callback.onCustomViewHidden()
}

private fun fileChooserIntent(params: WebChromeClient.FileChooserParams): Intent {
    val types = AcceptTypes.toMimeTypes(params.acceptTypes.orEmpty().toList(), MimeTypeMap.getSingleton()::getMimeTypeFromExtension)
    return Intent(Intent.ACTION_GET_CONTENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType(types.singleOrNull() ?: "*/*")
        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE)
        .apply { if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray()) }
}

/** Archivos elegidos; solo contenido de otras apps, nunca rutas ni archivos internos de Reina. */
private fun chosenFiles(context: Context, data: Intent?): Array<Uri>? {
    val clip = data?.clipData
    val uris = if (clip != null) (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } else listOfNotNull(data?.data)
    return uris.filter { it.scheme == "content" && it.authority?.startsWith(context.packageName) != true }
        .toTypedArray().takeIf { it.isNotEmpty() }
}

private data class BookmarkDialog(val bookmark: Bookmark?)

/** Duración del deslizamiento de la barra al acomodarse o volver. */
private const val BAR_ANIMATION_MS = 180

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
private fun PoolLifecycle(pool: WebViewPool, onPause: () -> Unit) {
    val currentOnPause by rememberUpdatedState(onPause)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, pool) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> pool.onActivityResume()
                Lifecycle.Event.ON_PAUSE -> {
                    currentOnPause() // miniatura al día por si el sistema cierra la app
                    pool.onActivityPause()
                }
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

/** Hasta qué fracción de la altura puede trepar la mascota en el inicio y sobre una página. */
private const val MASCOT_CLIMB_HOME = 0.60f
private const val MASCOT_CLIMB_PAGE = 0.35f
