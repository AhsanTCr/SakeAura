package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.browser.BrowserViewModel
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
            SakeAuraTheme {
                SakeAuraApp(viewModel = browserViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data
        val type = intent.type.orEmpty().lowercase()
        val isPdf = type == "application/pdf" ||
            data?.lastPathSegment?.endsWith(".pdf", ignoreCase = true) == true
        if (isPdf && data != null) {
            browserViewModel.openPdfUri(data, data.lastPathSegment ?: "Document.pdf")
        } else {
            browserViewModel.handleIncomingViewIntent(intent.dataString)
        }
    }
}
