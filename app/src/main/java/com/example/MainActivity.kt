package com.example

import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.BrowserViewModel
import com.example.browser.WebAppShortcutHelper
import com.example.data.AppThemeMode
import com.example.data.readBootThemeMode
import com.example.ui.SakeAuraApp
import com.example.ui.theme.SakeAuraTheme

class MainActivity : ComponentActivity() {

    private val browserViewModel: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleViewIntent(intent)
        }
        setContent {
            val prefs by browserViewModel.preferences.collectAsStateWithLifecycle()
            val bootTheme = remember { readBootThemeMode(applicationContext) }
            val resolvedTheme = if (browserViewModel.hasLoadedPreferences) prefs.themeMode else bootTheme
            val useDarkTheme = when (resolvedTheme) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            SakeAuraTheme(darkTheme = useDarkTheme) {
                SakeAuraApp(viewModel = browserViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            browserViewModel.onMemoryPressure(severe = true)
        }
    }

    override fun onStop() {
        super.onStop()
        browserViewModel.persistOpenTabsNow()
        browserViewModel.lockIncognitoSession()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        browserViewModel.onMemoryPressure(severe = true)
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data
        val type = intent.type.orEmpty().lowercase()
        val isPdf = type == "application/pdf" ||
            data?.lastPathSegment?.endsWith(".pdf", ignoreCase = true) == true
        if (isPdf && data != null) {
            browserViewModel.openPdfUri(data, data.lastPathSegment ?: "Document.pdf")
            return
        }
        val isAppMode = intent.getBooleanExtra(WebAppShortcutHelper.EXTRA_APP_MODE, false)
        val targetUrl = intent.getStringExtra(WebAppShortcutHelper.EXTRA_TARGET_URL)
            ?: intent.dataString
        if (isAppMode && !targetUrl.isNullOrBlank()) {
            browserViewModel.openWebApp(targetUrl, fromHomeShortcut = true)
        } else {
            browserViewModel.handleIncomingViewIntent(targetUrl)
        }
    }
}
