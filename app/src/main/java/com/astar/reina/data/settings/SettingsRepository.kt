package com.astar.reina.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.astar.reina.domain.model.AppSettings
import com.astar.reina.domain.model.DarkMode
import com.astar.reina.domain.model.HomeBackgroundRotation
import com.astar.reina.domain.model.MascotLevel
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.SearchEngine
import com.astar.reina.domain.model.ThemeId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    val settings: Flow<AppSettings> = store.data.map { prefs ->
        AppSettings(
            theme = prefs[THEME].toEnum(ThemeId.CIELO),
            darkMode = prefs[DARK_MODE].toEnum(DarkMode.SYSTEM),
            darkenPages = prefs[DARKEN_PAGES] ?: true,
            searchEngine = prefs[SEARCH_ENGINE].toEnum(SearchEngine.GOOGLE),
            autoTranslate = prefs[AUTO_TRANSLATE] ?: true,
            translateImages = prefs[TRANSLATE_IMAGES] ?: true,
            autoHideToolbar = prefs[AUTO_HIDE_TOOLBAR] ?: true,
            cloudEnabled = prefs[CLOUD_ENABLED] ?: false,
            cloudProvider = prefs[CLOUD_PROVIDER].toEnum(ProviderId.MYMEMORY)
                .takeIf { it != ProviderId.MLKIT } ?: ProviderId.MYMEMORY,
            cloudImages = prefs[CLOUD_IMAGES] ?: false,
            azureRegion = prefs[AZURE_REGION].orEmpty(),
            adBlock = prefs[AD_BLOCK] ?: true,
            adBlockExempt = prefs[AD_BLOCK_EXEMPT].orEmpty(),
            mascotLevel = prefs[MASCOT_LEVEL].toEnum(MascotLevel.PLAYFUL),
            homeBackground = prefs[HOME_BACKGROUND].toEnum(HomeBackgroundRotation.DAILY),
            mascotHome = (prefs[MASCOT_HOME] ?: AppSettings.DEFAULT_MASCOT_HOME).coerceIn(0f, 1f),
        )
    }

    suspend fun setTheme(theme: ThemeId) = set(THEME, theme.name)
    suspend fun setDarkMode(mode: DarkMode) = set(DARK_MODE, mode.name)
    suspend fun setDarkenPages(enabled: Boolean) = set(DARKEN_PAGES, enabled)
    suspend fun setSearchEngine(engine: SearchEngine) = set(SEARCH_ENGINE, engine.name)
    suspend fun setAutoTranslate(enabled: Boolean) = set(AUTO_TRANSLATE, enabled)
    suspend fun setTranslateImages(enabled: Boolean) = set(TRANSLATE_IMAGES, enabled)
    suspend fun setAutoHideToolbar(enabled: Boolean) = set(AUTO_HIDE_TOOLBAR, enabled)
    suspend fun setCloudEnabled(enabled: Boolean) = set(CLOUD_ENABLED, enabled)
    suspend fun setCloudProvider(provider: ProviderId) = set(CLOUD_PROVIDER, provider.name)
    suspend fun setCloudImages(enabled: Boolean) = set(CLOUD_IMAGES, enabled)
    suspend fun setAzureRegion(region: String) = set(AZURE_REGION, region.trim().lowercase())

    suspend fun setAdBlock(enabled: Boolean) = set(AD_BLOCK, enabled)
    suspend fun setMascotLevel(level: MascotLevel) = set(MASCOT_LEVEL, level.name)
    suspend fun setHomeBackground(rotation: HomeBackgroundRotation) = set(HOME_BACKGROUND, rotation.name)
    suspend fun setMascotHome(fraction: Float) = set(MASCOT_HOME, fraction.coerceIn(0f, 1f))

    /** Sitios (dominio registrable) donde no se bloquean anuncios ni redirecciones. */
    suspend fun setAdBlockExempt(site: String, exempt: Boolean) {
        store.edit { prefs ->
            val current = prefs[AD_BLOCK_EXEMPT].orEmpty()
            prefs[AD_BLOCK_EXEMPT] = if (exempt) current + site else current - site
        }
    }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        store.edit { it[key] = value }
    }

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val DARK_MODE = stringPreferencesKey("dark_mode")
        val DARKEN_PAGES = booleanPreferencesKey("darken_pages")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val AUTO_TRANSLATE = booleanPreferencesKey("auto_translate")
        val TRANSLATE_IMAGES = booleanPreferencesKey("translate_images")
        val AUTO_HIDE_TOOLBAR = booleanPreferencesKey("auto_hide_toolbar")
        val CLOUD_ENABLED = booleanPreferencesKey("cloud_enabled")
        val CLOUD_PROVIDER = stringPreferencesKey("cloud_provider")
        val CLOUD_IMAGES = booleanPreferencesKey("cloud_images")
        val AZURE_REGION = stringPreferencesKey("azure_region")
        val AD_BLOCK = booleanPreferencesKey("ad_block")
        val AD_BLOCK_EXEMPT = stringSetPreferencesKey("ad_block_exempt")
        val MASCOT_LEVEL = stringPreferencesKey("mascot_level")
        val HOME_BACKGROUND = stringPreferencesKey("home_background")
        val MASCOT_HOME = floatPreferencesKey("mascot_home")
    }
}
