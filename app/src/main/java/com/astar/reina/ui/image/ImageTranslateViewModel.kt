package com.astar.reina.ui.image

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astar.reina.core.AppContainer
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ImageOutcome
import kotlinx.coroutines.flow.first
import com.astar.reina.domain.model.NoChangeReason
import com.astar.reina.domain.model.OcrScript
import com.astar.reina.ui.browser.BrowserViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

sealed interface ImageState {
    data object Loading : ImageState
    data class Ready(val translated: Bitmap, val original: Bitmap?) : ImageState
    data class NeedsModel(val languages: Set<String>, val downloading: Boolean, val onWifi: Boolean) : ImageState
    /** [original] se muestra debajo del mensaje cuando no hubo nada que traducir. */
    data class Message(val text: String, val original: Bitmap? = null) : ImageState
}

/**
 * Imagen compartida desde otra app (o abierta desde el historial):
 * misma pipeline que el navegador (OCR → traducir → dibujar).
 */
class ImageTranslateViewModel(
    private val container: AppContainer,
    private val appContext: Context,
    private val source: Uri?,
    private val renderedKey: String?,
) : ViewModel() {

    private val _state = MutableStateFlow<ImageState>(ImageState.Loading)
    val state: StateFlow<ImageState> = _state.asStateFlow()

    private var originalBytes: ByteArray? = null
    private var resultKey: String? = renderedKey

    init { load() }

    private fun load() {
        _state.value = ImageState.Loading
        viewModelScope.launch {
            _state.value = try {
                if (renderedKey != null) showStored(renderedKey) else translateShared()
            } catch (e: OutOfMemoryError) {
                ImageState.Message("La imagen es demasiado grande.")
            }
        }
    }

    private suspend fun showStored(key: String): ImageState {
        val file = container.renderedImages.open(key)
            ?: return ImageState.Message("Esta imagen ya no está guardada en el teléfono (se limpió la caché).")
        val bitmap = withContext(Dispatchers.IO) { decodeForDisplay(file.readBytes()) }
            ?: return ImageState.Message("No se pudo abrir la imagen.")
        return ImageState.Ready(bitmap, null)
    }

    private suspend fun translateShared(): ImageState {
        val bytes = originalBytes ?: withContext(Dispatchers.IO) { readSource() }?.also { originalBytes = it }
            ?: return ImageState.Message("No se pudo leer la imagen compartida.")
        val original = withContext(Dispatchers.Default) { decodeForDisplay(bytes) }
            ?: return ImageState.Message("Ese formato de imagen no es compatible.")

        // Idioma desconocido: el reconocedor coreano lee también el alfabeto latino.
        val settings = container.settings.settings.first()
        val mode = if (settings.cloudImages && container.cloud.active() != null) EngineMode.CLOUD else EngineMode.LOCAL
        return when (val outcome = container.translateImage(bytes, BrowserViewModel.TARGET_LANG, null, OcrScript.KOREAN, mode)) {
            is ImageOutcome.Rendered -> {
                resultKey = outcome.key
                val file = container.renderedImages.open(outcome.key)
                    ?: return ImageState.Message("No se pudo guardar la imagen traducida.", original)
                val translated = withContext(Dispatchers.IO) { decodeForDisplay(file.readBytes()) }
                    ?: return ImageState.Message("No se pudo abrir la imagen traducida.", original)
                saveToHistory(outcome.key, translated)
                ImageState.Ready(translated, original)
            }
            is ImageOutcome.NoChange -> ImageState.Message(
                when (outcome.reason) {
                    NoChangeReason.NO_TEXT -> "No se encontró texto en la imagen."
                    NoChangeReason.ALREADY_TARGET_LANGUAGE -> "El texto de la imagen ya está en español."
                    NoChangeReason.ANIMATED -> "Las imágenes animadas no se traducen."
                    NoChangeReason.UNDECODABLE -> "Ese formato de imagen no es compatible."
                },
                original,
            )
            is ImageOutcome.ModelRequired ->
                ImageState.NeedsModel(outcome.languages, downloading = false, onWifi = container.modelManager.isOnUnmeteredNetwork())
            is ImageOutcome.Failed -> ImageState.Message("No se pudo traducir la imagen.", original)
        }
    }

    fun downloadModels() {
        val needs = _state.value as? ImageState.NeedsModel ?: return
        _state.value = needs.copy(downloading = true)
        viewModelScope.launch {
            val ok = needs.languages.all { container.modelManager.download(it, requireWifi = false).isSuccess }
            if (ok) load() else _state.value = ImageState.Message("No se pudo descargar el modelo. Revisa la conexión.")
        }
    }

    /** Archivo listo para compartir con otras apps (PNG si es pequeña; JPEG si es grande). */
    suspend fun exportForSharing(): File? = withContext(Dispatchers.IO) {
        val bytes = resultBytes() ?: return@withContext null
        val dir = File(appContext.cacheDir, SHARED_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val (encoded, ext) = encodeForExport(bytes) ?: return@withContext null
        File(dir, "reina_traduccion.$ext").apply { writeBytes(encoded) }
    }

    /** Guarda en Imágenes/Reina (Android 10+; no requiere permisos). */
    suspend fun saveToGallery(): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 29) return@withContext false
        val bytes = resultBytes() ?: return@withContext false
        val (encoded, ext) = encodeForExport(bytes) ?: return@withContext false
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "reina_${System.currentTimeMillis()}.$ext")
            put(MediaStore.Images.Media.MIME_TYPE, if (ext == "png") "image/png" else "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Reina")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
        runCatching {
            resolver.openOutputStream(uri)?.use { it.write(encoded) } ?: error("sin salida")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }.onFailure { resolver.delete(uri, null, null) }.isSuccess
    }

    private fun resultBytes(): ByteArray? = resultKey?.let { container.renderedImages.open(it)?.readBytes() }

    private fun readSource(): ByteArray? {
        val uri = source ?: return null
        // Solo contenido compartido por otra app; nunca archivos locales (file://).
        if (uri.scheme != "content") return null
        // La app de origen puede no haber concedido permiso de lectura.
        return try {
            readLimited(uri)
        } catch (e: SecurityException) {
            null
        } catch (e: java.io.IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun readLimited(uri: Uri): ByteArray? =
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > MAX_INPUT_BYTES) return null
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }

    private suspend fun saveToHistory(key: String, translated: Bitmap) {
        val thumb = withContext(Dispatchers.Default) {
            val w = THUMB_WIDTH.coerceAtMost(translated.width)
            val scaledHeight = (translated.height * w.toFloat() / translated.width).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(translated, w, scaledHeight, true)
            // Tiras altas: la miniatura muestra solo la parte de arriba.
            val cropped = if (scaledHeight > THUMB_MAX_HEIGHT) Bitmap.createBitmap(scaled, 0, 0, w, THUMB_MAX_HEIGHT) else scaled
            ByteArrayOutputStream().use { out ->
                @Suppress("DEPRECATION")
                cropped.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, 80, out)
                out.toByteArray()
            }
        }
        runCatching { container.history.addImage(key, thumb) }
    }

    companion object {
        const val SHARED_DIR = "shared"
        private const val MAX_INPUT_BYTES = 40 * 1024 * 1024
        private const val MAX_DISPLAY_PIXELS = 8_000_000L
        private const val THUMB_WIDTH = 256
        private const val THUMB_MAX_HEIGHT = 384

        /** Decodifica reduciendo para pantalla (las tiras muy altas pesan mucho). */
        fun decodeForDisplay(bytes: ByteArray): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth.toLong() * bounds.outHeight / (sample.toLong() * sample) > MAX_DISPLAY_PIXELS) sample *= 2
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }

        private fun encodeForExport(bytes: ByteArray): Pair<ByteArray, String>? {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val png = bitmap.width.toLong() * bitmap.height <= 4_000_000L
            val out = ByteArrayOutputStream()
            bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, out)
            bitmap.recycle()
            return out.toByteArray() to (if (png) "png" else "jpg")
        }
    }
}
