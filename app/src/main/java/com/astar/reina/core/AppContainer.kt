package com.astar.reina.core

import android.content.Context
import com.astar.reina.data.adblock.AdBlocker
import com.astar.reina.data.image.AndroidImageRenderer
import com.astar.reina.data.download.Downloader
import com.astar.reina.data.image.AndroidSeamStitcher
import com.astar.reina.data.image.ImageExporter
import com.astar.reina.data.image.DiskRenderedImageStore
import com.astar.reina.data.image.ImageBytesCache
import com.astar.reina.data.image.ImageFetcher
import com.astar.reina.data.image.TabThumbnailStore
import com.astar.reina.data.langid.MlKitLanguageIdentifier
import com.astar.reina.data.local.AppDatabase
import com.astar.reina.data.local.BookmarkRepository
import com.astar.reina.data.local.HistoryRepository
import com.astar.reina.data.local.RoomQuotaStore
import com.astar.reina.data.provider.CloudHttp
import com.astar.reina.data.provider.CloudRegistry
import com.astar.reina.data.settings.SecretStore
import com.astar.reina.domain.QuotaGuard
import com.astar.reina.domain.SeamTranslator
import com.astar.reina.data.local.RoomTranslationCache
import com.astar.reina.data.provider.MlKitProvider
import com.astar.reina.data.provider.ModelManager
import com.astar.reina.data.ocr.MlKitOcrEngine
import com.astar.reina.data.ocr.RoomOcrCache
import com.astar.reina.data.settings.SettingsRepository
import com.astar.reina.data.settings.TabStore
import com.astar.reina.domain.TranslateBatchUseCase
import com.astar.reina.domain.TranslateImageUseCase
import com.astar.reina.domain.TranslateManualTextUseCase
import com.astar.reina.domain.TranslateTextUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** DI manual: una única instancia por proceso, creada en ReinaApp. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Compilación depurable: diagnóstico en el log (p. ej. por qué no se traduce una imagen). */
    val debuggable = (appContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    init {
        DebugLog.enabled = debuggable
    }

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database by lazy { AppDatabase.build(appContext) }
    val settings by lazy { SettingsRepository(appContext) }
    val tabStore by lazy { TabStore(appContext) }
    val bookmarks by lazy { BookmarkRepository(database.bookmarkDao()) }
    val history by lazy { HistoryRepository(database.historyDao()) }
    val translationCache by lazy { RoomTranslationCache(database.translationCacheDao()) }

    val languageDetector by lazy { MlKitLanguageIdentifier() }
    val modelManager by lazy { ModelManager(appContext) }
    val mlKitProvider by lazy { MlKitProvider(modelManager) }

    // Fase 4: nube bajo demanda
    val secrets by lazy { SecretStore(appContext) }
    val cloud by lazy { CloudRegistry(CloudHttp()) { secrets.get(it) } }
    val quotaStore by lazy { RoomQuotaStore(database.quotaUsageDao()) }
    val quotaGuard by lazy { QuotaGuard(quotaStore, { QuotaGuard.freeTierLimit(it, cloud.myMemoryHasEmail) }) }

    val translateText by lazy {
        TranslateTextUseCase(languageDetector, translationCache, mlKitProvider, { cloud.active() }, quotaGuard)
    }
    val translateBatch by lazy { TranslateBatchUseCase(translateText) }
    val translateManual by lazy { TranslateManualTextUseCase(languageDetector, translateText) }

    val adBlocker by lazy { AdBlocker(appContext) }

    // Fase 2: imágenes
    val imageBytesCache by lazy { ImageBytesCache() }
    val imageFetcher by lazy { ImageFetcher(appContext, imageBytesCache) }
    val homeBackgrounds by lazy { com.astar.reina.data.image.HomeBackgroundStore(appContext) }
    val tabThumbnails by lazy { TabThumbnailStore(appContext, appScope) }
    val ocrEngine by lazy { MlKitOcrEngine() }
    val ocrCache by lazy { RoomOcrCache(database.ocrCacheDao()) }
    val imageExporter by lazy { ImageExporter(appContext) }
    val downloader by lazy { Downloader(appContext) }
    val contentResolver get() = appContext.contentResolver
    val renderedImages by lazy { DiskRenderedImageStore(appContext) }
    val translateImage by lazy {
        val renderer = AndroidImageRenderer(appContext)
        TranslateImageUseCase(
            ocrEngine, ocrCache, translateText, renderer, renderedImages,
            SeamTranslator(AndroidSeamStitcher(), ocrEngine, ocrCache, translateText, renderer),
        )
    }
}
