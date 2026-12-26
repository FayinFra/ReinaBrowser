package com.astar.reina.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/**
 * Miniaturas de las pestañas abiertas e iconos de sus sitios en la caché privada de la app (nunca en la galería ni en
 * copias de seguridad), para que el selector no salga vacío al reiniciar. Se borran al cerrar la
 * pestaña. Las operaciones van en fila, de modo que un borrado nunca adelanta a un guardado.
 */
class TabThumbnailStore(context: Context, private val scope: CoroutineScope) {
    private val dir = File(context.cacheDir, "tab_thumbnails")

    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)

    fun save(key: String, bitmap: Bitmap) = write(key, THUMBNAIL) { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }

    fun saveIcon(key: String, png: ByteArray) = write(key, ICON) { it.write(png) }

    private fun write(key: String, extension: String, block: (OutputStream) -> Unit) = enqueue {
        dir.mkdirs()
        val tmp = File(dir, "$key.tmp")
        tmp.outputStream().use(block)
        if (!tmp.renameTo(file(key, extension))) tmp.delete()
    }

    fun delete(key: String) = enqueue { file(key, THUMBNAIL).delete() }

    fun deleteIcon(key: String) = enqueue { file(key, ICON).delete() }

    /** Borra las que no son de ninguna pestaña guardada (p. ej. si la app se cerró a medias). */
    fun retain(keys: Set<String>) = enqueue {
        dir.listFiles()?.filter { it.extension !in setOf(THUMBNAIL, ICON) || it.nameWithoutExtension !in keys }?.forEach { it.delete() }
    }

    suspend fun load(key: String): Bitmap? = read(key, THUMBNAIL, Bitmap.Config.RGB_565)

    suspend fun loadIcon(key: String): Bitmap? = read(key, ICON, Bitmap.Config.ARGB_8888)

    private suspend fun read(key: String, extension: String, config: Bitmap.Config): Bitmap? = withContext(io) {
        val options = BitmapFactory.Options().apply { inPreferredConfig = config }
        runCatching { file(key, extension).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path, options) } }.getOrNull()
    }

    private fun enqueue(block: () -> Unit) {
        scope.launch(io) { runCatching(block) }
    }

    private fun file(key: String, extension: String) = File(dir, "$key.$extension")

    private companion object {
        const val THUMBNAIL = "jpg"
        const val ICON = "png"
        const val QUALITY = 80
    }
}
