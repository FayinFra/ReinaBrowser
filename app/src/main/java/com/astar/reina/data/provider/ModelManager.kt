package com.astar.reina.data.provider

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.Locale

/** Estado y descarga (solo con consentimiento del usuario) de los modelos de ML Kit Translate. */
class ModelManager(context: Context) {
    private val appContext = context.applicationContext
    private val remote = RemoteModelManager.getInstance()
    private val refreshMutex = Mutex()
    private var loaded = false

    private val _downloaded = MutableStateFlow<Set<String>>(emptySet())
    val downloaded: StateFlow<Set<String>> = _downloaded.asStateFlow()

    private val _downloading = MutableStateFlow<Set<String>>(emptySet())
    val downloading: StateFlow<Set<String>> = _downloading.asStateFlow()

    suspend fun refresh(): Set<String> = refreshMutex.withLock {
        val models = runCatching { remote.getDownloadedModels(TranslateRemoteModel::class.java).await() }
            .getOrDefault(emptySet())
        val set = models.map { it.language }.toSet()
        _downloaded.value = set
        loaded = true
        set
    }

    /** Idiomas de [languages] cuyo modelo falta. El inglés es el pivote integrado de ML Kit. */
    suspend fun missing(languages: Set<String>): Set<String> {
        if (!loaded) refresh()
        val have = _downloaded.value
        return languages.filterTo(HashSet()) { it != TranslateLanguage.ENGLISH && it !in have }
    }

    /** Descarga el modelo de [language]. Solo se llama tras confirmación explícita del usuario. */
    suspend fun download(language: String, requireWifi: Boolean): Result<Unit> {
        _downloading.update { it + language }
        return try {
            val conditions = DownloadConditions.Builder().apply { if (requireWifi) requireWifi() }.build()
            remote.download(TranslateRemoteModel.Builder(language).build(), conditions).await()
            refresh()
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _downloading.update { it - language }
        }
    }

    suspend fun delete(language: String): Result<Unit> = runCatching {
        remote.deleteDownloadedModel(TranslateRemoteModel.Builder(language).build()).await()
        refresh()
        Unit
    }

    fun isOnUnmeteredNetwork(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    companion object {
        /** Nombre en español: "ko" → "Coreano". */
        fun displayName(language: String): String =
            Locale.forLanguageTag(language).getDisplayLanguage(Locale.forLanguageTag("es"))
                .replaceFirstChar { it.titlecase(Locale.forLanguageTag("es")) }
                .ifBlank { language }
    }
}
