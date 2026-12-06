package com.astar.reina.data.ocr

import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.OcrBlock

/** Corte de tiras altas en franjas solapadas para el OCR, y unión de resultados. */
object TilePlanner {
    const val TILE_HEIGHT = 2048
    const val OVERLAP = 400

    data class Tile(val index: Int, val top: Int, val bottom: Int)

    fun tiles(height: Int, tileHeight: Int = TILE_HEIGHT, overlap: Int = OVERLAP): List<Tile> {
        if (height <= tileHeight) return listOf(Tile(0, 0, height))
        val step = tileHeight - overlap
        val result = mutableListOf<Tile>()
        var top = 0
        while (true) {
            val bottom = minOf(top + tileHeight, height)
            result += Tile(result.size, top, bottom)
            if (bottom >= height) break
            top += step
        }
        return result
    }

    /**
     * Une los bloques de todas las franjas (ya en coordenadas de la imagen completa).
     * Si dos bloques de franjas distintas se solapan, se queda el mayor: el otro suele estar cortado por el borde.
     */
    fun merge(blocksByTile: List<List<OcrBlock>>): List<OcrBlock> {
        val tagged = blocksByTile.flatMapIndexed { tile, blocks -> blocks.map { tile to it } }
        val dropped = BooleanArray(tagged.size)
        for (i in tagged.indices) {
            if (dropped[i]) continue
            for (j in i + 1 until tagged.size) {
                if (dropped[j] || tagged[i].first == tagged[j].first) continue
                val a = tagged[i].second.box
                val b = tagged[j].second.box
                val inter = a.intersect(b)
                if (inter.isEmpty) continue
                if (inter.area >= 0.3 * minOf(a.area, b.area)) {
                    if (a.area >= b.area) dropped[j] = true else { dropped[i] = true; break }
                }
            }
        }
        return tagged.filterIndexed { i, _ -> !dropped[i] }.map { it.second }.sortedWith(compareBy({ it.box.top }, { it.box.left }))
    }

    fun Box.inTile(tile: Tile): Box = offset(0, tile.top)
}
