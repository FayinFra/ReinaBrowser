package com.astar.reina

import android.app.Application
import com.astar.reina.core.AppContainer
import com.astar.reina.data.provider.CloudConfig
import com.astar.reina.ui.theme.applyNightMode
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class ReinaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Mantenimiento ligero al abrir: limpieza LRU de la caché y estado de modelos.
        // Ajustes + secretos guardados → proveedor de nube activo.
        container.appScope.launch {
            container.settings.settings.map { it.darkMode }.distinctUntilChanged().collect { applyNightMode(this@ReinaApp, it) }
        }
        container.appScope.launch {
            combine(container.settings.settings, container.secrets.present) { s, secrets ->
                CloudConfig(s.cloudEnabled, s.cloudProvider, s.azureRegion, secrets)
            }.collect { container.cloud.config = it }
        }
        container.appScope.launch {
            runCatching { container.quotaStore.trim() }
            runCatching { container.translationCache.trim() }
            runCatching { container.ocrCache.trim() }
            runCatching { container.renderedImages.trim() }
            container.modelManager.refresh()
        }
    }
}
