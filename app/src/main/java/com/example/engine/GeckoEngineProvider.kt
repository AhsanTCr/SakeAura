package com.example.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.example.data.SpeedProfile
import com.example.data.readBootSpeedProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.WebExtension
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class GuardExtensionEvent(
    val type: String,
    val url: String,
    val reason: String,
    val count: Int = 1
)

data class LiveDomCapture(
    val url: String,
    val title: String,
    val html: String
)

data class AuthedHtmlFetchResult(
    val ok: Boolean,
    val status: Int,
    val finalUrl: String,
    val html: String
)

data class AuthedBytesFetchResult(
    val ok: Boolean,
    val status: Int,
    val finalUrl: String,
    val contentType: String,
    val bytes: ByteArray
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

    @Volatile
    private var guardPort: WebExtension.Port? = null

    @Volatile
    private var pendingTrackerBlocking: Boolean = true

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingDomCaptures = ConcurrentHashMap<String, CompletableDeferred<LiveDomCapture?>>()
    private val pendingHtmlFetches = ConcurrentHashMap<String, CompletableDeferred<AuthedHtmlFetchResult?>>()
    private val pendingBytesFetches = ConcurrentHashMap<String, CompletableDeferred<AuthedBytesFetchResult?>>()

    fun setGuardEventListener(listener: ((GuardExtensionEvent) -> Unit)?) {
        guardListener = listener
    }

    @Volatile
    private var pendingDarkWebPages: Boolean = false

    @Volatile
    private var pendingSiteZooms: Map<String, Int> = emptyMap()

    @Volatile
    private var pendingCustomAllowlist: Set<String> = emptySet()

    @Volatile
    private var pendingCustomBlocklist: Set<String> = emptySet()

    fun updateTrackerBlocking(enabled: Boolean) {
        pendingTrackerBlocking = enabled
        pushPerfConfig()
    }

    fun updateDarkWebPages(enabled: Boolean) {
        pendingDarkWebPages = enabled
        pushPerfConfig()
    }

    fun updateSiteZooms(zooms: Map<String, Int>) {
        pendingSiteZooms = zooms.toMap()
        pushPerfConfig()
    }

    fun updateCustomDomainRules(allowlist: Set<String>, blocklist: Set<String>) {
        pendingCustomAllowlist = allowlist.toSet()
        pendingCustomBlocklist = blocklist.toSet()
        pushPerfConfig()
    }

    fun applyActivePageZoom(zoomPercent: Int) {
        val port = guardPort ?: return
        val clamped = zoomPercent.coerceIn(80, 150)
        mainHandler.post {
            runCatching {
                val payload = JSONObject().apply {
                    put("type", "APPLY_ACTIVE_ZOOM")
                    put("zoomPercent", clamped)
                }
                port.postMessage(payload)
            }
        }
    }

    private fun pushPerfConfig() {
        val port = guardPort ?: return
        val trackerVal = pendingTrackerBlocking
        val darkVal = pendingDarkWebPages
        val zoomsSnapshot = pendingSiteZooms
        val allowSnapshot = pendingCustomAllowlist
        val blockSnapshot = pendingCustomBlocklist
        mainHandler.post {
            runCatching {
                val zoomsJson = JSONObject()
                zoomsSnapshot.forEach { (host, pct) ->
                    zoomsJson.put(host, pct)
                }
                val payload = JSONObject().apply {
                    put("type", "PERF_CONFIG")
                    put("trackerBlocking", trackerVal)
                    put("darkWebPages", darkVal)
                    put("siteZooms", zoomsJson)
                    put("customAllowlist", JSONArray(allowSnapshot.toList()))
                    put("customBlocklist", JSONArray(blockSnapshot.toList()))
                }
                port.postMessage(payload)
            }
        }
    }

    suspend fun captureLivePageDom(targetUrl: String, timeoutMs: Long = 3500L): LiveDomCapture? {
        val port = guardPort ?: return null
        val reqId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<LiveDomCapture?>()
        pendingDomCaptures[reqId] = deferred
        mainHandler.post {
            runCatching {
                val payload = JSONObject().apply {
                    put("type", "CAPTURE_PAGE_DOM")
                    put("requestId", reqId)
                    put("url", targetUrl)
                }
                port.postMessage(payload)
            }.onFailure {
                deferred.complete(null)
            }
        }
        return try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            pendingDomCaptures.remove(reqId)
        }
    }

    suspend fun fetchSameOriginHtmlWithSession(url: String, timeoutMs: Long = 9000L): AuthedHtmlFetchResult? {
        val port = guardPort ?: return null
        val reqId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<AuthedHtmlFetchResult?>()
        pendingHtmlFetches[reqId] = deferred
        mainHandler.post {
            runCatching {
                val payload = JSONObject().apply {
                    put("type", "FETCH_SAME_ORIGIN_HTML")
                    put("requestId", reqId)
                    put("url", url)
                }
                port.postMessage(payload)
            }.onFailure {
                deferred.complete(null)
            }
        }
        return try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            pendingHtmlFetches.remove(reqId)
        }
    }

    suspend fun fetchSameOriginBytesWithSession(url: String, timeoutMs: Long = 15000L): AuthedBytesFetchResult? {
        val port = guardPort ?: return null
        val reqId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<AuthedBytesFetchResult?>()
        pendingBytesFetches[reqId] = deferred
        mainHandler.post {
            runCatching {
                val payload = JSONObject().apply {
                    put("type", "FETCH_SAME_ORIGIN_BYTES")
                    put("requestId", reqId)
                    put("url", url)
                }
                port.postMessage(payload)
            }.onFailure {
                deferred.complete(null)
            }
        }
        return try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            pendingBytesFetches.remove(reqId)
        }
    }

    fun getRuntime(context: Context): GeckoRuntime {
        return runtime ?: synchronized(this) {
            runtime ?: createRuntime(context.applicationContext).also { runtime = it }
        }
    }

    private fun createRuntime(appContext: Context): GeckoRuntime {
        val bootProfile = readBootSpeedProfile(appContext)
        pendingTrackerBlocking = bootProfile != SpeedProfile.FULL

        val settings = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(true)
            .webFontsEnabled(bootProfile != SpeedProfile.ULTRA_LITE)
            .remoteDebuggingEnabled(false)
            .consoleOutput(false)
            // Disable Gecko's built-in DoH so device VPN / Safe DNS controls DNS
            .trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_OFF)
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    .antiTracking(ContentBlocking.AntiTracking.STRICT)
                    .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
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
                    val type = json.optString("type", "PROXY_DETECTED")
                    when (type) {
                        "CAPTURE_DOM_RESULT" -> {
                            val reqId = json.optString("requestId", "")
                            val ok = json.optBoolean("ok", false)
                            val html = json.optString("html", "")
                            val result = if (ok && html.isNotBlank()) {
                                LiveDomCapture(
                                    url = json.optString("url", ""),
                                    title = json.optString("title", ""),
                                    html = html
                                )
                            } else null
                            pendingDomCaptures.remove(reqId)?.complete(result)
                        }
                        "FETCH_HTML_RESULT" -> {
                            val reqId = json.optString("requestId", "")
                            val result = AuthedHtmlFetchResult(
                                ok = json.optBoolean("ok", false),
                                status = json.optInt("status", 0),
                                finalUrl = json.optString("finalUrl", ""),
                                html = json.optString("html", "")
                            )
                            pendingHtmlFetches.remove(reqId)?.complete(result)
                        }
                        "FETCH_BYTES_RESULT" -> {
                            val reqId = json.optString("requestId", "")
                            val ok = json.optBoolean("ok", false)
                            val b64 = json.optString("base64", "")
                            val decoded = if (ok && b64.isNotBlank()) {
                                runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: ByteArray(0)
                            } else {
                                ByteArray(0)
                            }
                            val result = AuthedBytesFetchResult(
                                ok = ok && decoded.isNotEmpty(),
                                status = json.optInt("status", 0),
                                finalUrl = json.optString("finalUrl", ""),
                                contentType = json.optString("contentType", ""),
                                bytes = decoded
                            )
                            pendingBytesFetches.remove(reqId)?.complete(result)
                        }
                        else -> {
                            val event = GuardExtensionEvent(
                                type = type,
                                url = json.optString("url", ""),
                                reason = json.optString("reason", ""),
                                count = json.optInt("count", 1).coerceIn(1, 500)
                            )
                            mainHandler.post {
                                guardListener?.invoke(event)
                            }
                        }
                    }
                }
                return null
            }

            override fun onConnect(port: WebExtension.Port) {
                guardPort = port
                port.setDelegate(object : WebExtension.PortDelegate {
                    override fun onDisconnect(port: WebExtension.Port) {
                        if (guardPort === port) {
                            guardPort = null
                        }
                    }
                })
                pushPerfConfig()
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
