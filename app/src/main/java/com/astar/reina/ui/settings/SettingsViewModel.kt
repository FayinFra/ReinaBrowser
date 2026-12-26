package com.astar.reina.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astar.reina.core.AppContainer
import com.astar.reina.data.adblock.BlocklistInfo
import com.astar.reina.data.local.BookmarkBackup
import com.astar.reina.data.settings.Secret
import com.astar.reina.domain.QuotaStatus
import com.astar.reina.domain.model.AppSettings
import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.CloudException
import com.astar.reina.domain.model.DarkMode
import com.astar.reina.domain.model.HomeBackgroundRotation
import com.astar.reina.domain.model.MascotLevel
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.SearchEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Estado de «Actualizar lista»: [ok] null mientras corre. */
data class BlocklistUpdate(val running: Boolean, val ok: Boolean? = null, val text: String = "")

data class TestState(val provider: ProviderId, val running: Boolean, val ok: Boolean = false, val text: String = "")

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<AppSettings?> = container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val secrets: StateFlow<Set<Secret>> = container.secrets.present.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _quota = MutableStateFlow<List<QuotaStatus>>(emptyList())
    val quota: StateFlow<List<QuotaStatus>> = _quota.asStateFlow()

    val blocklist: StateFlow<BlocklistInfo?> = container.adBlocker.info

    private val _blocklistUpdate = MutableStateFlow<BlocklistUpdate?>(null)
    val blocklistUpdate: StateFlow<BlocklistUpdate?> = _blocklistUpdate.asStateFlow()

    private val _test = MutableStateFlow<TestState?>(null)
    val test: StateFlow<TestState?> = _test.asStateFlow()

    init {
        refreshQuota()
        viewModelScope.launch { container.adBlocker.load() }
        // El límite de MyMemory cambia al guardar o borrar el correo.
        viewModelScope.launch { container.secrets.present.collect { refreshQuota() } }
    }

    fun refreshQuota() = viewModelScope.launch {
        _quota.value = CLOUD_PROVIDERS.mapNotNull { container.quotaGuard.status(it) }
    }

    fun isConfigured(provider: ProviderId, s: AppSettings, present: Set<Secret>): Boolean = when (provider) {
        ProviderId.MYMEMORY -> true
        ProviderId.AZURE -> Secret.AZURE_KEY in present && s.azureRegion.isNotBlank()
        ProviderId.GOOGLE_V2 -> Secret.GOOGLE_KEY in present
        ProviderId.MLKIT -> false
    }

    fun setDarkMode(v: DarkMode) = viewModelScope.launch { container.settings.setDarkMode(v) }
    fun setDarkenPages(v: Boolean) = viewModelScope.launch { container.settings.setDarkenPages(v) }
    fun setSearchEngine(e: SearchEngine) = viewModelScope.launch { container.settings.setSearchEngine(e) }
    fun setAutoTranslate(v: Boolean) = viewModelScope.launch { container.settings.setAutoTranslate(v) }
    fun setTranslateImages(v: Boolean) = viewModelScope.launch { container.settings.setTranslateImages(v) }
    fun setAutoHideToolbar(v: Boolean) = viewModelScope.launch { container.settings.setAutoHideToolbar(v) }
    fun setCloudEnabled(v: Boolean) = viewModelScope.launch { container.settings.setCloudEnabled(v) }
    fun setCloudImages(v: Boolean) = viewModelScope.launch { container.settings.setCloudImages(v) }
    fun setAzureRegion(v: String) = viewModelScope.launch { container.settings.setAzureRegion(v) }

    fun setAdBlock(v: Boolean) = viewModelScope.launch { container.settings.setAdBlock(v) }
    fun setMascotLevel(v: MascotLevel) = viewModelScope.launch { container.settings.setMascotLevel(v) }
    fun setHomeBackground(v: HomeBackgroundRotation) = viewModelScope.launch { container.settings.setHomeBackground(v) }
    fun removeExemptSite(site: String) = viewModelScope.launch { container.settings.setAdBlockExempt(site, false) }

    private val _backupResult = MutableStateFlow<String?>(null)
    /** Resultado de exportar o importar favoritos. */
    val backupResult: StateFlow<String?> = _backupResult.asStateFlow()

    fun exportBookmarks(target: Uri) = viewModelScope.launch {
        val count = withContext(Dispatchers.IO) {
            runCatching {
                val items = container.bookmarks.backup()
                val out = container.contentResolver.openOutputStream(target, "wt") ?: error("sin salida")
                out.use { it.write(BookmarkBackup.encode(items).toByteArray()) }
                items.size
            }.getOrNull()
        }
        _backupResult.value = if (count == null) "No se pudo guardar el respaldo." else "Respaldo guardado: ${if (count == 1) "1 favorito" else "$count favoritos"}."
    }

    fun importBookmarks(source: Uri) = viewModelScope.launch {
        _backupResult.value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = container.contentResolver.openInputStream(source)?.use { it.readAtMost(BookmarkBackup.MAX_BYTES) }
                val items = bytes?.let { BookmarkBackup.decode(String(it)) } ?: return@runCatching "Ese archivo no es un respaldo de favoritos de Reina."
                val added = container.bookmarks.restore(items)
                "Favoritos añadidos: $added. Ya estaban: ${items.size - added}."
            }.getOrDefault("No se pudo leer el archivo.")
        }
    }

    /** Null si pasa de [max] bytes. */
    private fun InputStream.readAtMost(max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > max) return null
        }
    }

    fun updateBlocklist() {
        if (_blocklistUpdate.value?.running == true) return
        _blocklistUpdate.value = BlocklistUpdate(running = true)
        viewModelScope.launch {
            _blocklistUpdate.value = container.adBlocker.update().fold(
                onSuccess = { BlocklistUpdate(false, true, "Lista actualizada.") },
                onFailure = { BlocklistUpdate(false, false, "No se pudo actualizar. Revisa la conexión.") },
            )
        }
    }

    fun setProvider(p: ProviderId) {
        _test.value = null
        viewModelScope.launch { container.settings.setCloudProvider(p) }
    }

    fun saveSecret(secret: Secret, value: String) = viewModelScope.launch {
        container.secrets.put(secret, value)
        _test.value = null
    }

    fun removeSecret(secret: Secret) = viewModelScope.launch {
        container.secrets.remove(secret)
        _test.value = null
    }

    /** Traduce una frase corta con el proveedor (cuenta en la cuota como cualquier petición). */
    fun test(provider: ProviderId) {
        val instance = container.cloud.providers[provider] ?: return
        _test.value = TestState(provider, running = true)
        viewModelScope.launch {
            val sample = "Wait! You can't leave me here alone!"
            val state = if (!container.quotaGuard.tryConsume(provider, sample.length)) {
                TestState(provider, false, false, "Se llegó al 90 % del límite gratuito de este periodo.")
            } else {
                val result = instance.translate(sample, "en", "es")
                result.fold(
                    onSuccess = { TestState(provider, false, true, "Funciona: «${it.translatedText}»") },
                    onFailure = { TestState(provider, false, false, errorText((it as? CloudException)?.error)) },
                )
            }
            _test.value = state
            refreshQuota()
        }
    }

    private fun errorText(error: CloudError?): String = when (error) {
        CloudError.AUTH -> "La clave (o la región) no es válida."
        CloudError.QUOTA -> "El proveedor dice que se agotó la cuota."
        CloudError.NETWORK -> "No hay conexión con el proveedor."
        CloudError.NOT_CONFIGURED -> "Falta la clave."
        CloudError.UNSUPPORTED_LANGUAGE -> "El proveedor no admite el idioma."
        CloudError.OTHER, null -> "El proveedor respondió con un error."
    }

    companion object {
        val CLOUD_PROVIDERS = listOf(ProviderId.MYMEMORY, ProviderId.AZURE, ProviderId.GOOGLE_V2)
    }
}
