package com.astar.reina.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.astar.reina.R
import com.astar.reina.domain.TranslatedImageRenderer
import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.ImagePatch
import com.astar.reina.domain.model.OcrResult
import com.astar.reina.domain.model.RegionKind
import com.astar.reina.domain.model.TranslatedRegion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Borra el texto original rellenando con el color de fondo muestreado y dibuja la traducción
 * con tamaño auto-ajustado y color de alto contraste.
 */
class AndroidImageRenderer(context: Context) : TranslatedImageRenderer {

    private val typeface: Typeface = run {
        val base = runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) }.getOrNull() ?: Typeface.SANS_SERIF
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(base, 650, false)
        else Typeface.create(base, Typeface.BOLD)
    }

    override suspend fun render(
        bytes: ByteArray,
        ocr: OcrResult,
        regions: List<TranslatedRegion>,
        patches: List<ImagePatch>,
        lossless: Boolean,
    ): ByteArray? =
        withContext(Dispatchers.Default) {
            var sample = 1
            while ((ocr.width.toLong() / sample) * (ocr.height.toLong() / sample) > MAX_PIXELS) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inMutable = true
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@withContext null
            try {
                val scale = bitmap.width.toFloat() / ocr.width
                val canvas = Canvas(bitmap)
                patches.forEach { drawPatch(canvas, it, scale) || return@withContext null }
                // Obstáculos para el crecimiento: TODO el texto detectado (también números que no se traducen).
                val allText = ocr.blocks.flatMap { b -> b.lines.map { it.box.scale(scale) } }
                regions.forEach { region ->
                    val box = region.region.box.scale(scale)
                    val obstacles = allText.filterNot { it.intersects(box) }
                    paintRegion(bitmap, canvas, region, box, obstacles, scale)
                }
                encode(bitmap, lossless)
            } finally {
                bitmap.recycle()
            }
        }

    private fun drawPatch(canvas: Canvas, patch: ImagePatch, scale: Float): Boolean {
        val strip = BitmapFactory.decodeByteArray(patch.strip, 0, patch.strip.size) ?: return false
        val source = Rect(0, patch.from, strip.width, patch.from + patch.height)
        val target = RectF(0f, patch.top * scale, strip.width * scale, (patch.top + patch.height) * scale)
        canvas.drawBitmap(strip, source, target, Paint(Paint.FILTER_BITMAP_FLAG))
        strip.recycle()
        return true
    }

    private fun paintRegion(
        bitmap: Bitmap,
        canvas: Canvas,
        region: TranslatedRegion,
        box: Box,
        obstacles: List<Box>,
        scale: Float,
    ) {
        val lineHeight = region.region.lineHeight * scale
        val pad = maxOf(2, (lineHeight * 0.15f).toInt())
        val padded = Box(box.left - pad, box.top - pad, box.right + pad, box.bottom + pad).clampTo(bitmap.width, bitmap.height)
        if (padded.isEmpty) return

        // Ventana de píxeles alrededor de la caja (lo que puede crecer + anillo de muestreo).
        val block = region.region.kind == RegionKind.BLOCK
        val maxCover = (lineHeight * 0.6f).toInt().coerceAtLeast(2)
        val growX = if (block) (padded.width * 0.6f).toInt() else (padded.width * 2f).toInt()
        val growY = if (block) (padded.height * 0.5f).toInt() else (padded.height * 0.25f).toInt()
        val margin = 4 + maxCover
        val window = Box(
            padded.left - growX - margin, padded.top - growY - margin,
            padded.right + growX + margin, padded.bottom + growY + margin,
        ).clampTo(bitmap.width, bitmap.height)
        val pixels = IntArray(window.width * window.height)
        bitmap.getPixels(pixels, 0, window.width, window.left, window.top, window.width, window.height)
        val area = PixelArea(pixels, window.width, window.height)
        val paddedLocal = padded.offset(-window.left, -window.top)

        val ring = PixelAnalysis.ring(area, paddedLocal)
        val background = PixelAnalysis.medianColor(ring)
        val flat = PixelAnalysis.spread(ring, background) <= FLAT_SPREAD
        val textColor = PixelAnalysis.readableTextColor(PixelAnalysis.textColor(area, paddedLocal, background), background)
        val localObstacles = obstacles.map { it.offset(-window.left, -window.top) }
        val lookahead = (lineHeight * 0.4f).toInt().coerceAtLeast(2)
        val local = if (flat) PixelAnalysis.cover(area, paddedLocal, background, maxCover, lookahead, localObstacles) else paddedLocal
        val textBox = local.offset(window.left, window.top)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background }
        val target: Box
        if (flat) {
            val grown = PixelAnalysis.grow(area, local, background, localObstacles, growX, growY).offset(window.left, window.top)
            // Líneas de lista/tabla: alineadas a la izquierda donde empezaba el texto, crecen solo hacia la derecha.
            target = if (block) grown else Box(textBox.left, grown.top, grown.right, grown.bottom)
            canvas.drawRect(textBox.toRectF(), fillPaint)
        } else {
            // Fondo complejo: placa redondeada casi opaca del color dominante.
            target = textBox
            fillPaint.alpha = 240
            val radius = textBox.height * 0.18f
            canvas.drawRoundRect(textBox.toRectF(), radius, radius, fillPaint)
        }
        drawText(canvas, region, target, textColor, scale, centered = block)
    }

    private fun drawText(canvas: Canvas, region: TranslatedRegion, box: Box, color: Int, scale: Float, centered: Boolean) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; typeface = this@AndroidImageRenderer.typeface }
        val hPad = if (centered) (box.width * 0.04f).toInt() else 0
        val width = (box.width - 2 * hPad).coerceAtLeast(1)
        // La caja del OCR mide ~la altura de las mayúsculas (≈0,7 em): tamaño original ≈ 1,3 × caja.
        val lineHeight = region.region.lineHeight * scale
        val maxSize = (lineHeight * MAX_SIZE_FACTOR).coerceAtLeast(MIN_TEXT_PX)
        val minSize = maxOf(MIN_TEXT_PX, lineHeight * 0.45f).coerceAtMost(maxSize)
        val alignment = if (centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL

        fun layout(size: Float): StaticLayout {
            paint.textSize = size
            return StaticLayout.Builder.obtain(region.translated, 0, region.translated.length, paint, width)
                .setAlignment(alignment)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.0f)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
                .build()
        }

        val size = FontFitter.fit(minSize, maxSize) { s ->
            val l = layout(s)
            l.height <= box.height && (0 until l.lineCount).all { l.getLineWidth(it) <= width + 0.5f }
        }
        val text = layout(size)
        canvas.save()
        canvas.clipRect(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat())
        val dy = box.top + ((box.height - text.height) / 2f).coerceAtLeast(0f)
        canvas.translate((box.left + hPad).toFloat(), dy)
        text.draw(canvas)
        canvas.restore()
    }

    /** WebP salvo en tiras más altas que su límite (16 383 px): entonces JPEG. */
    @Suppress("DEPRECATION")
    private fun encode(bitmap: Bitmap, lossless: Boolean): ByteArray? {
        val format = when {
            lossless -> Bitmap.CompressFormat.PNG
            bitmap.width > WEBP_MAX_DIMENSION || bitmap.height > WEBP_MAX_DIMENSION -> Bitmap.CompressFormat.JPEG
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Bitmap.CompressFormat.WEBP_LOSSY
            else -> Bitmap.CompressFormat.WEBP
        }
        return ByteArrayOutputStream().use { out ->
            val ok = bitmap.compress(format, QUALITY, out)
            out.toByteArray().takeIf { ok && it.isNotEmpty() }
        }
    }

    private fun Box.toRectF() = RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

    private companion object {
        const val MAX_PIXELS = 12_000_000L
        const val WEBP_MAX_DIMENSION = 16_383
        const val FLAT_SPREAD = 18f
        const val MIN_TEXT_PX = 9f
        const val MAX_SIZE_FACTOR = 1.25f
        const val QUALITY = 90
    }
}
