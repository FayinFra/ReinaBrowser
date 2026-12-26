package com.astar.reina.ui.browser

import com.astar.reina.domain.model.HomeBackgroundRotation
import com.astar.reina.ui.home.HomeBackgroundPicker
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astar.reina.core.AppContainer
import com.astar.reina.core.Sites
import com.astar.reina.core.UrlResolver
import com.astar.reina.data.adblock.NavigationGuard
import com.astar.reina.data.provider.ModelManager
import com.astar.reina.data.settings.SavedGroup
import com.astar.reina.data.settings.SavedTab
import com.astar.reina.data.settings.SavedTabs
import com.astar.reina.data.webbridge.ImageTranslationQueue
import com.astar.reina.data.webbridge.PageImage
import com.astar.reina.data.webbridge.PageTranslationBridge
import com.astar.reina.data.webbridge.RenderedImageServer
import com.astar.reina.domain.model.AppSettings
import com.astar.reina.domain.model.Bookmark
import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.SearchEngine
import com.astar.reina.domain.model.ThemeId
import com.astar.reina.ui.components.cloudFallbackMessage
import com.astar.reina.ui.components.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.channels.BufferOverflow
import com.astar.reina.domain.model.MascotLevel
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.MutableSharedFlow

data class BrowserUiState(
    val showHome: Boolean = true,
    val hasPage: Boolean = false,
    val url: String = "",
    val title: String = "",
    val progress: Int = 100,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    /** Modo de la página actual: true = traducida. */
    val translateEnabled: Boolean = true,
    val pageLang: String? = null,
    val translatedSegments: Int = 0,
    val translatedImages: Int = 0,
    /** Imágenes en cola o procesándose. */
    val imagesBusy: Int = 0,
    val translationSupported: Boolean = true,
    /** «Mejorar traducción»: esperando que el usuario toque un párrafo. */
    val improveMode: Boolean = false,
    /** Un párrafo se está traduciendo en la nube. */
    val improving: Boolean = false,
    /** El sistema la cerró dos veces seguidas por memoria: espera a que el usuario la recargue. */
    val gone: Boolean = false,
) {
    val isInsecure: Boolean get() = url.startsWith("http://", ignoreCase = true)
}

data class ModelPrompt(val languages: Set<String>, val onUnmeteredNetwork: Boolean)

/** Aviso en la barra inferior; con [actionLabel] y [action] lleva botón. */
class UiMessage(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

/** Bloqueo de anuncios y redirecciones: global y sitios exceptuados. */
data class AdBlockConfig(val enabled: Boolean = true, val exempt: Set<String> = emptySet()) {
    fun activeFor(site: String?): Boolean = enabled && (site == null || site !in exempt)
}

/** Cargar [url] en la WebView de la pestaña [tabId] (que ya existe). */
data class TabLoad(val tabId: Long, val url: String)

/** Pestaña recién cerrada desde el selector: lo necesario para «Deshacer». */
class ClosedTab internal constructor(
    internal val tab: BrowserTab,
    internal val index: Int,
    internal val group: TabGroup?,
    internal val groupIndex: Int,
    /** Si era la activa, la pestaña que ocupó su lugar. */
    internal val replacedBy: Long?,
    /** Pestaña vacía que se abrió porque la cerrada era la última. */
    internal val placeholderId: Long?,
)

/**
 * Una pestaña. No guarda la WebView (vive en la UI, ver [WebViewPool]); sí su estado, su puente
 * de traducción y, si se hibernó, el historial de la WebView.
 */
class BrowserTab internal constructor(
    val id: Long,
    initial: BrowserUiState,
    val openerId: Long?,
    /** Nombre de su miniatura en disco; a diferencia de [id], se conserva entre arranques. */
    internal val thumbnailKey: String = UUID.randomUUID().toString(),
) {
    internal val mutableState = MutableStateFlow(initial)
    val state: StateFlow<BrowserUiState> = mutableState.asStateFlow()

    /** Miniatura para el selector de pestañas (captura al salir de la pestaña). */
    val thumbnail = MutableStateFlow<Bitmap?>(null)
    val favicon = MutableStateFlow<Bitmap?>(null)

    internal lateinit var bridge: PageTranslationBridge

    /** Sitio de la página abierta (lo lee el hilo de la WebView al filtrar recursos). */
    @Volatile
    internal var pageSite: String? = Sites.siteOf(initial.url)

    internal var lastIcon: Pair<String, ByteArray>? = null

    /** Historial de la WebView guardado al hibernarla (o al recrear la Activity). */
    var savedWebState: Bundle? = null
}

class BrowserViewModel(private val container: AppContainer) : ViewModel() {
    // ---------- Fondo de la pantalla de inicio ----------

    val homeBackgrounds get() = container.homeBackgrounds
    private var lastHomeBackground: Int? = null

    /** Fondo que toca ahora en el inicio según [rotation], o null (sin fondos o desactivado). */
    fun pickHomeBackground(rotation: HomeBackgroundRotation): String? {
        val names = homeBackgrounds.names
        val localSeconds = java.time.LocalDateTime.now().toEpochSecond(java.time.ZoneOffset.UTC)
        val index = HomeBackgroundPicker.pick(
            count = names.size,
            rotation = rotation,
            period = HomeBackgroundPicker.periodOf(rotation, localSeconds),
            previous = lastHomeBackground,
        ) ?: return null
        lastHomeBackground = index
        return names[index]
    }


    val settings: StateFlow<AppSettings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val bookmarks: StateFlow<List<Bookmark>> =
        container.bookmarks.bookmarks.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val downloadedModels: StateFlow<Set<String>> = container.modelManager.downloaded
    val downloadingModels: StateFlow<Set<String>> = container.modelManager.downloading

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** Se abrió un enlace de otra app: la página tiene que quedar a la vista. */
    private val _externalOpened = Channel<Unit>(Channel.CONFLATED)
    val externalOpened = _externalOpened.receiveAsFlow()

    private val _loads = Channel<TabLoad>(Channel.BUFFERED)
    val loads = _loads.receiveAsFlow()

    // ---------- Pestañas ----------

    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTab = MutableStateFlow<BrowserTab?>(null)
    val activeTab: StateFlow<BrowserTab?> = _activeTab.asStateFlow()

    /** Grupos de pestañas, en el orden en que se crearon. */
    private val _groups = MutableStateFlow<List<TabGroup>>(emptyList())
    val groups: StateFlow<List<TabGroup>> = _groups.asStateFlow()

    /** Grupo de cada pestaña agrupada (id de pestaña → id de grupo). */
    private val _groupOf = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val groupOf: StateFlow<Map<Long, Long>> = _groupOf.asStateFlow()

    private var nextGroupId = 1L

    /** Estado de la pestaña activa. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<BrowserUiState> = _activeTab
        .flatMapLatest { it?.state ?: flowOf(BrowserUiState()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, BrowserUiState())

    private var nextTabId = 1L
    private var restored = false

    /** Enlaces que llegaron antes de restaurar las pestañas guardadas. */
    private val pendingExternal = ArrayList<String>()

    /** La UI captura la miniatura de la pestaña que deja de verse. */
    var onBeforeTabSwitch: ((BrowserTab) -> Unit)? = null

    /** La UI guarda el historial de la WebView de una pestaña que se cierra, por si se deshace. */
    var onBeforeTabClose: ((BrowserTab) -> Unit)? = null

    private val _tabClosed = MutableSharedFlow<ClosedTab>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Pestaña cerrada desde el selector (aviso «Deshacer», solo para la última). */
    val tabClosed: SharedFlow<ClosedTab> = _tabClosed.asSharedFlow()

    /** Pestañas añadidas a un grupo o sacadas de él, con su «Deshacer». */
    private val _tabsMoved = MutableSharedFlow<UiMessage>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val tabsMoved = _tabsMoved.asSharedFlow()

    private var persistJob: Job? = null

    // ---------- Traducción e imágenes ----------

    private val _modelPrompt = MutableStateFlow<ModelPrompt?>(null)
    val modelPrompt: StateFlow<ModelPrompt?> = _modelPrompt.asStateFlow()

    private var translationSupported = true

    private val renderedServer = RenderedImageServer(container.renderedImages)

    private val imageQueue = ImageTranslationQueue(
        scope = viewModelScope,
        fetcher = container.imageFetcher,
        translateImage = container.translateImage,
        targetLang = TARGET_LANG,
        mode = {
            if (settings.value.cloudImages && container.cloud.active() != null) EngineMode.CLOUD else EngineMode.LOCAL
        },
        onBusyChanged = { owner, busy -> tab(owner)?.mutableState?.update { it.copy(imagesBusy = busy) } },
    )

    /** Idiomas cuyo aviso de descarga el usuario rechazó en esta sesión. */
    private val declinedModels = HashSet<String>()

    // ---------- Bloqueo ----------

    private val adBlocker = container.adBlocker
    private val _adBlock = MutableStateFlow(AdBlockConfig())
    val adBlock: StateFlow<AdBlockConfig> = _adBlock.asStateFlow()
    private var lastNotice: Pair<String, Long>? = null

    init {
        viewModelScope.launch { container.modelManager.refresh() }
        viewModelScope.launch { adBlocker.load() }
        viewModelScope.launch {
            container.settings.settings.collect { s ->
                container.imageFetcher.interceptEnabled = s.translateImages
                _tabs.value.forEach { it.bridge.setDefaultImages(s.translateImages) }
                _adBlock.value = AdBlockConfig(s.adBlock, s.adBlockExempt)
            }
        }
        viewModelScope.launch { restoreTabs() }
    }

    private fun tab(id: Long): BrowserTab? = _tabs.value.firstOrNull { it.id == id }

    private val active: BrowserTab? get() = _activeTab.value

    private suspend fun restoreTabs() {
        val saved = container.tabStore.load()
        val restoredTabs = saved?.tabs?.map { t ->
            val hasPage = t.url.isNotBlank()
            createTab(BrowserUiState(showHome = !hasPage, hasPage = hasPage, url = t.url, title = t.title), opener = null, thumbnailKey = t.thumbnailKey)
        }.orEmpty()
        container.tabThumbnails.retain(restoredTabs.map { it.thumbnailKey }.toSet())
        if (restoredTabs.isEmpty()) {
            val first = createTab(BrowserUiState(), opener = null)
            _tabs.value = listOf(first)
            setActive(first)
        } else {
            saved!!
            _groups.value = saved.groups.mapIndexed { i, g -> TabGroup(g.id, g.name, g.color ?: GroupColors.forIndex(i)) }
            nextGroupId = (saved.groups.maxOfOrNull { it.id } ?: 0L) + 1
            val groupOf = buildMap {
                saved.tabs.forEachIndexed { i, t -> t.group?.let { put(restoredTabs[i].id, it) } }
            }
            commitTabs(restoredTabs, groupOf)
            setActive(restoredTabs[saved.activeIndex.coerceIn(0, restoredTabs.lastIndex)])
        }
        restored = true
        viewModelScope.launch {
            restoredTabs.filter { it.state.value.hasPage }.forEach { t ->
                // Si entretanto se capturó una nueva, vale la nueva.
                container.tabThumbnails.load(t.thumbnailKey)?.let { t.thumbnail.compareAndSet(null, it) }
                container.tabThumbnails.loadIcon(t.thumbnailKey)?.let { t.favicon.compareAndSet(null, it) }
            }
        }
        pendingExternal.forEach(::openExternal)
        pendingExternal.clear()
    }

    private fun createTab(initial: BrowserUiState, opener: Long?, thumbnailKey: String? = null): BrowserTab {
        val tab = BrowserTab(
            nextTabId++, initial.copy(translationSupported = translationSupported), opener,
            thumbnailKey ?: UUID.randomUUID().toString(),
        )
        tab.bridge = PageTranslationBridge(
            owner = tab.id,
            batchUseCase = container.translateBatch,
            translateText = container.translateText,
            detector = container.languageDetector,
            scope = viewModelScope,
            listener = TabListener(tab),
            imageQueue = imageQueue,
            renderedServer = renderedServer,
            targetLang = TARGET_LANG,
        )
        tab.bridge.setDefaultImages(settings.value.translateImages)
        return tab
    }

    private fun setActive(tab: BrowserTab) {
        val previous = active
        if (previous === tab) return
        if (previous != null) {
            if (previous.state.value.improveMode) cancelImprove()
            onBeforeTabSwitch?.invoke(previous)
        }
        _activeTab.value = tab
        imageQueue.setActive(tab.id)
        schedulePersist()
    }

    /**
     * Abre una pestaña. Sin [url] muestra la pantalla de inicio. En segundo plano no se crea
     * su WebView hasta que se elija. Entra en [group], que por defecto es el de la pestaña que la abrió.
     */
    fun newTab(
        url: String? = null,
        background: Boolean = false,
        opener: Long? = active?.id,
        group: Long? = opener?.let { _groupOf.value[it] },
    ): BrowserTab {
        val initial = if (url == null) BrowserUiState() else BrowserUiState(showHome = false, hasPage = true, url = url)
        val tab = createTab(initial, opener)
        val list = _tabs.value
        val openerOf = buildMap { list.forEach { t -> t.openerId?.let { put(t.id, it) } } }
        val insertAt = TabGroupRules.insertionIndex(list.map { it.id }, _groupOf.value, openerOf, opener, group)
        val groupOf = if (group != null && _groups.value.any { it.id == group }) _groupOf.value + (tab.id to group) else _groupOf.value
        commitTabs(list.toMutableList().apply { add(insertAt, tab) }, groupOf)
        if (url != null) noteUserNavigation()
        if (background) schedulePersist() else setActive(tab)
        return tab
    }

    fun selectTab(id: Long) {
        tab(id)?.let(::setActive)
    }

    /** Miniatura nueva de [tab] (null = está en el inicio): se muestra y se guarda en disco. */
    fun onThumbnail(tab: BrowserTab, bitmap: Bitmap?) {
        tab.thumbnail.value = bitmap
        if (bitmap != null) container.tabThumbnails.save(tab.thumbnailKey, bitmap)
        else container.tabThumbnails.delete(tab.thumbnailKey)
    }

    /** Cierra la pestaña; con [undoable] avisa por [tabClosed] para ofrecer «Deshacer». */
    fun closeTab(id: Long, undoable: Boolean = false) {
        val tab = tab(id) ?: return
        val list = _tabs.value
        val current = active ?: tab
        val groupId = _groupOf.value[id]
        val groupIndex = _groups.value.indexOfFirst { it.id == groupId }
        val group = _groups.value.getOrNull(groupIndex)
        if (undoable) onBeforeTabClose?.invoke(tab)
        val mates = if (groupId == null) emptySet() else _groupOf.value.filterValues { it == groupId }.keys
        val next = TabRules.nextActive(list.map { it.id }, id, current.id, tab.openerId, mates)
        tab.bridge.detach()
        imageQueue.removeOwner(id)
        container.tabThumbnails.delete(tab.thumbnailKey)
        container.tabThumbnails.deleteIcon(tab.thumbnailKey)
        commitTabs(list - tab, _groupOf.value - id)
        if (next == null) {
            val fresh = createTab(BrowserUiState(), opener = null)
            commitTabs(listOf(fresh), emptyMap())
            _activeTab.value = null // la cerrada no necesita miniatura
            setActive(fresh)
        } else if (next != current.id) {
            _activeTab.value = null
            tab(next)?.let(::setActive)
        } else {
            schedulePersist()
        }
        if (undoable) {
            _tabClosed.tryEmit(
                ClosedTab(
                    tab, list.indexOf(tab), group, groupIndex,
                    replacedBy = active?.id?.takeIf { current.id == id },
                    placeholderId = if (next == null) active?.id else null,
                ),
            )
        }
    }

    /** «Deshacer»: la pestaña vuelve a su sitio y a su grupo (que se recupera si desapareció con ella). */
    fun reopenTab(closed: ClosedTab) {
        val tab = closed.tab
        if (tab(tab.id) != null) return
        val group = closed.group
        if (group != null && _groups.value.none { it.id == group.id } &&
            TabGroupRules.validateName(group.name, _groups.value) == null
        ) {
            _groups.value = _groups.value.toMutableList().apply { add(closed.groupIndex.coerceIn(0, size), group) }
        }
        val list = _tabs.value.filterNot { it.id == closed.placeholderId && !it.state.value.hasPage }
        val result = TabGroupRules.reopen(
            list.map { it.id }, _groupOf.value, tab.id, closed.index,
            group?.id?.takeIf { id -> _groups.value.any { it.id == id } },
        )
        val byId = (list + tab).associateBy { it.id }
        commitTabs(result.order.map(byId::getValue), result.groupOf)
        tab.bridge.setDefaultImages(settings.value.translateImages)
        tab.thumbnail.value?.let { container.tabThumbnails.save(tab.thumbnailKey, it) }
        tab.favicon.value?.let { container.tabThumbnails.saveIcon(tab.thumbnailKey, compressIcon(it)) }
        // Vuelve a ser la activa solo si el usuario no eligió otra entretanto.
        if (closed.replacedBy != null && closed.replacedBy == active?.id) setActive(tab)
    }

    fun closeAllTabs() {
        _tabs.value.forEach {
            it.bridge.detach()
            imageQueue.removeOwner(it.id)
            container.tabThumbnails.delete(it.thumbnailKey)
            container.tabThumbnails.deleteIcon(it.thumbnailKey)
        }
        val fresh = createTab(BrowserUiState(), opener = null)
        commitTabs(listOf(fresh), emptyMap())
        _activeTab.value = null
        setActive(fresh)
    }

    // ---------- Grupos de pestañas ----------

    /**
     * Crea el grupo [name] con [tabIds] y devuelve su id; null si el nombre no vale o no hay
     * pestañas. El grupo aparece donde estaba [at] (si no se indica, la primera de ellas).
     */
    fun createGroup(name: String, color: Int, tabIds: Collection<Long>, at: Long? = null): Long? {
        if (tabIds.none { tab(it) != null } || TabGroupRules.validateName(name, _groups.value) != null) return null
        // Antes de crear el grupo: al publicar el orden se quitan los grupos vacíos, y aún lo está.
        if (at != null) reorderTabs(tabIds - at, listOf(at))
        val group = TabGroup(nextGroupId++, TabGroupRules.cleanName(name), color)
        _groups.value = _groups.value + group
        moveTabs(tabIds, group.id)
        return group.id
    }

    /** Cambia el nombre y el color del grupo. False si el nombre no es válido. */
    fun editGroup(id: Long, name: String, color: Int): Boolean {
        if (TabGroupRules.validateName(name, _groups.value, except = id) != null) return false
        _groups.value = _groups.value.map { if (it.id == id) it.copy(name = TabGroupRules.cleanName(name), color = color) else it }
        schedulePersist()
        return true
    }

    fun addToGroup(groupId: Long, tabIds: Collection<Long>) {
        val group = _groups.value.firstOrNull { it.id == groupId } ?: return
        val before = tabLayout()
        moveTabs(tabIds, groupId)
        val what = if (tabIds.size == 1) "Pestaña añadida" else "${tabIds.size} pestañas añadidas"
        offerUndo("$what a «${group.name}»", before)
    }

    /** Saca la pestaña de su grupo; si era la última, el grupo desaparece. */
    fun removeFromGroup(tabId: Long) {
        val group = _groups.value.firstOrNull { it.id == _groupOf.value[tabId] } ?: return
        val before = tabLayout()
        moveTabs(listOf(tabId), null)
        val gone = _groups.value.none { it.id == group.id }
        offerUndo(if (gone) "Se eliminó el grupo «${group.name}»" else "Pestaña fuera de «${group.name}»", before)
    }

    /** Las pestañas [moving] (una, o las de un grupo) ocupan el sitio de [target]. */
    fun reorderTabs(moving: Collection<Long>, target: Collection<Long>) {
        val byId = _tabs.value.associateBy { it.id }
        val order = TabDropRules.reorder(_tabs.value.map { it.id }, moving.toList(), target.toList())
        commitTabs(order.map(byId::getValue), _groupOf.value)
    }

    private fun tabLayout() = TabLayout(_tabs.value.map { it.id }, _groupOf.value, _groups.value)

    private fun offerUndo(text: String, before: TabLayout) {
        _tabsMoved.tryEmit(
            UiMessage(text, "Deshacer") {
                val result = TabDropRules.restore(before, tabLayout())
                val byId = _tabs.value.associateBy { it.id }
                _groups.value = result.groups
                commitTabs(result.order.map(byId::getValue), result.groupOf)
            },
        )
    }

    /** Elimina el grupo; sus pestañas siguen abiertas, sin grupo. */
    fun deleteGroup(id: Long) = moveTabs(_groupOf.value.filterValues { it == id }.keys, null)

    private fun moveTabs(tabIds: Collection<Long>, group: Long?) {
        val list = _tabs.value
        val result = TabGroupRules.assign(list.map { it.id }, _groupOf.value, tabIds, group)
        val byId = list.associateBy { it.id }
        commitTabs(result.order.mapNotNull(byId::get), result.groupOf)
    }

    /**
     * Publica la lista de pestañas y su pertenencia a grupos: junta las de cada grupo y quita los
     * grupos que se quedaron vacíos.
     */
    private fun commitTabs(list: List<BrowserTab>, groupOf: Map<Long, Long>) {
        val ids = list.map { it.id }.toSet()
        val known = _groups.value.map { it.id }.toSet()
        val clean = groupOf.filter { (tabId, group) -> tabId in ids && group in known }
        val byId = list.associateBy { it.id }
        _groupOf.value = clean
        _groups.value = TabGroupRules.pruneEmpty(_groups.value, clean)
        _tabs.value = TabGroupRules.arrange(list.map { it.id }, clean).map(byId::getValue)
        schedulePersist()
    }

    /**
     * Atrás sin historial: si la pestaña la abrió otra (enlace en pestaña nueva, «+»), se cierra y
     * se vuelve a esa. Devuelve false si no aplica.
     */
    fun closeIfOpened(): Boolean {
        val tab = active ?: return false
        val opener = tab.openerId?.let(::tab) ?: return false
        closeTab(tab.id)
        setActive(opener)
        return true
    }

    /** La UI destruyó la WebView de [tab] para ahorrar memoria (o al recrearse la Activity). */
    fun onTabHibernated(tab: BrowserTab, webState: Bundle?) {
        tab.savedWebState = webState
        tab.bridge.detach()
    }

    /** Conecta el puente de traducción a la WebView nueva de [tab]. */
    fun attach(tab: BrowserTab, webView: WebView) {
        if (!tab.bridge.attach(webView)) onTranslationUnsupported()
    }

    private fun schedulePersist() {
        if (!restored) return
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(PERSIST_DELAY_MS)
            val list = _tabs.value
            val saved = SavedTabs(
                tabs = list.map { t ->
                    val s = t.state.value
                    val group = _groupOf.value[t.id]
                    if (s.hasPage) SavedTab(s.url, s.title, group, t.thumbnailKey) else SavedTab("", "", group, t.thumbnailKey)
                },
                activeIndex = list.indexOf(active).coerceAtLeast(0),
                groups = _groups.value.map { SavedGroup(it.id, it.name, it.color) },
            )
            runCatching { container.tabStore.save(saved) }
        }
    }

    // ---------- Recursos ----------

    /** Hilo de la WebView: imágenes traducidas propias, bloqueo de anuncios o captura de bytes de imágenes. */
    fun interceptRequest(tabId: Long, request: WebResourceRequest): WebResourceResponse? {
        if (renderedServer.handles(request)) return renderedServer.serve(request)
        val site = tab(tabId)?.pageSite
        if (_adBlock.value.activeFor(site)) adBlocker.intercept(request, site)?.let { return it }
        return container.imageFetcher.intercept(request)
    }

    // ---------- Navegación ----------

    fun resolveInput(input: String): String = UrlResolver.resolve(input, settings.value.searchEngine)

    /** Abre lo escrito (dirección o búsqueda) en la pestaña activa. */
    fun openInActiveTab(input: String) {
        val url = resolveInput(input)
        val tab = active ?: return
        if (url.isBlank()) return
        load(tab, url)
    }

    private fun load(tab: BrowserTab, url: String) {
        noteUserNavigation()
        onPageStarted(tab.id, url)
        _loads.trySend(TabLoad(tab.id, url))
    }

    fun onPageStarted(tabId: Long, url: String) {
        val tab = tab(tabId) ?: return
        val site = Sites.siteOf(url)
        if (site != tab.pageSite) {
            // Otro sitio: su icono llegará con la página; el anterior ya no vale.
            tab.favicon.value = null
            container.tabThumbnails.deleteIcon(tab.thumbnailKey)
        }
        tab.pageSite = site
        val auto = settings.value.autoTranslate
        tab.bridge.setDefaultMode(auto)
        tab.mutableState.update {
            it.copy(
                showHome = false, hasPage = true, url = url, progress = 0,
                translateEnabled = auto, pageLang = null, translatedSegments = 0, translatedImages = 0,
                improveMode = false, improving = false, gone = false,
            )
        }
        schedulePersist()
    }

    fun onProgress(tabId: Long, progress: Int) = tab(tabId)?.mutableState?.update { it.copy(progress = progress) }

    fun onTitle(tabId: Long, title: String) {
        tab(tabId)?.mutableState?.update { it.copy(title = title) }
        schedulePersist()
    }

    fun onHistoryChanged(tabId: Long, url: String, canGoBack: Boolean, canGoForward: Boolean) {
        val tab = tab(tabId) ?: return
        tab.pageSite = Sites.siteOf(url)
        tab.mutableState.update { it.copy(url = url, canGoBack = canGoBack, canGoForward = canGoForward) }
        schedulePersist()
    }

    private val renderRecovery = RenderRecovery()

    /** El sistema cerró la página visible: se recarga sola, salvo que acabe de pasar. */
    fun onActivePageGone(tab: BrowserTab) {
        val reload = renderRecovery.shouldReload(tab.id, SystemClock.elapsedRealtime())
        tab.mutableState.update { it.copy(gone = it.hasPage && !reload, progress = 100, improveMode = false, improving = false) }
        if (reload && !tab.state.value.showHome) message("La página se quedó sin memoria y se recargó.")
    }

    /** «Recargar» en una página que se cerró. */
    fun reloadGonePage() {
        val tab = active ?: return
        load(tab, tab.state.value.url)
    }

    fun goHome() = active?.mutableState?.update { it.copy(showHome = true) }

    fun returnToPage() = active?.mutableState?.update { if (it.hasPage) it.copy(showHome = false) else it }

    fun onTranslationUnsupported() {
        if (!translationSupported) return
        translationSupported = false
        _tabs.value.forEach { t -> t.mutableState.update { it.copy(translationSupported = false) } }
        message("Tu versión de Android System WebView no permite traducir páginas. Actualízala desde la tienda.")
    }

    fun message(text: String) {
        _messages.trySend(UiMessage(text))
    }

    /** Como [message] con botón; no repite el mismo aviso seguido (las páginas insisten). */
    private fun notice(text: String, actionLabel: String, action: () -> Unit) {
        val now = System.currentTimeMillis()
        val last = lastNotice
        if (last != null && last.first == text && now - last.second < NOTICE_REPEAT_MS) return
        lastNotice = text to now
        _messages.trySend(UiMessage(text, actionLabel, action))
    }

    /** Aviso de bloqueo: además del mensaje, la mascota se sorprende. */
    private fun blockedNotice(text: String, actionLabel: String, action: () -> Unit) {
        _mascotBlocked.tryEmit(Unit)
        notice(text, actionLabel, action)
    }

    // ---------- Mascota ----------

    private val _mascotBlocked = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val mascotBlocked: SharedFlow<Unit> = _mascotBlocked.asSharedFlow()

    private val _mascotBookmarked = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Se guardó un favorito desde la barra (a veces la mascota le saca una foto). */
    val mascotBookmarked: SharedFlow<Unit> = _mascotBookmarked.asSharedFlow()

    fun setMascotLevel(level: MascotLevel) = viewModelScope.launch { container.settings.setMascotLevel(level) }

    fun saveMascotHome(fraction: Float) = viewModelScope.launch { container.settings.setMascotHome(fraction) }

    /** Desde el menú de la mascota, con «Deshacer» por si fue sin querer. */
    fun disableMascot() {
        val previous = settings.value.mascotLevel.takeIf { it != MascotLevel.OFF } ?: MascotLevel.PLAYFUL
        setMascotLevel(MascotLevel.OFF)
        _messages.trySend(UiMessage("Mascota desactivada. Puedes activarla en Ajustes", "Deshacer") { setMascotLevel(previous) })
    }

    // ---------- Bloqueo de anuncios y redirecciones ----------

    /** El usuario abre una dirección desde Reina (barra, favoritos, «Abrir» en un aviso). */
    fun noteUserNavigation() = adBlocker.guard.noteUserNavigation()

    /** Hilo principal (shouldOverrideUrlLoading). True = no cargar [url]. */
    fun shouldBlockNavigation(tabId: Long, url: String, hasGesture: Boolean, isRedirect: Boolean, tappedLink: Boolean): Boolean {
        val s = tab(tabId)?.state?.value ?: return false
        val current = s.url.takeIf { s.hasPage && it.isNotBlank() }
        if (!_adBlock.value.activeFor(current?.let(Sites::siteOf))) {
            adBlocker.guard.noteUserNavigation()
            return false
        }
        val host = UrlResolver.displayHost(url)
        return when (adBlocker.guard.decide(current, url, hasGesture, isRedirect, tappedLink)) {
            NavigationGuard.Verdict.ALLOW -> false
            NavigationGuard.Verdict.BLOCK_AD -> {
                blockedNotice("Anuncio bloqueado ($host)", "Abrir") { openAnyway(tabId, url) }
                true
            }
            NavigationGuard.Verdict.BLOCK_REDIRECT -> {
                blockedNotice("Redirección bloqueada a $host", "Abrir") { openAnyway(tabId, url) }
                true
            }
        }
    }

    /** La página pidió una ventana nueva (target=_blank, window.open) tras un toque. */
    fun onNewWindow(tabId: Long, url: String, tappedLink: Boolean) {
        val s = tab(tabId)?.state?.value ?: return
        val current = s.url.takeIf { s.hasPage && it.isNotBlank() }
        val verdict = if (_adBlock.value.activeFor(current?.let(Sites::siteOf))) {
            adBlocker.guard.decide(current, url, hasGesture = true, isRedirect = false, tappedLink = tappedLink)
        } else NavigationGuard.Verdict.ALLOW
        val host = UrlResolver.displayHost(url)
        when (verdict) {
            NavigationGuard.Verdict.ALLOW -> newTab(url, opener = tabId)
            NavigationGuard.Verdict.BLOCK_AD ->
                blockedNotice("Anuncio bloqueado ($host)", "Abrir") { newTab(url, opener = tabId) }
            NavigationGuard.Verdict.BLOCK_REDIRECT ->
                blockedNotice("Ventana emergente bloqueada ($host)", "Abrir") { newTab(url, opener = tabId) }
        }
    }

    fun onExternalRequest(label: String, launch: () -> Unit) =
        notice("Esta página quiere abrir $label", "Abrir", launch)

    private fun openAnyway(tabId: Long, url: String) {
        val tab = tab(tabId) ?: return
        load(tab, url)
    }

    /** Pulsación larga en un enlace › «Abrir en pestaña nueva»: se queda detrás, con aviso para ir. */
    fun openInBackground(url: String) {
        val tab = newTab(url, background = true)
        notice("Pestaña nueva abierta", "Ver") { selectTab(tab.id) }
    }

    /**
     * «Abrir en pestaña nueva en grupo»: entra en el grupo de la página actual; si no tiene, se crea
     * uno con las dos (nombre y color libres, que se cambian con «Editar grupo»).
     */
    fun openInGroup(url: String) {
        val current = active ?: return
        val group = _groupOf.value[current.id]
            ?: createGroup(TabGroupRules.autoName(_groups.value), GroupColors.firstFree(_groups.value.map { it.color }), listOf(current.id))
            ?: return
        val tab = newTab(url, background = true, opener = current.id, group = group)
        val name = _groups.value.firstOrNull { it.id == group }?.name.orEmpty()
        notice("Pestaña nueva en «$name»", "Ver") { selectTab(tab.id) }
    }

    // ---------- Archivos ----------

    /** Descargas, guardar y compartir imágenes. */
    val files = FileActions(
        viewModelScope, container.downloader, container.imageExporter, container.imageFetcher,
        container.renderedImages, container.contentResolver, show = { _messages.trySend(it) },
    )

    /** La pestaña recibió un archivo en vez de una página; [current] es la página que sigue mostrando. */
    fun onDownload(tabId: Long, current: String?, url: String, userAgent: String?, disposition: String?, mime: String?, size: Long) {
        val tab = tab(tabId) ?: return
        val opener = tab.openerId?.let(::tab)
        files.onDownload(url, userAgent, disposition, mime, size, referer = current ?: opener?.state?.value?.url?.takeIf { it.isNotBlank() })
        when {
            current != null -> tab.mutableState.update { it.copy(url = current, progress = 100) }
            // Pestaña que solo se abrió para el archivo: se quedaría en blanco.
            opener != null -> {
                val wasActive = active === tab
                closeTab(tabId)
                if (wasActive) setActive(opener)
            }
            else -> tab.mutableState.update { BrowserUiState(translationSupported = it.translationSupported) }
        }
    }

    fun toggleImage(id: Int) = active?.bridge?.toggleImage(id)

    /** ¿Se bloquea en la página actual? Null si no hay página o el bloqueo está apagado. */
    fun adBlockHere(config: AdBlockConfig, url: String): Boolean? {
        if (!config.enabled) return null
        val site = Sites.siteOf(url) ?: return null
        return site !in config.exempt
    }

    /** Alterna el bloqueo en el sitio actual. Devuelve la nueva configuración (para recargar ya). */
    fun toggleSiteAdBlock(): AdBlockConfig? {
        val site = Sites.siteOf(state.value.url) ?: return null
        val config = _adBlock.value
        val exempt = site !in config.exempt
        val updated = config.copy(exempt = if (exempt) config.exempt + site else config.exempt - site)
        _adBlock.value = updated
        viewModelScope.launch { container.settings.setAdBlockExempt(site, exempt) }
        message(if (exempt) "Anuncios permitidos en $site" else "Anuncios bloqueados en $site")
        return updated
    }

    // ---------- Traducción ----------

    fun toggleTranslate() {
        val tab = active ?: return
        val enabled = !tab.state.value.translateEnabled
        tab.bridge.setEnabled(enabled)
        tab.mutableState.update { it.copy(translateEnabled = enabled) }
    }

    // ---------- Mejorar traducción (nube) ----------

    val cloudProviderName: String get() = settings.value.cloudProvider.label

    fun startImprove() {
        val tab = active ?: return
        val s = tab.state.value
        when {
            container.cloud.active() == null ->
                message("Para mejorar traducciones activa la nube en Ajustes.")
            !s.translateEnabled -> message("Primero activa la traducción de la página.")
            else -> {
                tab.mutableState.update { it.copy(improveMode = true) }
                tab.bridge.setImproveMode(true)
            }
        }
    }

    fun cancelImprove() {
        val tab = active ?: return
        tab.mutableState.update { it.copy(improveMode = false) }
        tab.bridge.setImproveMode(false)
    }

    /** Eventos del puente de traducción de una pestaña. */
    private inner class TabListener(private val tab: BrowserTab) : PageTranslationBridge.Listener {
        override fun onImproveStarted() = tab.mutableState.update { it.copy(improveMode = false, improving = true) }

        override fun onImproveFinished(ok: Boolean, cloudError: CloudError?, nothing: Boolean) {
            tab.mutableState.update { it.copy(improveMode = false, improving = false) }
            when {
                nothing -> message("Ahí no hay texto para mejorar. Vuelve a intentarlo desde el menú.")
                cloudError != null -> message(cloudFallbackMessage(cloudError))
            }
        }

        override fun onImageMenu(image: PageImage, pageUrl: String?) {
            if (tab === active) files.onImageMenu(image, pageUrl)
        }

        override fun onPageLanguage(language: String?) = tab.mutableState.update { it.copy(pageLang = language) }

        override fun onSegmentsTranslated(count: Int) =
            tab.mutableState.update { it.copy(translatedSegments = it.translatedSegments + count) }

        override fun onImageTranslated() = tab.mutableState.update { it.copy(translatedImages = it.translatedImages + 1) }

        override fun onModelsRequired(languages: Set<String>) {
            val wanted = languages - declinedModels - container.modelManager.downloading.value
            if (wanted.isEmpty() || _modelPrompt.value != null) return
            requestModels(wanted)
        }
    }

    fun requestModels(languages: Set<String>) {
        _modelPrompt.value = ModelPrompt(languages, container.modelManager.isOnUnmeteredNetwork())
    }

    fun dismissModelPrompt() {
        _modelPrompt.value?.let { declinedModels += it.languages }
        _modelPrompt.value = null
    }

    fun confirmModelDownload() {
        val prompt = _modelPrompt.value ?: return
        _modelPrompt.value = null
        viewModelScope.launch {
            val names = prompt.languages.joinToString { ModelManager.displayName(it) }
            message("Descargando modelo: $names…")
            val failures = prompt.languages.filter { lang ->
                container.modelManager.download(lang, requireWifi = false).isFailure
            }
            if (failures.isEmpty()) {
                message("Modelo listo: $names")
                _tabs.value.forEach { it.bridge.retry() }
            } else {
                message("No se pudo descargar: ${failures.joinToString { ModelManager.displayName(it) }}. Revisa la conexión.")
            }
        }
    }

    // ---------- Entradas externas ----------

    /** Enlace recibido de otra app («Abrir con», compartir, navegador predeterminado): pestaña nueva. */
    fun openExternal(url: String) {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return
        if (!restored) {
            pendingExternal += url
            return
        }
        // Si la pestaña activa está vacía (inicio sin página), se reutiliza.
        val current = active
        if (current != null && !current.state.value.hasPage) load(current, url) else newTab(url, opener = null)
        _externalOpened.trySend(Unit)
    }

    // ---------- Favoritos ----------

    fun isBookmarked(url: String, list: List<Bookmark>) = list.any { it.url == url }

    fun toggleBookmark() {
        val tab = active ?: return
        val s = tab.state.value
        if (!s.hasPage || s.url.isBlank()) return
        viewModelScope.launch {
            if (isBookmarked(s.url, bookmarks.value)) {
                container.bookmarks.deleteByUrl(s.url)
                message("Quitado de favoritos")
            } else {
                val icon = tab.lastIcon?.takeIf { it.first == s.url }?.second
                container.bookmarks.add(s.title.ifBlank { UrlResolver.displayHost(s.url) }, s.url, icon)
                message("Añadido a favoritos")
                _mascotBookmarked.tryEmit(Unit)
            }
        }
    }

    fun addBookmark(title: String, rawUrl: String) {
        val url = normalizeBookmarkUrl(rawUrl) ?: return message("Dirección no válida")
        viewModelScope.launch {
            if (!container.bookmarks.add(title.trim().ifBlank { UrlResolver.displayHost(url) }, url)) {
                message("Ese sitio ya está en favoritos")
            }
        }
    }

    fun updateBookmark(id: Long, title: String, rawUrl: String) {
        val url = normalizeBookmarkUrl(rawUrl) ?: return message("Dirección no válida")
        viewModelScope.launch {
            runCatching { container.bookmarks.update(id, title.trim(), url) }
                .onFailure { message("Ese sitio ya está en favoritos") }
        }
    }

    fun deleteBookmark(id: Long) = viewModelScope.launch { container.bookmarks.delete(id) }

    fun moveBookmark(id: Long, delta: Int) = viewModelScope.launch { container.bookmarks.move(id, delta) }

    fun onIcon(tabId: Long, url: String, icon: Bitmap) {
        val tab = tab(tabId) ?: return
        tab.favicon.value = icon
        viewModelScope.launch {
            val png = withContext(Dispatchers.Default) { compressIcon(icon) }
            tab.lastIcon = url to png
            // Si entretanto se cerró la pestaña o cambió de sitio, no se guarda.
            if (tab.favicon.value === icon && tab(tabId) != null) container.tabThumbnails.saveIcon(tab.thumbnailKey, png)
            if (isBookmarked(url, bookmarks.value)) container.bookmarks.updateIcon(url, png)
        }
    }

    private fun normalizeBookmarkUrl(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val searchPrefix = SearchEngine.GOOGLE.queryTemplate.substringBefore("%s")
        val resolved = UrlResolver.resolve(text, SearchEngine.GOOGLE)
        // Un favorito debe ser una dirección, no una búsqueda.
        return if (resolved.startsWith(searchPrefix) && !text.startsWith(searchPrefix)) null else resolved
    }

    private fun compressIcon(icon: Bitmap): ByteArray {
        val size = ICON_SIZE
        val scaled = if (icon.width > size || icon.height > size) Bitmap.createScaledBitmap(icon, size, size, true) else icon
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    // ---------- Ajustes ----------

    fun setTheme(theme: ThemeId) = viewModelScope.launch { container.settings.setTheme(theme) }

    fun setAutoTranslate(enabled: Boolean) = viewModelScope.launch { container.settings.setAutoTranslate(enabled) }

    fun setTranslateImages(enabled: Boolean) {
        container.imageFetcher.interceptEnabled = enabled
        _tabs.value.forEach { it.bridge.setImagesEnabled(enabled) }
        viewModelScope.launch { container.settings.setTranslateImages(enabled) }
    }

    override fun onCleared() {
        _tabs.value.forEach { it.bridge.detach() }
    }

    companion object {
        const val TARGET_LANG = "es"
        /** Modelos relevantes para el uso real (el inglés viene integrado en ML Kit). */
        val FEATURED_MODELS = listOf("es", "ko")
        private const val ICON_SIZE = 64
        private const val NOTICE_REPEAT_MS = 4_000L
        private const val PERSIST_DELAY_MS = 500L
    }
}
