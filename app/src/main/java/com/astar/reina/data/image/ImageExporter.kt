package com.astar.reina.data.image

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Imagen lista para salir de Reina. */
class ExportedImage(val bytes: ByteArray, val extension: String) {
    val mime: String get() = if (extension == "jpg") "image/jpeg" else "image/$extension"
}

/** Guarda imágenes en la galería o las prepara para compartir. */
class ImageExporter(context: Context) {
    private val appContext = context.applicationContext

    /** JPEG, PNG y GIF salen tal cual; el resto (WebP, AVIF) se convierte a un formato que abra cualquier app. */
    suspend fun prepare(bytes: ByteArray): ExportedImage? = withContext(Dispatchers.Default) {
        fun starts(vararg head: Int) = bytes.size > head.size && head.withIndex().all { (i, b) -> bytes[i] == b.toByte() }
        when {
            starts(0xFF, 0xD8, 0xFF) -> ExportedImage(bytes, "jpg")
            starts(0x89, 0x50, 0x4E, 0x47) -> ExportedImage(bytes, "png")
            starts(0x47, 0x49, 0x46, 0x38) -> ExportedImage(bytes, "gif")
            else -> convert(bytes)
        }
    }

    /** PNG si es pequeña; JPEG si es grande. */
    private fun convert(bytes: ByteArray): ExportedImage? {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val png = bitmap.width.toLong() * bitmap.height <= 4_000_000L
        val out = ByteArrayOutputStream()
        bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, out)
        bitmap.recycle()
        return ExportedImage(out.toByteArray(), if (png) "png" else "jpg")
    }

    fun fileName(image: ExportedImage) = "reina_${System.currentTimeMillis()}.${image.extension}"

    /** Guarda en Imágenes/Reina (Android 10+; no requiere permisos). */
    suspend fun saveToGallery(image: ExportedImage): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 29) return@withContext false
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName(image))
            put(MediaStore.Images.Media.MIME_TYPE, image.mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Reina")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
        runCatching {
            resolver.openOutputStream(uri)?.use { it.write(image.bytes) } ?: error("sin salida")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }.onFailure { resolver.delete(uri, null, null) }.isSuccess
    }

    /** Archivo temporal para compartir con otra app (FileProvider); sustituye al anterior. */
    suspend fun shareFile(image: ExportedImage): File = withContext(Dispatchers.IO) {
        val dir = File(appContext.cacheDir, SHARED_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        File(dir, "reina_imagen.${image.extension}").apply { writeBytes(image.bytes) }
    }

    private companion object {
        const val SHARED_DIR = "shared"
    }
}
