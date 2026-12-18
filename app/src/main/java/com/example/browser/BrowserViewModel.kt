package com.example.browser

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.AccountAuthManager
import com.example.auth.AccountAuthUiState
import com.example.data.BookmarkEntity
import com.example.data.BrowserDownloader
import com.example.data.BrowserPreferences
import com.example.data.BrowserRepository
import com.example.data.CloudSyncRepository
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.data.OfflineSiteEntity
import com.example.data.OfflineSiteManager
import com.example.engine.GeckoEngineProvider
import com.example.shield.BlockCategory
import com.example.shield.ProxyAndSafetyDetector
import com.example.shield.SafeSearchEnforcer
import com.example.shield.SearchEngine
import com.example.shield.SheildlenzPolicyBridge
import com.example.ui.ActivePdfDocument
import com.example.updater.GitHubSelfUpdater
import com.example.updater.ReleaseMetadata
import com.example.updater.UpdateState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebResponse
import java.util.UUID

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Speed Dial",
    val url: String = "",
    val isSpeedDial: Boolean = true,
    val isIncognito: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isFastCacheActive: Boolean = false,
    val isSyncingOffline: Boolean = false,
    val lastSyncedAt: Long = 0L
)

data class PendingAndroidPermissionRequest(
    val permissions: Array<String>,
    val callback: GeckoSession.PermissionDelegate.Callback
)

data class PendingContentPermissionRequest(
    val host: String,
    val permissionTypeLabel: String,
    val result: GeckoResult<Int>
)

data class PendingContextElement(
    val linkUri: String?,
    val srcUri: String?,
    val title: String?,
    val altText: String?,
    val pageUrl: String?
)

data class BrowserUiState(
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String = "",
    val omniboxInput: String = "",
    val isOmniboxFocused: Boolean = false,
    val isFullScreen: Boolean = false,
    val isImmersiveMode: Boolean = false,
    val activePdf: ActivePdfDocument? = null,
    val findInPageQuery: String = "",
    val isFindBarVisible: Boolean = false,
    val contextElement: PendingContextElement? = null,
    val companionStatus: SheildlenzPolicyBridge.CompanionStatus =
        SheildlenzPolicyBridge.CompanionStatus(false, false, 0)
) {
    val activeTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
}

data class OfflineBundleProgress(
    val isRunning: Boolean = false,
    val stage: String = "",
    val percent: Int = 0,
    val targetLabel: String = "",
    val lastResultMessage: String? = null,
    val isError: Boolean = false
)

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = BrowserRepository(appContext)
    private val downloader = BrowserDownloader(appContext, repository, viewModelScope)
    private val offlineManager = OfflineSiteManager(appContext, repository)
    private val accountAuthManager = AccountAuthManager(appContext)
    private val cloudSyncRepository = CloudSyncRepository(appContext)

    private val runtime: GeckoRuntime by lazy { GeckoEngineProvider.getRuntime(appContext) }
    private val sessions = mutableMapOf<String, GeckoSession>()
    private var syncedCompanionDomains: Set<String> = emptySet()

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val _androidPermissionRequest = MutableStateFlow<PendingAndroidPermissionRequest?>(null)
    val androidPermissionRequest: StateFlow<PendingAndroidPermissionRequest?> =
        _androidPermissionRequest.asStateFlow()

    private val _contentPermissionRequest = MutableStateFlow<PendingContentPermissionRequest?>(null)
    val contentPermissionRequest: StateFlow<PendingContentPermissionRequest?> =
        _contentPermissionRequest.asStateFlow()

    val preferences: StateFlow<BrowserPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, BrowserPreferences())

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = repository.downloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val offlineSites: StateFlow<List<OfflineSiteEntity>> = repository.offlineSites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val updateState: StateFlow<UpdateState> = GitHubSelfUpdater.state

    val accountState: StateFlow<AccountAuthUiState> = accountAuthManager.state

    private val _offlineBundleProgress = MutableStateFlow(OfflineBundleProgress())
    val offlineBundleProgress: StateFlow<OfflineBundleProgress> = _offlineBundleProgress.asStateFlow()

    init {
        GeckoEngineProvider.setGuardEventListener { event ->
            val currentTab = _uiState.value.activeTab ?: return@setGuardEventListener
            when (event.type) {
                "PROXY_DOM_DETECTED", "PROXY_REQUEST_BLOCKED" ->
                    closeProxyTabSilently(currentTab.id, BlockCategory.HIDDEN_PROXY)
                "ADULT_DOM_DETECTED", "ADULT_REQUEST_BLOCKED" ->
                    closeProxyTabSilently(currentTab.id, BlockCategory.ADULT_CONTENT)
            }
        }

        viewModelScope.launch {
            repository.ensureDefaultSpeedDials()
            val (status, domains) = SheildlenzPolicyBridge.fetchSyncedDomainsIfTrusted(appContext)
            syncedCompanionDomains = domains
            _uiState.update { it.copy(companionStatus = status) }

            val prefs = repository.preferences.first()
            if (prefs.autoCheckUpdates) {
                GitHubSelfUpdater.checkForUpdate(silentIfUpToDate = true)
            }
        }

        createTab(isIncognito = false, initialUrl = null, select = true)
    }

    fun getSessionForTab(tabId: String): GeckoSession? = sessions[tabId]

    fun createTab(
        isIncognito: Boolean = false,
        initialUrl: String? = null,
        select: Boolean = true
    ): String {
        val desktopDefault = preferences.value.desktopModeByDefault
        val tab = BrowserTab(
            title = if (isIncognito) "Incognito Shield" else "Speed Dial",
            url = initialUrl.orEmpty(),
            isSpeedDial = initialUrl.isNullOrBlank(),
            isIncognito = isIncognito,
            isDesktopMode = desktopDefault
        )
        _uiState.update { state ->
            val updatedTabs = state.tabs + tab
            state.copy(
                tabs = updatedTabs,
                activeTabId = if (select) tab.id else state.activeTabId,
                omniboxInput = if (select) tab.url else state.omniboxInput
            )
        }
        if (!initialUrl.isNullOrBlank()) {
            loadUrlInTab(tab.id, initialUrl)
        }
        return tab.id
    }

    fun selectTab(tabId: String) {
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        _uiState.update {
            it.copy(
                activeTabId = tabId,
                omniboxInput = tab.url,
                isOmniboxFocused = false,
                isFindBarVisible = false,
                findInPageQuery = ""
            )
        }
    }

    fun closeTab(tabId: String) {
        sessions.remove(tabId)?.close()
        _uiState.update { state ->
            val remaining = state.tabs.filterNot { it.id == tabId }
            if (remaining.isEmpty()) {
                val fresh = BrowserTab()
                state.copy(
                    tabs = listOf(fresh),
                    activeTabId = fresh.id,
                    omniboxInput = "",
                    isOmniboxFocused = false
                )
            } else {
                val nextActive = if (state.activeTabId == tabId) {
                    remaining.last()
                } else {
                    remaining.firstOrNull { it.id == state.activeTabId } ?: remaining.last()
                }
                state.copy(
                    tabs = remaining,
                    activeTabId = nextActive.id,
                    omniboxInput = nextActive.url
                )
            }
        }
    }

    fun updateOmniboxInput(text: String) {
        _uiState.update { it.copy(omniboxInput = text) }
    }

    fun setOmniboxFocused(focused: Boolean) {
        _uiState.update { it.copy(isOmniboxFocused = focused) }
    }

    fun submitOmnibox(rawInput: String) {
        val active = _uiState.value.activeTab ?: return
        val destination = SafeSearchEnforcer.buildOmniboxDestination(
            rawInput = rawInput,
            engine = preferences.value.searchEngine
        )
        loadUrlInTab(active.id, destination)
    }

    fun preDownloadAndOpen(rawInput: String) {
        val active = _uiState.value.activeTab ?: return
        val destination = SafeSearchEnforcer.buildOmniboxDestination(
            rawInput = rawInput,
            engine = preferences.value.searchEngine
        )
        val check = ProxyAndSafetyDetector.evaluateUrl(destination, syncedCompanionDomains)
        if (check.isBlocked) {
            closeProxyTabSilently(active.id, check.category ?: BlockCategory.HIDDEN_PROXY)
            return
        }

        _uiState.update { it.copy(omniboxInput = destination, isOmniboxFocused = false) }
        updateTab(active.id) {
            it.copy(
                url = destination,
                isSpeedDial = false,
                isLoading = true,
                isSyncingOffline = true,
                progress = 20
            )
        }
        _toastEvents.tryEmit("Pre-downloading site for offline & fast open...")

        viewModelScope.launch {
            val res = offlineManager.downloadAndCacheSite(
                rawUrl = destination,
                titleHint = null,
                desktopMode = active.isDesktopMode,
                pinOffline = true,
                extraBlockedDomains = syncedCompanionDomains,
                includeFullAssets = preferences.value.offlineFullBundle
            )
            res.onSuccess { outcome ->
                val session = ensureSession(active)
                updateTab(active.id) {
                    it.copy(
                        title = outcome.entity.title,
                        url = outcome.entity.normalizedUrl,
                        isSpeedDial = false,
                        isLoading = false,
                        progress = 100,
                        isSecure = outcome.entity.normalizedUrl.startsWith("https://"),
                        isFastCacheActive = true,
                        isSyncingOffline = false,
                        lastSyncedAt = outcome.entity.lastSyncedAt
                    )
                }
                session.loadUri(outcome.localFileUri)
                _toastEvents.tryEmit("Saved offline & opened instantly: ${outcome.entity.title}")
            }.onFailure { err ->
                val msg = err.message.orEmpty()
                if (msg.startsWith("NON_HTML:")) {
                    updateTab(active.id) { it.copy(isLoading = false, isSyncingOffline = false) }
                    downloadDirectUrl(destination, msg.removePrefix("NON_HTML:"))
                } else {
                    updateTab(active.id) { it.copy(isSyncingOffline = false) }
                    val fallbackSession = ensureSession(active)
                    fallbackSession.loadUri(destination)
                    _toastEvents.tryEmit("Opening live (${msg.ifBlank { "network" }})")
                }
            }
        }
    }

    fun downloadOrSyncActiveSite() {
        val active = _uiState.value.activeTab ?: return
        if (active.isSpeedDial || active.url.isBlank()) {
            _toastEvents.tryEmit("Open or type a site URL first to download offline")
            return
        }
        val check = ProxyAndSafetyDetector.evaluateUrl(active.url, syncedCompanionDomains)
        if (check.isBlocked) {
            closeProxyTabSilently(active.id, check.category ?: BlockCategory.HIDDEN_PROXY)
            return
        }

        updateTab(active.id) { it.copy(isSyncingOffline = true) }
        viewModelScope.launch {
            val res = offlineManager.downloadAndCacheSite(
                rawUrl = active.url,
                titleHint = active.title,
                desktopMode = active.isDesktopMode,
                pinOffline = true,
                extraBlockedDomains = syncedCompanionDomains,
                includeFullAssets = preferences.value.offlineFullBundle
            )
            res.onSuccess { outcome ->
                updateTab(active.id) {
                    it.copy(
                        isFastCacheActive = true,
                        isSyncingOffline = false,
                        lastSyncedAt = outcome.entity.lastSyncedAt
                    )
                }
                _toastEvents.tryEmit("Saved & synced offline (${outcome.entity.sizeBytes / 1024} KB)")
            }.onFailure { err ->
                updateTab(active.id) { it.copy(isSyncingOffline = false) }
                if (err.message.orEmpty().startsWith("NON_HTML:")) {
                    downloadDirectUrl(active.url, err.message.orEmpty().removePrefix("NON_HTML:"))
                } else {
                    _toastEvents.tryEmit(err.message ?: "Unable to save site offline")
                }
            }
        }
    }

    fun openOfflineSite(site: OfflineSiteEntity) {
        val active = _uiState.value.activeTab ?: return
        val check = ProxyAndSafetyDetector.evaluateUrl(site.normalizedUrl, syncedCompanionDomains)
        if (check.isBlocked) {
            viewModelScope.launch { offlineManager.deleteOfflineSite(site) }
            _toastEvents.tryEmit("Restricted site removed")
            return
        }

        val session = ensureSession(active)
        val localFileUri = offlineManager.resolveLocalFileUri(site)
        _uiState.update { it.copy(omniboxInput = site.normalizedUrl, isOmniboxFocused = false) }

        if (localFileUri != null) {
            updateTab(active.id) {
                it.copy(
                    title = site.title,
                    url = site.normalizedUrl,
                    isSpeedDial = false,
                    isLoading = false,
                    progress = 100,
                    isSecure = site.normalizedUrl.startsWith("https://"),
                    isFastCacheActive = true,
                    isSyncingOffline = false,
                    lastSyncedAt = site.lastSyncedAt
                )
            }
            // Instant local app-like load from disk — zero network wait, zero Binder crash on Android 7!
            session.loadUri(localFileUri)
            viewModelScope.launch {
                repository.addHistory(site.title, site.normalizedUrl)
                offlineManager.recordVisitOnly(site.normalizedUrl, site.title)
            }
        } else {
            loadUrlInTab(active.id, site.normalizedUrl)
        }
    }

    fun syncAllOfflineSites() {
        if (_offlineBundleProgress.value.isRunning) return
        viewModelScope.launch {
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = true,
                stage = "Syncing saved offline bundles…",
                percent = 15,
                targetLabel = "Saved Sites"
            )
            _toastEvents.tryEmit("Syncing saved & frequently visited sites...")
            val count = offlineManager.syncAllSavedSites(
                extraBlockedDomains = syncedCompanionDomains,
                includeFullAssets = preferences.value.offlineFullBundle
            )
            val msg = if (count > 0) "Synced $count full offline bundle(s)" else "No sites synced (check network)"
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = false,
                stage = "",
                percent = if (count > 0) 100 else 0,
                lastResultMessage = msg,
                isError = count == 0
            )
            _toastEvents.tryEmit(msg)
        }
    }

    fun downloadFullPageFromSettings(rawInput: String) {
        if (rawInput.isBlank()) {
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = false,
                lastResultMessage = "Enter a valid website URL first.",
                isError = true
            )
            return
        }
        val destination = SafeSearchEnforcer.buildOmniboxDestination(
            rawInput = rawInput,
            engine = preferences.value.searchEngine
        )
        val check = ProxyAndSafetyDetector.evaluateUrl(destination, syncedCompanionDomains)
        if (check.isBlocked) {
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = false,
                lastResultMessage = "Restricted or unsafe URL cannot be downloaded.",
                isError = true
            )
            _toastEvents.tryEmit("Blocked unsafe site")
            return
        }

        val fullBundle = preferences.value.offlineFullBundle
        _offlineBundleProgress.value = OfflineBundleProgress(
            isRunning = true,
            stage = "Preparing full offline bundle…",
            percent = 5,
            targetLabel = destination
        )

        viewModelScope.launch {
            val res = offlineManager.downloadAndCacheSite(
                rawUrl = destination,
                titleHint = null,
                desktopMode = preferences.value.desktopModeByDefault,
                pinOffline = true,
                extraBlockedDomains = syncedCompanionDomains,
                includeFullAssets = fullBundle,
                onProgress = { stage, pct ->
                    _offlineBundleProgress.value = OfflineBundleProgress(
                        isRunning = true,
                        stage = stage,
                        percent = pct,
                        targetLabel = destination
                    )
                }
            )
            res.onSuccess { outcome ->
                val summary = if (outcome.bundledAssetCount > 0) {
                    "Ready offline: ${outcome.entity.title} (${outcome.bundledAssetCount} assets, ${outcome.entity.sizeBytes / 1024} KB)"
                } else {
                    "Ready offline: ${outcome.entity.title} (${outcome.entity.sizeBytes / 1024} KB)"
                }
                _offlineBundleProgress.value = OfflineBundleProgress(
                    isRunning = false,
                    percent = 100,
                    lastResultMessage = summary,
                    isError = false
                )
                _toastEvents.tryEmit(summary)
                if (accountState.value.user != null) {
                    syncCloudDataNow(silent = true)
                }
            }.onFailure { err ->
                val msg = "Download failed: ${err.message ?: "network error"}"
                _offlineBundleProgress.value = OfflineBundleProgress(
                    isRunning = false,
                    percent = 0,
                    lastResultMessage = msg,
                    isError = true
                )
                _toastEvents.tryEmit(msg)
            }
        }
    }

    fun downloadAllSpeedDialSites() {
        if (_offlineBundleProgress.value.isRunning) return
        val targets = bookmarks.value.take(12).map { it.url to it.title }
        if (targets.isEmpty()) {
            _toastEvents.tryEmit("No Speed Dial sites to download")
            return
        }
        viewModelScope.launch {
            val fullBundle = preferences.value.offlineFullBundle
            var successCount = 0
            targets.forEachIndexed { index, (url, title) ->
                val pct = ((index * 100) / targets.size).coerceIn(5, 95)
                _offlineBundleProgress.value = OfflineBundleProgress(
                    isRunning = true,
                    stage = "Bundling ${index + 1}/${targets.size}: $title",
                    percent = pct,
                    targetLabel = title
                )
                val res = offlineManager.downloadAndCacheSite(
                    rawUrl = url,
                    titleHint = title,
                    desktopMode = preferences.value.desktopModeByDefault,
                    pinOffline = true,
                    extraBlockedDomains = syncedCompanionDomains,
                    includeFullAssets = fullBundle
                )
                if (res.isSuccess) successCount++
            }
            val msg = "Pre-downloaded $successCount/${targets.size} Speed Dial site(s) for instant loading"
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = false,
                percent = 100,
                lastResultMessage = msg,
                isError = successCount == 0
            )
            _toastEvents.tryEmit(msg)
        }
    }

    fun clearAllOfflineCache() {
        viewModelScope.launch {
            val freed = offlineManager.clearAllOfflineSites()
            val kb = freed / 1024L
            val msg = "Cleared offline cache (${kb} KB freed)"
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = false,
                lastResultMessage = msg,
                isError = false
            )
            _toastEvents.tryEmit(msg)
        }
    }

    fun deleteOfflineSite(site: OfflineSiteEntity) {
        viewModelScope.launch {
            offlineManager.deleteOfflineSite(site)
            if (accountState.value.user != null) {
                cloudSyncRepository.deleteSyncedOfflineSite(site.normalizedUrl)
            }
        }
    }

    fun attemptSilentSignIn(hostContext: Context) {
        accountAuthManager.attemptSilentSignIn(hostContext, viewModelScope) {
            syncCloudDataNow(silent = true)
        }
    }

    fun signInWithGoogle(hostContext: Context) {
        accountAuthManager.signInWithGoogle(
            hostContext = hostContext,
            scope = viewModelScope,
            onSuccess = { user ->
                _toastEvents.tryEmit("Signed in as ${user.email}")
                syncCloudDataNow(silent = false)
            },
            onError = { msg ->
                _toastEvents.tryEmit(msg)
            }
        )
    }

    fun signOutAccount() {
        accountAuthManager.signOut(
            scope = viewModelScope,
            onComplete = {
                _toastEvents.tryEmit("Signed out. Local data remains on this device.")
            }
        )
    }

    fun syncCloudDataNow(silent: Boolean = false) {
        if (accountState.value.user == null) {
            if (!silent) _toastEvents.tryEmit("Sign in with Google first to sync")
            return
        }
        viewModelScope.launch {
            accountAuthManager.updateSyncStatus(isSyncing = true, message = "Syncing with Google account…")
            val localBookmarks = repository.bookmarks.first()
            val localOffline = repository.offlineSites.first()
            val localPrefs = repository.preferences.first()

            val result = cloudSyncRepository.syncAll(localBookmarks, localOffline, localPrefs)
            result.onSuccess { summary ->
                summary.pulledBookmarks.forEach { cb ->
                    if (cb.url.isNotBlank() && !ProxyAndSafetyDetector.evaluateUrl(cb.url, syncedCompanionDomains).isBlocked) {
                        repository.insertBookmarkIfMissing(cb.title, cb.url, cb.speedDial)
                    }
                }
                summary.pulledOfflineSites.forEach { cs ->
                    if (cs.normalizedUrl.isNotBlank() &&
                        !ProxyAndSafetyDetector.evaluateUrl(cs.normalizedUrl, syncedCompanionDomains).isBlocked
                    ) {
                        val existing = repository.getOfflineSite(cs.normalizedUrl)
                        if (existing == null) {
                            repository.upsertOfflineSite(
                                OfflineSiteEntity(
                                    normalizedUrl = cs.normalizedUrl,
                                    host = cs.host,
                                    title = cs.title,
                                    localHtmlPath = "",
                                    visitCount = cs.visitCount.toInt().coerceAtLeast(1),
                                    isPinnedOffline = cs.pinnedOffline,
                                    lastSyncedAt = cs.lastSyncedAtMs,
                                    sizeBytes = cs.sizeBytes,
                                    contentHash = ""
                                )
                            )
                        }
                    }
                }
                summary.pulledPreferences?.let { cp ->
                    val engine = SearchEngine.entries.firstOrNull { it.name == cp.searchEngine }
                    if (engine != null && engine != localPrefs.searchEngine) {
                        repository.setSearchEngine(engine)
                    }
                }
                accountAuthManager.updateSyncStatus(
                    isSyncing = false,
                    lastSyncAt = System.currentTimeMillis(),
                    bookmarksCount = summary.syncedBookmarks,
                    sitesCount = summary.syncedOfflineSites,
                    message = "Synced ${summary.syncedBookmarks} bookmarks • ${summary.syncedOfflineSites} offline sites"
                )
                if (!silent) {
                    _toastEvents.tryEmit("Account & offline sites synced")
                }
            }.onFailure { err ->
                accountAuthManager.updateSyncStatus(
                    isSyncing = false,
                    message = "Sync paused: ${err.localizedMessage ?: "check connection"}"
                )
                if (!silent) {
                    _toastEvents.tryEmit("Sync failed: ${err.localizedMessage ?: "try again"}")
                }
            }
        }
    }

    fun navigateHome() {
        val active = _uiState.value.activeTab ?: return
        sessions[active.id]?.stop()
        updateTab(active.id) {
            it.copy(
                title = if (it.isIncognito) "Incognito Shield" else "Speed Dial",
                url = "",
                isSpeedDial = true,
                isLoading = false,
                progress = 0,
                isFastCacheActive = false,
                isSyncingOffline = false
            )
        }
        _uiState.update { it.copy(omniboxInput = "", isOmniboxFocused = false) }
    }

    fun loadUrlInTab(tabId: String, rawUrl: String) {
        val normalized = SafeSearchEnforcer.enforceSafeSearchOnUrl(rawUrl.trim())
        val check = ProxyAndSafetyDetector.evaluateUrl(normalized, syncedCompanionDomains)
        if (check.isBlocked) {
            closeProxyTabSilently(tabId, check.category ?: BlockCategory.HIDDEN_PROXY)
            return
        }

        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        val session = ensureSession(tab)
        if (_uiState.value.activeTabId == tabId) {
            _uiState.update { it.copy(omniboxInput = normalized, isOmniboxFocused = false) }
        }

        if (tab.isIncognito || !offlineManager.isSuitableForHtmlSnapshot(normalized)) {
            updateTab(tabId) {
                it.copy(
                    url = normalized,
                    isSpeedDial = false,
                    isLoading = true,
                    progress = 10,
                    isFastCacheActive = false
                )
            }
            session.loadUri(normalized)
            return
        }

        viewModelScope.launch {
            val cached = offlineManager.getCachedSite(normalized)
            val localFileUri = cached?.let { offlineManager.resolveLocalFileUri(it) }
            val online = offlineManager.isNetworkAvailable()

            if (cached != null && localFileUri != null && (cached.isPinnedOffline || !online)) {
                updateTab(tabId) {
                    it.copy(
                        title = cached.title,
                        url = normalized,
                        isSpeedDial = false,
                        isLoading = false,
                        progress = 100,
                        isSecure = normalized.startsWith("https://"),
                        isFastCacheActive = true,
                        isSyncingOffline = false,
                        lastSyncedAt = cached.lastSyncedAt
                    )
                }
                // Instant app-like opening from local file bundle — sync only when user requests!
                session.loadUri(localFileUri)
                repository.addHistory(cached.title, normalized)
                offlineManager.recordVisitOnly(normalized, cached.title)
            } else {
                updateTab(tabId) {
                    it.copy(
                        url = normalized,
                        isSpeedDial = false,
                        isLoading = true,
                        progress = 10,
                        isFastCacheActive = false
                    )
                }
                session.loadUri(normalized)
            }
        }
    }

    fun toggleImmersiveMode() {
        _uiState.update { it.copy(isImmersiveMode = !it.isImmersiveMode) }
    }

    fun setImmersiveMode(enabled: Boolean) {
        _uiState.update { it.copy(isImmersiveMode = enabled) }
    }

    fun openPdfUri(uri: Uri, title: String) {
        _uiState.update {
            it.copy(activePdf = ActivePdfDocument(uri = uri, title = title.ifBlank { "Document.pdf" }))
        }
    }

    fun closePdf() {
        _uiState.update { it.copy(activePdf = null) }
    }

    fun addSpeedDialShortcut(title: String, rawUrl: String) {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return
        val normalized = SafeSearchEnforcer.buildOmniboxDestination(
            rawInput = clean,
            engine = preferences.value.searchEngine
        )
        val check = ProxyAndSafetyDetector.evaluateUrl(normalized, syncedCompanionDomains)
        if (check.isBlocked) {
            _toastEvents.tryEmit("Restricted or unsafe site cannot be added")
            return
        }
        val resolvedTitle = title.trim().ifBlank {
            runCatching { Uri.parse(normalized).host?.removePrefix("www.") }.getOrNull() ?: clean
        }
        viewModelScope.launch {
            repository.addSpeedDialShortcut(resolvedTitle, normalized)
            _toastEvents.tryEmit("Added $resolvedTitle to Speed Dial")
        }
    }

    fun goBack() {
        val active = _uiState.value.activeTab ?: return
        if (active.canGoBack) {
            sessions[active.id]?.goBack()
        } else if (!active.isSpeedDial) {
            navigateHome()
        }
    }

    fun goForward() {
        val active = _uiState.value.activeTab ?: return
        if (active.canGoForward) {
            sessions[active.id]?.goForward()
        }
    }

    fun reloadOrStop() {
        val active = _uiState.value.activeTab ?: return
        val session = sessions[active.id] ?: return
        if (active.isLoading) {
            session.stop()
        } else if (!active.isSpeedDial) {
            if (active.isFastCacheActive && active.url.startsWith("http", ignoreCase = true)) {
                updateTab(active.id) { it.copy(isFastCacheActive = false, isLoading = true, progress = 15) }
                session.loadUri(active.url)
            } else {
                session.reload()
            }
        }
    }

    fun toggleDesktopMode() {
        val active = _uiState.value.activeTab ?: return
        val next = !active.isDesktopMode
        updateTab(active.id) { it.copy(isDesktopMode = next) }
        sessions[active.id]?.let { session ->
            session.settings.userAgentMode = if (next) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            if (!active.isSpeedDial) {
                session.reload()
            }
        }
    }

    fun toggleFindBar() {
        val show = !_uiState.value.isFindBarVisible
        if (!show) {
            _uiState.value.activeTab?.let { tab ->
                sessions[tab.id]?.finder?.clear()
            }
        }
        _uiState.update { it.copy(isFindBarVisible = show, findInPageQuery = if (show) it.findInPageQuery else "") }
    }

    fun updateFindQuery(query: String, findNext: Boolean = true) {
        _uiState.update { it.copy(findInPageQuery = query) }
        val active = _uiState.value.activeTab ?: return
        val finder = sessions[active.id]?.finder ?: return
        if (query.isBlank()) {
            finder.clear()
        } else {
            val flags = if (findNext) 0 else GeckoSession.FINDER_FIND_BACKWARDS
            finder.find(query, flags)
        }
    }

    fun toggleCurrentBookmark() {
        val active = _uiState.value.activeTab ?: return
        if (active.isSpeedDial || active.url.isBlank()) return
        val currentlyBookmarked = bookmarks.value.any { it.url == active.url }
        viewModelScope.launch {
            repository.toggleBookmark(active.title, active.url, currentlyBookmarked)
            _toastEvents.tryEmit(if (currentlyBookmarked) "Removed bookmark" else "Added to Speed Dial & Bookmarks")
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            val targetUrl = bookmarks.value.firstOrNull { it.id == id }?.url
            repository.deleteBookmark(id)
            if (accountState.value.user != null && !targetUrl.isNullOrBlank()) {
                cloudSyncRepository.deleteSyncedBookmarkByUrl(targetUrl)
            }
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { repository.deleteHistoryItem(id) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _toastEvents.tryEmit("Browsing history cleared")
        }
    }

    fun downloadDirectUrl(url: String, mimeTypeHint: String? = null) {
        val activeUrl = _uiState.value.activeTab?.url
        downloader.downloadUrl(
            url = url,
            mimeTypeHint = mimeTypeHint,
            pageReferer = activeUrl,
            extraBlockedDomains = syncedCompanionDomains,
            onStarted = { fileName ->
                _toastEvents.tryEmit("Downloading $fileName to Downloads/SakeAura")
            },
            onCompleted = { fileName, success, err ->
                _toastEvents.tryEmit(
                    if (success) "Downloaded: $fileName" else (err ?: "Download failed: $fileName")
                )
            }
        )
    }

    fun dismissContextMenu() {
        _uiState.update { it.copy(contextElement = null) }
    }

    fun copyUrlToClipboard(url: String) {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("URL", url))
        _toastEvents.tryEmit("Link copied")
    }

    fun openDownload(download: DownloadEntity) {
        val isPdf = download.mimeType.contains("pdf", ignoreCase = true) ||
            download.fileName.endsWith(".pdf", ignoreCase = true)
        if (isPdf) {
            val uri = if (download.localPath.startsWith("content://")) {
                Uri.parse(download.localPath)
            } else {
                val f = java.io.File(download.localPath)
                if (!f.exists()) {
                    _toastEvents.tryEmit("PDF file no longer exists on disk.")
                    return
                }
                Uri.fromFile(f)
            }
            openPdfUri(uri, download.fileName)
            return
        }
        downloader.openDownloadedFile(download).onFailure { err ->
            _toastEvents.tryEmit(err.message ?: "Unable to open file")
        }
    }

    fun deleteDownload(id: Long) {
        viewModelScope.launch { repository.deleteDownload(id) }
    }

    fun setSearchEngine(engine: SearchEngine) {
        viewModelScope.launch { repository.setSearchEngine(engine) }
    }

    fun setDesktopModeByDefault(enabled: Boolean) {
        viewModelScope.launch { repository.setDesktopModeByDefault(enabled) }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoCheckUpdates(enabled) }
    }

    fun setAutoCacheRepeatVisits(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoCacheRepeatVisits(enabled) }
    }

    fun setOfflineFullBundle(enabled: Boolean) {
        viewModelScope.launch { repository.setOfflineFullBundle(enabled) }
    }

    fun checkForUpdatesManually() {
        viewModelScope.launch { GitHubSelfUpdater.checkForUpdate(silentIfUpToDate = false) }
    }

    fun downloadUpdate(release: ReleaseMetadata) {
        viewModelScope.launch { GitHubSelfUpdater.downloadAndVerifyUpdate(appContext, release) }
    }

    fun installReadyUpdate(state: UpdateState.ReadyToInstall) {
        GitHubSelfUpdater.installVerifiedApk(appContext, state.release, state.apkFile)
    }

    fun shareActivePage() {
        val active = _uiState.value.activeTab ?: return
        if (active.url.isBlank()) return
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, active.title)
            putExtra(Intent.EXTRA_TEXT, active.url)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(shareIntent, "Share page").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(chooser)
    }

    fun onAndroidPermissionsResult(granted: Boolean) {
        val pending = _androidPermissionRequest.value ?: return
        _androidPermissionRequest.value = null
        if (granted) pending.callback.grant() else pending.callback.reject()
    }

    fun onContentPermissionDecision(allow: Boolean) {
        val pending = _contentPermissionRequest.value ?: return
        _contentPermissionRequest.value = null
        pending.result.complete(
            if (allow) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
            else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
        )
    }

    fun handleIncomingViewIntent(url: String?) {
        if (url.isNullOrBlank()) return
        if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
            createTab(isIncognito = false, initialUrl = url, select = true)
        }
    }

    private fun closeProxyTabSilently(tabId: String, category: BlockCategory) {
        viewModelScope.launch {
            repository.incrementBlockedThreatCount()
        }
        sessions.remove(tabId)?.apply {
            stop()
            close()
        }
        _uiState.update { state ->
            val remaining = state.tabs.filterNot { it.id == tabId }
            val nextTabs = remaining.ifEmpty { listOf(BrowserTab()) }
            val nextActive = if (state.activeTabId == tabId) {
                nextTabs.last()
            } else {
                nextTabs.firstOrNull { it.id == state.activeTabId } ?: nextTabs.last()
            }
            state.copy(
                tabs = nextTabs,
                activeTabId = nextActive.id,
                omniboxInput = nextActive.url,
                isOmniboxFocused = false
            )
        }
        val notice = when (category) {
            BlockCategory.HIDDEN_PROXY -> "Hidden proxy blocked & tab closed"
            BlockCategory.DOH_BYPASS -> "DNS bypass blocked & tab closed"
            BlockCategory.ADULT_CONTENT, BlockCategory.GAMBLING -> "Restricted site blocked & tab closed"
        }
        _toastEvents.tryEmit(notice)
    }

    private fun ensureSession(tab: BrowserTab): GeckoSession {
        sessions[tab.id]?.let { return it }

        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(tab.isIncognito)
            .userAgentMode(
                if (tab.isDesktopMode) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            )
            .build()

        val session = GeckoSession(settings)

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val check = ProxyAndSafetyDetector.evaluateUrl(request.uri, syncedCompanionDomains)
                if (check.isBlocked) {
                    closeProxyTabSilently(tab.id, check.category ?: BlockCategory.HIDDEN_PROXY)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                val enforced = SafeSearchEnforcer.enforceSafeSearchOnUrl(request.uri)
                if (enforced != request.uri &&
                    request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT &&
                    !request.isRedirect
                ) {
                    session.loadUri(enforced)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                val check = ProxyAndSafetyDetector.evaluateUrl(uri, syncedCompanionDomains)
                if (check.isBlocked) {
                    closeProxyTabSilently(tab.id, check.category ?: BlockCategory.HIDDEN_PROXY)
                    return GeckoResult.fromValue(null)
                }
                val currentIsIncognito = _uiState.value.tabs.firstOrNull { it.id == tab.id }?.isIncognito ?: false
                val newTabId = createTab(isIncognito = currentIsIncognito, initialUrl = null, select = true)
                val newTab = _uiState.value.tabs.first { it.id == newTabId }
                val childSession = ensureSession(newTab)
                updateTab(newTabId) { it.copy(url = uri, isSpeedDial = false) }
                return GeckoResult.fromValue(childSession)
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                val safeUrl = url.orEmpty()
                if (safeUrl.isNotBlank() && !safeUrl.equals("about:blank", ignoreCase = true)) {
                    // Keep the original https:// URL in omnibox when displaying our local offline bundle file
                    if (offlineManager.isOfflineBundleFileUri(safeUrl)) {
                        return
                    }
                    val check = ProxyAndSafetyDetector.evaluateUrl(safeUrl, syncedCompanionDomains)
                    if (check.isBlocked) {
                        closeProxyTabSilently(tab.id, check.category ?: BlockCategory.HIDDEN_PROXY)
                        return
                    }
                    updateTab(tab.id) { it.copy(url = safeUrl, isSpeedDial = false, isFastCacheActive = false) }
                    if (_uiState.value.activeTabId == tab.id && !_uiState.value.isOmniboxFocused) {
                        _uiState.update { it.copy(omniboxInput = safeUrl) }
                    }
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                updateTab(tab.id) { it.copy(canGoBack = canGoBack) }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                updateTab(tab.id) { it.copy(canGoForward = canGoForward) }
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                if (!url.equals("about:blank", ignoreCase = true)) {
                    updateTab(tab.id) { it.copy(isLoading = true, progress = 15) }
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                updateTab(tab.id) { it.copy(progress = progress, isLoading = progress < 100) }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                updateTab(tab.id) { it.copy(isLoading = false, progress = 100) }
                val latest = _uiState.value.tabs.firstOrNull { it.id == tab.id } ?: return
                if (!latest.isIncognito &&
                    !latest.isSpeedDial &&
                    !latest.isFastCacheActive &&
                    (latest.url.startsWith("http://", true) || latest.url.startsWith("https://", true))
                ) {
                    viewModelScope.launch {
                        repository.addHistory(latest.title, latest.url)
                        val synced = offlineManager.recordVisitAndAutoSync(
                            rawUrl = latest.url,
                            titleHint = latest.title,
                            desktopMode = latest.isDesktopMode,
                            extraBlockedDomains = syncedCompanionDomains,
                            autoCacheEnabled = preferences.value.autoCacheRepeatVisits,
                            includeFullAssets = preferences.value.offlineFullBundle
                        )
                        if (synced != null) {
                            updateTab(tab.id) { it.copy(lastSyncedAt = synced.entity.lastSyncedAt) }
                        }
                    }
                }
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                updateTab(tab.id) { it.copy(isSecure = securityInfo.isSecure) }
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!title.isNullOrBlank()) {
                    updateTab(tab.id) { it.copy(title = title) }
                }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                _uiState.update { it.copy(isFullScreen = fullScreen) }
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val activeUrl = _uiState.value.tabs.firstOrNull { it.id == tab.id }?.url
                downloader.enqueueExternalResponse(
                    response = response,
                    pageReferer = activeUrl,
                    extraBlockedDomains = syncedCompanionDomains,
                    onStarted = { fileName ->
                        _toastEvents.tryEmit("Downloading $fileName to Downloads/SakeAura")
                    },
                    onCompleted = { fileName, success, err ->
                        _toastEvents.tryEmit(
                            if (success) "Downloaded: $fileName" else (err ?: "Download failed: $fileName")
                        )
                    }
                )
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement
            ) {
                if (!element.linkUri.isNullOrBlank() || !element.srcUri.isNullOrBlank()) {
                    val pageUrl = _uiState.value.tabs.firstOrNull { it.id == tab.id }?.url
                    _uiState.update {
                        it.copy(
                            contextElement = PendingContextElement(
                                linkUri = element.linkUri,
                                srcUri = element.srcUri,
                                title = element.title,
                                altText = element.altText,
                                pageUrl = pageUrl
                            )
                        )
                    }
                }
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                val reqPerms = permissions?.filter { it.isNotBlank() }?.toTypedArray()
                if (reqPerms.isNullOrEmpty()) {
                    callback.grant()
                } else {
                    _androidPermissionRequest.value = PendingAndroidPermissionRequest(reqPerms, callback)
                }
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int> {
                val result = GeckoResult<Int>()
                val label = when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "Location"
                    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "Protected Media Playback"
                    GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> "Notifications"
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> "Audible Autoplay"
                    else -> "Site Permission"
                }
                if (perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ||
                    perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE
                ) {
                    result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                    return result
                }
                val host = runCatching { android.net.Uri.parse(perm.uri).host }.getOrNull() ?: perm.uri
                _contentPermissionRequest.value = PendingContentPermissionRequest(
                    host = host,
                    permissionTypeLabel = label,
                    result = result
                )
                return result
            }
        }

        session.open(runtime)
        sessions[tab.id] = session
        return session
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _uiState.update { state ->
            state.copy(tabs = state.tabs.map { if (it.id == tabId) transform(it) else it })
        }
    }

    override fun onCleared() {
        super.onCleared()
        accountAuthManager.release()
        sessions.values.forEach { it.close() }
        sessions.clear()
    }
}
