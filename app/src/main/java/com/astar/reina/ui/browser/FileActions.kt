package com.astar.reina.ui.browser

import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import com.astar.reina.data.download.DownloadInfo
import com.astar.reina.data.download.Downloader
import com.astar.reina.data.image.DiskRenderedImageStore
import com.astar.reina.data.image.ExportedImage
import com.astar.reina.data.image.ImageExporter
import com.astar.reina.data.image.ImageFetcher
import com.astar.reina.data.webbridge.PageImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/** El usuario debe elegir dónde guardar [name] (Android 8 y 9, sin permiso de almacenamiento). */
class SaveAsRequest(val name: String, val mime: String, internal val write: suspend (OutputStream) -> Boolean)

/** Imagen pulsada en la página [referer]. */
data class ImageMenu(val image: PageImage, val referer: String?)

/** Descargas e imágenes que salen de la página: guardar y compartir. */
class FileActions(
    private val scope: CoroutineScope,
    private val downloader: Downloader,
    private val exporter: ImageExporter,
    private val fetcher: ImageFetcher,
    private val rendered: DiskRenderedImageStore,
    private val resolver: ContentResolver,
    private val show: (UiMessage) -> Unit,
) {
    private val _pending = MutableStateFlow<DownloadInfo?>(null)
    /** Descarga que espera confirmación. */
    val pending: StateFlow<DownloadInfo?> = _pending.asStateFlow()

    private val _imageMenu = MutableStateFlow<ImageMenu?>(null)
    val imageMenu: StateFlow<ImageMenu?> = _imageMenu.asStateFlow()

    private val _saveAs = Channel<SaveAsRequest>(Channel.BUFFERED)
    val saveAs = _saveAs.receiveAsFlow()

    private val _shares = Channel<File>(Channel.BUFFERED)
    /** Imagen lista para abrir el menú de compartir. */
    val shares = _shares.receiveAsFlow()

    // ---------- Descargas ----------

    fun onDownload(url: String, userAgent: String?, disposition: String?, mime: String?, size: Long, referer: String?) {
        if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) {
            message("Reina no puede descargar los archivos que la página crea al momento.")
            return
        }
        // Una página insistente no puede apilar preguntas.
        if (_pending.value == null) _pending.value = downloader.describe(url, userAgent, disposition, mime, size, referer)
    }

    fun dismissDownload() { _pending.value = null }

    fun confirmDownload() {
        val info = _pending.value ?: return
        _pending.value = null
        when {
            Build.VERSION.SDK_INT < 29 -> _saveAs.trySend(SaveAsRequest(info.name, info.mime) { downloader.copyTo(info, it) })
            downloader.enqueue(info) -> show(UiMessage("Descargando ${info.name}", "Ver", ::openDownloads))
            else -> message("No se pudo empezar la descarga.")
        }
    }

    fun openDownloads() {
        if (!downloader.openDownloads()) message("Este teléfono no tiene una app de descargas.")
    }

    /** [target]: archivo elegido, o null si se canceló. */
    fun onSaveAs(request: SaveAsRequest, target: Uri?) {
        if (target == null) return
        message("Guardando ${request.name}…")
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                attempt { resolver.openOutputStream(target)?.use { request.write(it) } == true } ?: false
            }
            // Sin un archivo a medias que parezca bueno.
            if (!ok) withContext(Dispatchers.IO) { attempt { DocumentsContract.deleteDocument(resolver, target) } }
            message(if (ok) "Guardado: ${request.name}" else "No se pudo guardar ${request.name}.")
        }
    }

    // ---------- Imágenes ----------

    /** Cuántos menús de imagen ha pedido la página (para saber si atendió una pulsación). */
    var imageMenuCount = 0
        private set

    fun onImageMenu(image: PageImage, referer: String?) {
        imageMenuCount++
        _imageMenu.value = ImageMenu(image, referer)
    }

    fun dismissImageMenu() { _imageMenu.value = null }

    fun saveImage(menu: ImageMenu) = withImage(menu) { image ->
        if (Build.VERSION.SDK_INT < 29) {
            _saveAs.trySend(SaveAsRequest(exporter.fileName(image), image.mime) { it.write(image.bytes); true })
        } else {
            message(if (exporter.saveToGallery(image)) "Guardada en Imágenes › Reina" else "No se pudo guardar la imagen.")
        }
    }

    fun shareImage(menu: ImageMenu) = withImage(menu) { _shares.trySend(exporter.shareFile(it)) }

    /** La imagen tal como se ve ahora: la traducida guardada o la original de la página. */
    private fun withImage(menu: ImageMenu, use: suspend (ExportedImage) -> Unit) {
        scope.launch {
            val image = attempt {
                val key = menu.image.renderedKey.takeIf { menu.image.translated }
                val bytes = if (key != null) withContext(Dispatchers.IO) { rendered.open(key)?.readBytes() }
                else fetcher.fetch(menu.image.src, menu.referer)
                bytes?.let { exporter.prepare(it) }
            }
            if (image == null) message("No se pudo obtener la imagen.")
            else attempt { use(image) } ?: message("No se pudo preparar la imagen.")
        }
    }

    private fun message(text: String) = show(UiMessage(text))

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
