package com.example.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.WebExtension

data class GuardExtensionEvent(
    val type: String,
    val url: String,
    val reason: String
)

object GeckoEngineProvider {
    private const val TAG = "GeckoEngineProvider"
    private const val EXTENSION_LOCATION = "resource://android/assets/extensions/sakeaura_guard/"
    private const val EXTENSION_ID = "sakeaura_guard@ahsantcr.com"
    private const val NATIVE_APP_ID = "sakeaura_guard"

    @Volatile
    private var runtime: GeckoRuntime? = null

    @Volatile
    private var guardListener: ((GuardExtensionEvent) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    fun setGuardEventListener(listener: ((GuardExtensionEvent) -> Unit)?) {
        guardListener = listener
    }

    fun getRuntime(context: Context): GeckoRuntime {
        return runtime ?: synchronized(this) {
            runtime ?: createRuntime(context.applicationContext).also { runtime = it }
        }
    }

    private fun createRuntime(appContext: Context): GeckoRuntime {
        val settings = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(true)
            .webFontsEnabled(true)
            .remoteDebuggingEnabled(false)
            .consoleOutput(false)
            // Disable Gecko's built-in DoH so device VPN / Safe DNS controls DNS
            .trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_OFF)
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    .antiTracking(ContentBlocking.AntiTracking.STRICT)
                    .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
                    .build()
            )
            .build()

        val rt = GeckoRuntime.create(appContext, settings)

        val messageDelegate = object : WebExtension.MessageDelegate {
            override fun onMessage(
                nativeApp: String,
                message: Any,
                sender: WebExtension.MessageSender
            ): GeckoResult<Any>? {
                val json = message as? JSONObject
                if (json != null) {
                    val event = GuardExtensionEvent(
                        type = json.optString("type", "PROXY_DETECTED"),
                        url = json.optString("url", ""),
                        reason = json.optString("reason", "")
                    )
                    mainHandler.post {
                        guardListener?.invoke(event)
                    }
                }
                return null
            }
        }

        runCatching {
            rt.webExtensionController
                .ensureBuiltIn(EXTENSION_LOCATION, EXTENSION_ID)
                .accept(
                    { extension ->
                        runCatching { extension?.setMessageDelegate(messageDelegate, NATIVE_APP_ID) }
                    },
                    { error ->
                        Log.w(TAG, "Failed to install built-in SakeAura Guard extension", error)
                    }
                )
        }.onFailure { err ->
            Log.w(TAG, "WebExtension init skipped on this runtime", err)
        }

        return rt
    }
}
