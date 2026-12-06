package com.astar.reina.ui.quick

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astar.reina.core.AppContainer
import com.astar.reina.core.UrlResolver
import com.astar.reina.domain.TranslateManualTextUseCase.Result
import com.astar.reina.ui.browser.BrowserViewModel
import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.ui.components.cloudFallbackMessage
import com.astar.reina.ui.components.label
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface QuickState {
    data object Loading : QuickState
    data class Done(
        val translated: String,
        val sourceLang: String?,
        val provider: ProviderId = ProviderId.MLKIT,
        val improving: Boolean = false,
        /** Aviso cuando se pidió la nube y no se pudo usar. */
        val note: String? = null,
    ) : QuickState
    data class NeedsModel(val languages: Set<String>, val downloading: Boolean, val onWifi: Boolean) : QuickState
    data class Message(val text: String) : QuickState
}

class QuickTranslateViewModel(private val container: AppContainer, val original: String) : ViewModel() {

    private val _state = MutableStateFlow<QuickState>(QuickState.Loading)
    val state: StateFlow<QuickState> = _state.asStateFlow()

    val truncated: Boolean = original.length > com.astar.reina.domain.TranslateManualTextUseCase.MAX_CHARS

    /** Hay un proveedor en la nube activo y configurado. */
    val cloudAvailable: Boolean get() = container.cloud.active() != null
    val cloudName: String get() = container.cloud.active()?.id?.label.orEmpty()

    init { translate() }

    fun improve() {
        val done = _state.value as? QuickState.Done ?: return
        _state.value = done.copy(improving = true, note = null)
        viewModelScope.launch {
            val r = container.translateManual(original, BrowserViewModel.TARGET_LANG, EngineMode.CLOUD)
            _state.value = when {
                r is Result.Translated && r.provider != ProviderId.MLKIT -> {
                    runCatching { container.history.addText(original.take(MAX_STORED), r.text, r.sourceLang) }
                    QuickState.Done(r.text, r.sourceLang ?: done.sourceLang, r.provider)
                }
                r is Result.Translated -> done.copy(improving = false, note = cloudFallbackMessage(r.cloudError ?: CloudError.OTHER))
                else -> done.copy(improving = false, note = cloudFallbackMessage(CloudError.OTHER))
            }
        }
    }

    private fun translate() {
        _state.value = QuickState.Loading
        viewModelScope.launch {
            _state.value = when (val r = container.translateManual(original, BrowserViewModel.TARGET_LANG)) {
                is Result.Translated -> {
                    runCatching { container.history.addText(original.take(MAX_STORED), r.text, r.sourceLang) }
                    QuickState.Done(r.text, r.sourceLang, r.provider)
                }
                is Result.ModelRequired ->
                    QuickState.NeedsModel(r.languages, downloading = false, onWifi = container.modelManager.isOnUnmeteredNetwork())
                Result.SameLanguage -> QuickState.Message("El texto ya está en español.")
                Result.UnknownLanguage -> QuickState.Message("No se reconoció el idioma del texto.")
                Result.Failed -> QuickState.Message("No se pudo traducir. Inténtalo de nuevo.")
            }
        }
    }

    fun downloadModels() {
        val needs = _state.value as? QuickState.NeedsModel ?: return
        _state.value = needs.copy(downloading = true)
        viewModelScope.launch {
            val ok = needs.languages.all { container.modelManager.download(it, requireWifi = false).isSuccess }
            if (ok) translate()
            else _state.value = QuickState.Message("No se pudo descargar el modelo. Revisa la conexión.")
        }
    }

    /** Búsqueda del texto original en el navegador de Reina. */
    suspend fun searchUrl(): String =
        UrlResolver.resolve(original.take(MAX_QUERY), container.settings.settings.first().searchEngine)

    private companion object {
        const val MAX_STORED = 5_000
        const val MAX_QUERY = 300
    }
}
