package com.astar.reina.data.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import com.astar.reina.domain.Seam
import com.astar.reina.domain.SeamRules
import com.astar.reina.domain.SeamStitcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Junta el final de una imagen con el principio de la siguiente, sin decodificarlas enteras. */
class AndroidSeamStitcher : SeamStitcher {

    override suspend fun stitch(upper: ByteArray, lower: ByteArray): Seam? = withContext(Dispatchers.Default) {
        val a = boundsOf(upper) ?: return@withContext null
        val b = boundsOf(lower) ?: return@withContext null
        if (a.width() != b.width()) return@withContext null
        val width = a.width()
        val upperBand = SeamRules.band(width, a.height())
        val lowerBand = SeamRules.band(width, b.height())
        if (upperBand <= 0 || lowerBand <= 0) return@withContext null

        val strip = Bitmap.createBitmap(width, upperBand + lowerBand, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(strip)
            draw(canvas, upper, Rect(0, a.height() - upperBand, width, a.height()), 0) || return@withContext null
            draw(canvas, lower, Rect(0, 0, width, lowerBand), upperBand) || return@withContext null
            if (!hasInkAcross(strip, upperBand)) return@withContext null
            val png = ByteArrayOutputStream().use { out ->
                strip.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
            Seam(png, upperBand, lowerBand)
        } finally {
            strip.recycle()
        }
    }

    /** Sin nada dibujado justo a uno de los lados (margen blanco) ningún globo cruza: no hace falta OCR. */
    private fun hasInkAcross(strip: Bitmap, seam: Int): Boolean {
        val reach = (strip.width * REACH_RATIO).toInt().coerceIn(1, minOf(seam, strip.height - seam))
        val pixels = IntArray(strip.width * reach * 2)
        strip.getPixels(pixels, 0, strip.width, 0, seam - reach, strip.width, reach * 2)
        val half = pixels.size / 2
        return PixelAnalysis.hasInk(pixels, 0, half) && PixelAnalysis.hasInk(pixels, half, pixels.size)
    }

    private fun boundsOf(bytes: ByteArray): Rect? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return if (o.outWidth > 0 && o.outHeight > 0) Rect(0, 0, o.outWidth, o.outHeight) else null
    }

    @Suppress("DEPRECATION")
    private fun draw(canvas: Canvas, bytes: ByteArray, area: Rect, top: Int): Boolean {
        val part = runCatching {
            val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
            else BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
            try { decoder?.decodeRegion(area, null) } finally { decoder?.recycle() }
        }.getOrNull() ?: return false
        canvas.drawBitmap(part, 0f, top.toFloat(), null)
        part.recycle()
        return true
    }

    private companion object {
        /** Distancia al corte (respecto al ancho) en la que se busca algo dibujado: ~2 líneas de texto. */
        const val REACH_RATIO = 0.06
    }
}
