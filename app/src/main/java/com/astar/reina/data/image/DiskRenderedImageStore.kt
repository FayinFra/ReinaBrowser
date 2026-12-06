package com.astar.reina.data.image

import android.content.Context
import com.astar.reina.domain.RenderedImageStore
import java.io.File

/** Caché LRU en disco de imágenes ya traducidas (WebP, o JPEG en tiras muy altas). */
class DiskRenderedImageStore(context: Context, private val maxBytes: Long = 200L * 1024 * 1024) : RenderedImageStore {
    private val dir = File(context.cacheDir, "rendered").apply { mkdirs() }
    private val keyRegex = Regex("^[0-9a-f]{40}$")

    override fun contains(key: String): Boolean = file(key)?.exists() == true

    override fun put(key: String, bytes: ByteArray) {
        val target = file(key) ?: return
        val tmp = File(dir, "$key.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) tmp.delete()
    }

    /** Archivo listo para servir, o null. Actualiza la fecha de uso para la LRU. */
    fun open(key: String): File? = file(key)?.takeIf { it.exists() }?.also { it.setLastModified(System.currentTimeMillis()) }

    fun trim() {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes * 8 / 10) break
            total -= f.length()
            f.delete()
        }
    }

    private fun file(key: String): File? = if (keyRegex.matches(key)) File(dir, "$key.img") else null

    companion object {
        /** Tipo MIME según la cabecera del archivo. */
        fun mimeOf(file: File): String {
            val head = ByteArray(2)
            val n = file.inputStream().use { it.read(head) }
            return if (n == 2 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte()) "image/jpeg" else "image/webp"
        }
    }
}
