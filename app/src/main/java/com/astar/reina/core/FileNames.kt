package com.astar.reina.core

import java.net.URLDecoder

/** Nombre seguro para un archivo descargado (lógica pura). */
object FileNames {
    private const val MAX_LENGTH = 120
    private const val DEFAULT = "descarga"
    private val EXTENDED = Regex("""filename\*\s*=\s*([\w-]+)'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
    private val QUOTED = Regex("""filename\s*=\s*"((?:\\.|[^"\\])*)"""", RegexOption.IGNORE_CASE)
    private val PLAIN = Regex("""filename\s*=\s*([^;"]+)""", RegexOption.IGNORE_CASE)
    private val EXTENSION = Regex("""\.[A-Za-z0-9]{1,8}$""")
    private val APP_EXTENSIONS = setOf("apk", "apks", "apkm", "xapk")
    private const val APK_MIME = "application/vnd.android.package-archive"

    /**
     * Nombre propuesto por el servidor ([disposition]) o el último tramo de [url]. Si no trae
     * extensión se añade la de [mime], que resuelve [extensionOf].
     */
    fun forDownload(url: String, disposition: String?, mime: String?, extensionOf: (String) -> String?): String {
        val name = clean(fromDisposition(disposition) ?: fromUrl(url))
        if (EXTENSION.containsMatchIn(name)) return name
        val ext = mime?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let(extensionOf)
        return if (ext == null) name else "$name.$ext"
    }

    /** ¿Instala una app? Se avisa antes de descargarla. */
    fun isApp(name: String, mime: String?): Boolean =
        name.substringAfterLast('.', "").lowercase() in APP_EXTENSIONS || mime?.startsWith(APK_MIME, true) == true

    private fun fromDisposition(disposition: String?): String? {
        if (disposition == null) return null
        EXTENDED.find(disposition)?.let { m ->
            val (charset, value) = m.destructured
            decode(value.trim().trim('"'), charset)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        val quoted = QUOTED.find(disposition)?.groupValues?.get(1)?.replace(Regex("""\\(.)"""), "$1")
        return (quoted ?: PLAIN.find(disposition)?.groupValues?.get(1)?.trim())?.takeIf { it.isNotBlank() }
    }

    private fun fromUrl(url: String): String {
        val path = url.substringBefore('#').substringBefore('?').substringAfter("://").substringAfter('/', "")
        val last = path.trimEnd('/').substringAfterLast('/')
        return decode(last, "UTF-8") ?: last
    }

    private fun decode(value: String, charset: String): String? =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), charset) }.getOrNull()

    /** Sin rutas, caracteres reservados, de control ni de cambio de sentido (disfrazan la extensión). */
    private fun clean(name: String): String {
        val safe = name.substringAfterLast('/').substringAfterLast('\\')
            .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
            .replace(Regex("""[:*?"<>|]"""), "_")
            .trim().trim('.').trim()
        if (safe.isEmpty()) return DEFAULT
        if (safe.length <= MAX_LENGTH) return safe
        val ext = EXTENSION.find(safe)?.value.orEmpty()
        return safe.removeSuffix(ext).take(MAX_LENGTH - ext.length).trimEnd() + ext
    }
}
