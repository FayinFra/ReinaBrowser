package com.astar.reina.data.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import com.astar.reina.domain.OcrEngine
import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.OcrBlock
import com.astar.reina.domain.model.OcrLine
import com.astar.reina.domain.model.OcrResult
import com.astar.reina.domain.model.OcrScript
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * ML Kit Text Recognition v2 (modelos incluidos en el APK).
 * Las tiras altas se procesan por franjas solapadas con BitmapRegionDecoder: nunca se decodifica
 * la tira completa ni se reduce su resolución (el texto pequeño de los globos seguiría legible).
 */
class MlKitOcrEngine : OcrEngine {
    private val latin: TextRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val korean: TextRecognizer by lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) }

    override suspend fun recognize(bytes: ByteArray, script: OcrScript): OcrResult? = withContext(Dispatchers.Default) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return@withContext null

        // Imágenes muy anchas se submuestrean (el OCR no gana precisión por encima de ~2000 px de ancho).
        var sample = 1
        while (width / sample > MAX_WIDTH) sample *= 2

        val recognizer = if (script == OcrScript.KOREAN) korean else latin
        val tiles = TilePlanner.tiles(height)
        val decoder = if (tiles.size > 1) newRegionDecoder(bytes) else null

        val blocksByTile = tiles.map { tile ->
            val bitmap = decodeTile(bytes, decoder, width, tile, sample, multiTile = tiles.size > 1)
                ?: return@withContext null
            try {
                val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
                text.textBlocks.map { it.toDomain(scale = sample, dy = tile.top) }
            } finally {
                bitmap.recycle()
            }
        }
        decoder?.recycle()
        OcrResult(width, height, TilePlanner.merge(blocksByTile))
    }

    private fun decodeTile(
        bytes: ByteArray,
        decoder: BitmapRegionDecoder?,
        width: Int,
        tile: TilePlanner.Tile,
        sample: Int,
        multiTile: Boolean,
    ): Bitmap? {
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        if (decoder != null) {
            runCatching { decoder.decodeRegion(Rect(0, tile.top, width, tile.bottom), options) }.getOrNull()?.let { return it }
        }
        if (multiTile) {
            // Sin decodificador por regiones: decodificar entera (con submuestreo extra si es enorme) y recortar.
            val full = decodeWhole(bytes, sample) ?: return null
            val factor = full.width.toFloat() / width
            val top = (tile.top * factor).toInt().coerceIn(0, full.height - 1)
            val bottom = (tile.bottom * factor).toInt().coerceIn(top + 1, full.height)
            return Bitmap.createBitmap(full, 0, top, full.width, bottom - top).also { if (it != full) full.recycle() }
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun decodeWhole(bytes: ByteArray, sample: Int): Bitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })

    @Suppress("DEPRECATION")
    private fun newRegionDecoder(bytes: ByteArray): BitmapRegionDecoder? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        else BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
    }.getOrNull()

    private fun Text.TextBlock.toDomain(scale: Int, dy: Int) = OcrBlock(
        text = text,
        box = boundingBox.toBox(scale, dy),
        lines = lines.map { OcrLine(it.text, it.boundingBox.toBox(scale, dy), it.angle) },
    )

    private fun Rect?.toBox(scale: Int, dy: Int): Box =
        if (this == null) Box(0, 0, 0, 0) else Box(left * scale, top * scale + dy, right * scale, bottom * scale + dy)

    fun close() {
        latin.close()
        korean.close()
    }

    private companion object {
        const val MAX_WIDTH = 2000
    }
}
