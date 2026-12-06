package com.astar.reina.data.provider

import com.astar.reina.core.TextChunker
import com.astar.reina.data.settings.Secret
import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.CloudException
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.Translation
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

private val JSON = "application/json; charset=utf-8".toMediaType()

/**
 * MyMemory: sin cuenta. ~5k caracteres/día anónimo, ~50k con `de=<correo>`.
 * El límite por petición es de 500 bytes UTF-8 en `q`.
 */
class MyMemoryProvider(
    private val http: CloudHttp,
    private val email: suspend () -> String?,
) : TranslationProvider {
    override val id = ProviderId.MYMEMORY
    override val maxCharsPerRequest = 480
    override fun requestSize(text: String) = TextChunker.utf8Size(text)

    override suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation> = runCloud {
        val source = sourceLang ?: throw CloudException(CloudError.UNSUPPORTED_LANGUAGE, "Idioma de origen desconocido")
        val url = "https://api.mymemory.translated.net/get".toHttpUrl().newBuilder()
            .addQueryParameter("q", text)
            .addQueryParameter("langpair", "$source|$targetLang")
            .apply { email()?.takeIf { it.isNotBlank() }?.let { addQueryParameter("de", it) } }
            .build()
        val reply = http.execute(Request.Builder().url(url).get().build())
        Translation(text, parse(reply.code, reply.body), source, targetLang, id, fromCache = false)
    }

    companion object {
        fun parse(httpCode: Int, body: String): String {
            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: throw CloudException(httpError(httpCode), "Respuesta no válida de MyMemory")
            val status = json.opt("responseStatus")?.toString()?.toIntOrNull() ?: httpCode
            val details = json.optString("responseDetails")
            if (json.optBoolean("quotaFinished") || status == 429 || details.contains("USED ALL AVAILABLE", true)) {
                throw CloudException(CloudError.QUOTA, "Cuota diaria de MyMemory agotada")
            }
            if (status == 403 && details.contains("LANGUAGE", true)) {
                throw CloudException(CloudError.UNSUPPORTED_LANGUAGE, "Par de idiomas no soportado")
            }
            if (status != 200) throw CloudException(httpError(status), "MyMemory respondió $status")
            val text = json.optJSONObject("responseData")?.optString("translatedText").orEmpty()
            if (text.isBlank()) throw CloudException(CloudError.OTHER, "Traducción vacía")
            return decodeEntities(text)
        }

        /** MyMemory a veces devuelve entidades HTML (&#39;, &quot;…). */
        fun decodeEntities(text: String): String = text
            .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    }
}

/** Azure Translator F0: 2M caracteres/mes, sin sobregiro. Requiere clave y región. */
class AzureProvider(
    private val http: CloudHttp,
    private val key: suspend () -> String?,
    private val region: () -> String,
) : TranslationProvider {
    override val id = ProviderId.AZURE
    override val maxCharsPerRequest = 10_000

    override suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation> = runCloud {
        val apiKey = key() ?: throw CloudException(CloudError.NOT_CONFIGURED, "Falta la clave de Azure")
        val url = "https://api.cognitive.microsofttranslator.com/translate".toHttpUrl().newBuilder()
            .addQueryParameter("api-version", "3.0")
            .apply { sourceLang?.let { addQueryParameter("from", it) } }
            .addQueryParameter("to", targetLang)
            .build()
        val body = JSONArray().put(JSONObject().put("Text", text)).toString().toRequestBody(JSON)
        val request = Request.Builder().url(url).post(body)
            .header("Ocp-Apim-Subscription-Key", apiKey)
            .apply { region().takeIf { it.isNotBlank() }?.let { header("Ocp-Apim-Subscription-Region", it) } }
            .build()
        val reply = http.execute(request)
        Translation(text, parse(reply.code, reply.body), sourceLang ?: "und", targetLang, id, fromCache = false)
    }

    companion object {
        fun parse(httpCode: Int, body: String): String {
            if (httpCode != 200) {
                val code = runCatching { JSONObject(body).getJSONObject("error").optInt("code") }.getOrDefault(0)
                throw CloudException(
                    when {
                        httpCode == 401 -> CloudError.AUTH
                        httpCode == 403 || httpCode == 429 || code in 403000..403999 -> CloudError.QUOTA
                        httpCode == 400 && code == 400036 -> CloudError.UNSUPPORTED_LANGUAGE
                        else -> httpError(httpCode)
                    },
                    "Azure respondió $httpCode",
                )
            }
            val text = runCatching {
                JSONArray(body).getJSONObject(0).getJSONArray("translations").getJSONObject(0).getString("text")
            }.getOrNull()
            if (text.isNullOrBlank()) throw CloudException(CloudError.OTHER, "Respuesta no válida de Azure")
            return text
        }
    }
}

/** Google Cloud Translation v2 (opcional): 500k caracteres/mes. Requiere clave de API. */
class GoogleV2Provider(
    private val http: CloudHttp,
    private val key: suspend () -> String?,
) : TranslationProvider {
    override val id = ProviderId.GOOGLE_V2
    override val maxCharsPerRequest = 5_000

    override suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation> = runCloud {
        val apiKey = key() ?: throw CloudException(CloudError.NOT_CONFIGURED, "Falta la clave de Google")
        val body = FormBody.Builder()
            .add("q", text)
            .add("target", targetLang)
            .add("format", "text")
            .apply { sourceLang?.let { add("source", it) } }
            .build()
        // La clave va en cabecera, no en la URL (no queda en registros de URL).
        val request = Request.Builder().url("https://translation.googleapis.com/language/translate/v2")
            .header("X-Goog-Api-Key", apiKey)
            .post(body)
            .build()
        val reply = http.execute(request)
        Translation(text, parse(reply.code, reply.body), sourceLang ?: "und", targetLang, id, fromCache = false)
    }

    companion object {
        fun parse(httpCode: Int, body: String): String {
            if (httpCode != 200) {
                val reason = runCatching {
                    JSONObject(body).getJSONObject("error").getJSONArray("errors").getJSONObject(0).optString("reason")
                }.getOrDefault("")
                throw CloudException(
                    when {
                        httpCode == 400 && reason.contains("key", true) -> CloudError.AUTH
                        httpCode == 401 -> CloudError.AUTH
                        reason.contains("Limit", true) || httpCode == 429 -> CloudError.QUOTA
                        httpCode == 403 -> CloudError.AUTH
                        else -> httpError(httpCode)
                    },
                    "Google respondió $httpCode",
                )
            }
            val text = runCatching {
                JSONObject(body).getJSONObject("data").getJSONArray("translations").getJSONObject(0).getString("translatedText")
            }.getOrNull()
            if (text.isNullOrBlank()) throw CloudException(CloudError.OTHER, "Respuesta no válida de Google")
            return text
        }
    }
}

private fun httpError(code: Int): CloudError = when (code) {
    401, 403 -> CloudError.AUTH
    429 -> CloudError.QUOTA
    else -> CloudError.OTHER
}

private suspend fun runCloud(block: suspend () -> Translation): Result<Translation> = try {
    Result.success(block())
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: CloudException) {
    Result.failure(e)
} catch (e: Exception) {
    Result.failure(CloudException(CloudError.OTHER, e.javaClass.simpleName))
}

/** Lo que [CloudRegistry] necesita saber para decidir si un proveedor está listo. */
data class CloudConfig(
    val enabled: Boolean,
    val provider: ProviderId,
    val azureRegion: String,
    val secrets: Set<Secret>,
)

/** Instancias de los proveedores y el activo según Ajustes. */
class CloudRegistry(http: CloudHttp, secret: suspend (Secret) -> String?) {
    @Volatile
    var config = CloudConfig(enabled = false, provider = ProviderId.MYMEMORY, azureRegion = "", secrets = emptySet())

    val providers: Map<ProviderId, TranslationProvider> = mapOf(
        ProviderId.MYMEMORY to MyMemoryProvider(http) { secret(Secret.MYMEMORY_EMAIL) },
        ProviderId.AZURE to AzureProvider(http, { secret(Secret.AZURE_KEY) }, { config.azureRegion }),
        ProviderId.GOOGLE_V2 to GoogleV2Provider(http) { secret(Secret.GOOGLE_KEY) },
    )

    fun isConfigured(provider: ProviderId, c: CloudConfig = config): Boolean = when (provider) {
        ProviderId.MYMEMORY -> true
        ProviderId.AZURE -> Secret.AZURE_KEY in c.secrets && c.azureRegion.isNotBlank()
        ProviderId.GOOGLE_V2 -> Secret.GOOGLE_KEY in c.secrets
        ProviderId.MLKIT -> false
    }

    /** Proveedor a usar en modo nube, o null si la nube está apagada o sin configurar. */
    fun active(): TranslationProvider? {
        val c = config
        return if (c.enabled && isConfigured(c.provider, c)) providers[c.provider] else null
    }

    val myMemoryHasEmail: Boolean get() = Secret.MYMEMORY_EMAIL in config.secrets
}
