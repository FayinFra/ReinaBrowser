package com.astar.reina

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.astar.reina.ui.browser.BrowserScreen
import com.astar.reina.ui.browser.BrowserViewModel
import com.astar.reina.ui.theme.ReinaTheme

class MainActivity : ComponentActivity() {
    private var vm: BrowserViewModel? = null
    /** Enlace recibido antes de que exista el ViewModel. */
    private var pendingIntent: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen() // logo de arranque (también en Android 8–11)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ReinaApp).container
        if (savedInstanceState == null) pendingIntent = intent
        setContent {
            val model: BrowserViewModel = viewModel(factory = viewModelFactory { initializer { BrowserViewModel(container) } })
            if (vm !== model) {
                vm = model
                pendingIntent?.let(::handleIntent)
                pendingIntent = null
            }
            val settings by model.settings.collectAsStateWithLifecycle()
            ReinaTheme(settings.theme, settings.darkMode) {
                BrowserScreen(model)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (vm == null) pendingIntent = intent else handleIntent(intent)
    }

    /** «Abrir con», navegador predeterminado y enlaces compartidos (vía QuickTranslateActivity). */
    private fun handleIntent(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val url = intent.dataString ?: return
        vm?.openExternal(url)
    }
}
