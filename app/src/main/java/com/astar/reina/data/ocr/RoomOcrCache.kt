package com.astar.reina.data.ocr

import com.astar.reina.data.local.OcrCacheDao
import com.astar.reina.data.local.OcrCacheEntity
import com.astar.reina.domain.OcrCache
import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.OcrBlock
import com.astar.reina.domain.model.OcrLine
import com.astar.reina.domain.model.OcrResult
import org.json.JSONArray
import org.json.JSONObject

class RoomOcrCache(
    private val dao: OcrCacheDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : OcrCache {

    override suspend fun get(key: String): OcrResult? {
        val row = dao.get(key) ?: return null
        dao.touch(key, clock())
        return runCatching { OcrResult(row.width, row.height, decode(row.blocksJson)) }.getOrNull()
    }

    override suspend fun put(key: String, result: OcrResult) {
        val now = clock()
        dao.upsert(OcrCacheEntity(key, result.width, result.height, encode(result.blocks), now, now))
    }

    suspend fun trim(maxRows: Int = 5_000) {
        val excess = dao.count() - maxRows
        if (excess > 0) dao.deleteLeastRecentlyUsed(excess + maxRows / 10)
    }

    private fun Box.toJson() = JSONArray().put(left).put(top).put(right).put(bottom)
    private fun JSONArray.toBox() = Box(getInt(0), getInt(1), getInt(2), getInt(3))

    private fun encode(blocks: List<OcrBlock>): String = JSONArray().apply {
        blocks.forEach { block ->
            put(
                JSONObject()
                    .put("t", block.text)
                    .put("b", block.box.toJson())
                    .put("l", JSONArray().apply {
                        block.lines.forEach { line ->
                            put(JSONObject().put("t", line.text).put("b", line.box.toJson()).put("a", line.angle.toDouble()))
                        }
                    })
            )
        }
    }.toString()

    private fun decode(json: String): List<OcrBlock> {
        val array = JSONArray(json)
        return List(array.length()) { i ->
            val b = array.getJSONObject(i)
            val lines = b.getJSONArray("l")
            OcrBlock(
                text = b.getString("t"),
                box = b.getJSONArray("b").toBox(),
                lines = List(lines.length()) { j ->
                    val l = lines.getJSONObject(j)
                    OcrLine(l.getString("t"), l.getJSONArray("b").toBox(), l.optDouble("a", 0.0).toFloat())
                },
            )
        }
    }
}
