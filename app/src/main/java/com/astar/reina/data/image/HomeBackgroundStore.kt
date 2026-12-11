package com.astar.reina.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Fondos de la pantalla de inicio, en assets/home_backgrounds (personales si existen, si no los
 * genéricos; lo decide app/build.gradle.kts). Añadir o quitar un fondo es solo cambiar archivos.
 * Se decodifican al ancho de la pantalla y se guardan los dos últimos en memoria.
 */
class HomeBackgroundStore(context: Context) {
    private val assets = context.applicationContext.assets
    private val cache = LruCache<String, Bitmap>(2)

    /** Nombres de los fondos, en orden alfabético (el orden de rotación lo baraja el picker). */
    val names: List<String> by lazy {
        runCatching { assets.list(DIR).orEmpty() }.getOrDefault(emptyArray())
            .filter { name -> EXTENSIONS.any { name.endsWith(it, ignoreCase = true) } }
            .sorted()
    }

    /** Decodifica [name] con un ancho de al menos [targetWidth] px (o el original si es menor). */
    suspend fun load(name: String, targetWidth: Int): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(name)?.let { return@withContext it }
        val path = "$DIR/$name"
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) } }
        if (bounds.outWidth <= 0) return@withContext null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        runCatching { assets.open(path).use { BitmapFactory.decodeStream(it, null, options) } }
            .getOrNull()
            ?.also { cache.put(name, it) }
    }

    private companion object {
        const val DIR = "home_backgrounds"
        val EXTENSIONS = listOf(".webp", ".png", ".jpg", ".jpeg")
    }
}
