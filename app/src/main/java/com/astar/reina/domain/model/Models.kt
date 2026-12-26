package com.astar.reina.domain.model

enum class ProviderId { MLKIT, AZURE, MYMEMORY, GOOGLE_V2 }

/** LOCAL = ML Kit en el dispositivo; CLOUD = proveedor en la nube (Fase 4). */
enum class EngineMode { LOCAL, CLOUD }

data class Translation(
    val sourceText: String,
    val translatedText: String,
    val sourceLang: String,
    val targetLang: String,
    val provider: ProviderId,
    val fromCache: Boolean,
    /** Se pidió la nube pero se usó ML Kit: por qué. */
    val cloudError: CloudError? = null,
)

/** Motivo por el que no se pudo usar el proveedor en la nube (se recurre a ML Kit). */
enum class CloudError { NOT_CONFIGURED, QUOTA, AUTH, NETWORK, UNSUPPORTED_LANGUAGE, OTHER }

class CloudException(val error: CloudError, message: String) : Exception(message)

sealed interface TranslationResult {
    data class Translated(val translation: Translation) : TranslationResult
    data class Skipped(val reason: SkipReason) : TranslationResult
    /** Falta descargar el modelo de ML Kit para estos idiomas. */
    data class ModelRequired(val languages: Set<String>) : TranslationResult
    data class Failed(val error: Throwable) : TranslationResult
}

enum class SkipReason { NOT_TRANSLATABLE, SAME_LANGUAGE, UNKNOWN_LANGUAGE, UNSUPPORTED_LANGUAGE }

class ModelNotDownloadedException(val languages: Set<String>) :
    Exception("Modelos de traducción no descargados: $languages")

class UnsupportedLanguageException(val language: String) :
    Exception("Idioma no soportado: $language")

/** Traducción guardada en caché. */
data class CachedTranslation(
    val key: String,
    val translatedText: String,
    val sourceLang: String,
    val targetLang: String,
    val provider: ProviderId,
)

data class Bookmark(
    val id: Long,
    val title: String,
    val url: String,
    val iconPng: ByteArray?,
    val position: Int,
) {
    override fun equals(other: Any?): Boolean =
        other is Bookmark && other.id == id && other.title == title && other.url == url &&
            other.position == position && other.iconPng.contentEquals(iconPng)

    override fun hashCode(): Int = id.hashCode() * 31 + url.hashCode()
}

enum class SearchEngine(val label: String, val queryTemplate: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
}

enum class ThemeId(val label: String) { CIELO("Cielo"), MENTA("Menta"), LAVANDA("Lavanda"), DURAZNO("Durazno") }

/** Tema claro u oscuro; [SYSTEM] sigue al del teléfono. */
enum class DarkMode(val label: String) { SYSTEM("Como el teléfono"), LIGHT("Claro"), DARK("Oscuro") }

/** Cuánto se mueve y hace travesuras la mascota; [OFF] la quita de la pantalla. */
enum class MascotLevel(val label: String, val description: String) {
    OFF("Desactivada", "No aparece."),
    CALM("Tranquila", "Solo reacciona: busca con la lupa al traducir, saluda y se duerme. No se mueve sola."),
    PLAYFUL("Juguetona", "De vez en cuando pasea, juega al escondite, come helado o lee contigo."),
    NAUGHTY("Traviesa", "Más travesuras y más seguidas: se enoja, vuelve a su rincón y protesta si hay muchas pestañas."),
}

/** Cada cuánto cambia el fondo de la pantalla de inicio; [OFF] la deja con el color del tema. */
enum class HomeBackgroundRotation(val label: String) {
    EACH_OPEN("Cada vez"),
    HOURLY("Cada hora"),
    DAILY("Cada día"),
    OFF("Sin fondo"),
}

data class AppSettings(
    val theme: ThemeId = ThemeId.CIELO,
    val darkMode: DarkMode = DarkMode.SYSTEM,
    /** Con el tema oscuro, oscurecer las páginas que no tienen modo oscuro propio. */
    val darkenPages: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val autoTranslate: Boolean = true,
    val translateImages: Boolean = true,
    /** La barra inferior se oculta al desplazar la página hacia abajo (como Chrome). */
    val autoHideToolbar: Boolean = true,
    /** Nube bajo demanda («Mejorar traducción», hoja rápida, imágenes si [cloudImages]). */
    val cloudEnabled: Boolean = false,
    val cloudProvider: ProviderId = ProviderId.MYMEMORY,
    val cloudImages: Boolean = false,
    /** Región del recurso de Azure Translator (p. ej. "eastus"); no es secreta. */
    val azureRegion: String = "",
    /** Bloqueo de anuncios y de redirecciones a otros sitios. */
    val adBlock: Boolean = true,
    /** Sitios donde el usuario desactivó el bloqueo. */
    val adBlockExempt: Set<String> = emptySet(),
    val mascotLevel: MascotLevel = MascotLevel.PLAYFUL,
    val homeBackground: HomeBackgroundRotation = HomeBackgroundRotation.DAILY,
    /** Rincón de la mascota, como fracción del ancho (0 = izquierda, 1 = derecha). */
    val mascotHome: Float = DEFAULT_MASCOT_HOME,
) {
    companion object {
        const val DEFAULT_MASCOT_HOME = 0.85f
    }
}

data class HistoryItem(
    val id: Long,
    val isImage: Boolean,
    val sourceText: String,
    val translatedText: String,
    val sourceLang: String?,
    val imageKey: String?,
    val thumbnail: ByteArray?,
    val createdAt: Long,
) {
    override fun equals(other: Any?): Boolean =
        other is HistoryItem && other.id == id && other.createdAt == createdAt && other.sourceText == sourceText

    override fun hashCode(): Int = id.hashCode() * 31 + createdAt.hashCode()
}
