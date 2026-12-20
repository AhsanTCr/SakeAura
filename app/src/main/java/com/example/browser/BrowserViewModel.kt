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
import com.example.data.BookmarksHtmlCodec
import com.example.data.BrowserDownloader
import com.example.data.BrowserPreferences
import com.example.data.BrowserRepository
import com.example.data.CloudSyncRepository
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.data.OfflineSiteEntity
import com.example.data.AppThemeMode
import com.example.data.OfflineSiteManager
import com.example.data.ReaderTheme
import com.example.data.ApkScanLogEntry
import com.example.data.ApkScanOutcome
import com.example.data.SavedOfflinePage
import com.example.data.SafeApkQuarantineManager
import com.example.data.SpeedProfile
import com.example.data.StorageUsageBreakdown
import com.example.data.TabsFilter
import com.example.engine.GeckoEngineProvider
import com.example.shield.AntiTamperGuard
import com.example.shield.ApkInspectionResult
import com.example.shield.ApkSafetyInspector
import com.example.shield.BlockCategory
import com.example.shield.DevicePolicyHelper
import com.example.shield.DeviceProtectionStatus
import com.example.shield.DnsBlockedLogEntry
import com.example.shield.DnsBootPrefs
import com.example.shield.PrivateDnsWatchdog
import com.example.shield.ProxyAndSafetyDetector
import com.example.shield.SafeSearchEnforcer
import com.example.shield.SakeAuraDnsVpnService
import com.example.shield.SearchEngine
import com.example.shield.SheildlenzPolicyBridge
import com.example.shield.StrictDnsProvider
import com.example.ui.ActivePdfDocument
import com.example.updater.GitHubSelfUpdater
import com.example.updater.ReleaseMetadata
import com.example.updater.UpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
import org.mozilla.geckoview.StorageController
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
    val lastSyncedAt: Long = 0L,
    val lastActiveAt: Long = System.currentTimeMillis(),
    val isHibernated: Boolean = false,
    val savedSessionState: String? = null,
    val isAppMode: Boolean = false,
    val scrollY: Int = 0
)

data class PendingAndroidPermissionRequest(
    val permissions: Array<String>,
    val callback: GeckoSession.PermissionDelegate.Callback
)

data class PendingContentPermissionRequest(
    val host: String,
    val permKey: String,
    val permissionTypeLabel: String,
    val isIncognito: Boolean,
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
        SheildlenzPolicyBridge.CompanionStatus(false, false, 0),
    val liveSessionCount: Int = 0,
    val hibernatedTabCount: Int = 0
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
    val isError: Boolean = false,
    val pagesDone: Int = 0,
    val pagesTotal: Int = 0,
    val assetsDone: Int = 0,
    val totalBytes: Long = 0L
)

data class OfflinePagesSheetState(
    val site: OfflineSiteEntity,
    val pages: List<SavedOfflinePage>
)

sealed class PendingApkGateState {
    data class Inspecting(val fileName: String, val sourceUrl: String) : PendingApkGateState()
    data class SafeReady(
        val safe: ApkInspectionResult.Safe,
        val detectedAtMillis: Long = System.currentTimeMillis()
    ) : PendingApkGateState()
    data class Rejected(val rejected: ApkInspectionResult.Rejected) : PendingApkGateState()
}

sealed class PinVerificationResult {
    data object Success : PinVerificationResult()
    data class Failed(val attempts: Int, val lockedUntilMillis: Long) : PinVerificationResult()
    data class LockedOut(val lockedUntilMillis: Long) : PinVerificationResult()
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = BrowserRepository(appContext)
    private val downloader = BrowserDownloader(
        context = appContext,
        repository = repository,
        scope = viewModelScope,
        authedFetcher = { url -> GeckoEngineProvider.fetchSameOriginBytesWithSession(url) }
    )
    private val offlineManager = OfflineSiteManager(appContext, repository)
    private val accountAuthManager = AccountAuthManager(appContext)
    private val cloudSyncRepository = CloudSyncRepository(appContext)

    private val runtime: GeckoRuntime by lazy { GeckoEngineProvider.getRuntime(appContext) }
    private val sessions = mutableMapOf<String, GeckoSession>()
    private var syncedCompanionDomains: Set<String> = emptySet()
    val isLowRamDevice: Boolean = WebAppShortcutHelper.isLowRamDevice(appContext)

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val _undoCloseEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val undoCloseEvents: SharedFlow<String> = _undoCloseEvents.asSharedFlow()

    private val _recentlyClosedTabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val recentlyClosedTabs: StateFlow<List<BrowserTab>> = _recentlyClosedTabs.asStateFlow()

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
    private var offlineBundleJob: Job? = null

    private val _readerModeState = MutableStateFlow<ReaderModeState>(ReaderModeState.Idle)
    val readerModeState: StateFlow<ReaderModeState> = _readerModeState.asStateFlow()

    private val _offlinePagesSheetState = MutableStateFlow<OfflinePagesSheetState?>(null)
    val offlinePagesSheetState: StateFlow<OfflinePagesSheetState?> = _offlinePagesSheetState.asStateFlow()

    private val _isIncognitoUnlocked = MutableStateFlow(false)
    val isIncognitoUnlocked: StateFlow<Boolean> = _isIncognitoUnlocked.asStateFlow()

    private val _storageBreakdown = MutableStateFlow(StorageUsageBreakdown())
    val storageBreakdown: StateFlow<StorageUsageBreakdown> = _storageBreakdown.asStateFlow()

    private val _deviceProtectionStatus = MutableStateFlow(DeviceProtectionStatus())
    val deviceProtectionStatus: StateFlow<DeviceProtectionStatus> = _deviceProtectionStatus.asStateFlow()

    private val _pendingApkGate = MutableStateFlow<PendingApkGateState?>(null)
    val pendingApkGate: StateFlow<PendingApkGateState?> = _pendingApkGate.asStateFlow()

    @Volatile
    var hasLoadedPreferences: Boolean = false
        private set

    private val maxSavedSessionStateChars: Int =
        if (isLowRamDevice) LOW_RAM_SAVED_SESSION_STATE_CHARS else MAX_SAVED_SESSION_STATE_CHARS

    init {
        GeckoEngineProvider.setGuardEventListener { event ->
            when (event.type) {
                "TRACKERS_BLOCKED_BATCH" -> {
                    viewModelScope.launch { repository.incrementBlockedTrackerCount(event.count) }
                    return@setGuardEventListener
                }
                "SIGNED_IN_SITE_DETECTED" -> {
                    val matchedTab = _uiState.value.tabs.firstOrNull {
                        !it.isSpeedDial && !it.isFastCacheActive && it.url.equals(event.url, ignoreCase = true)
                    } ?: _uiState.value.activeTab
                    if (matchedTab != null && !matchedTab.isIncognito && !matchedTab.isFastCacheActive &&
                        (event.url.startsWith("http://", true) || event.url.startsWith("https://", true))
                    ) {
                        val titleHint = event.reason.ifBlank { matchedTab.title }
                        viewModelScope.launch {
                            repository.recordSignedInSite(event.url, titleHint)
                        }
                    }
                    return@setGuardEventListener
                }
                "PROXY_DOM_DETECTED", "PROXY_REQUEST_BLOCKED" -> {
                    val currentTab = _uiState.value.activeTab ?: return@setGuardEventListener
                    closeProxyTabSilently(currentTab.id, BlockCategory.HIDDEN_PROXY)
                }
                "ADULT_DOM_DETECTED", "ADULT_REQUEST_BLOCKED" -> {
                    val currentTab = _uiState.value.activeTab ?: return@setGuardEventListener
                    closeProxyTabSilently(currentTab.id, BlockCategory.ADULT_CONTENT)
                }
                "CUSTOM_RULE_BLOCKED" -> {
                    val currentTab = _uiState.value.activeTab ?: return@setGuardEventListener
                    closeProxyTabSilently(currentTab.id, BlockCategory.CUSTOM_RULE)
                }
            }
        }

        // Load preferences promptly while deferring non-critical IPC & network checks
        // so the first frame and Speed Dial paint immediately on low-end devices.
        viewModelScope.launch {
            val prefs = repository.preferences.first()
            hasLoadedPreferences = true
            GeckoEngineProvider.updateTrackerBlocking(prefs.speedProfile != SpeedProfile.FULL)
            GeckoEngineProvider.updateSiteZooms(prefs.siteTextZoomMap)
            ProxyAndSafetyDetector.updateCustomRules(prefs.customAllowlistDomains, prefs.customBlocklistDomains)
            GeckoEngineProvider.updateCustomDomainRules(prefs.customAllowlistDomains, prefs.customBlocklistDomains)
            delay(1200L)
            val (status, domains) = SheildlenzPolicyBridge.fetchSyncedDomainsIfTrusted(appContext)
            syncedCompanionDomains = domains
            _uiState.update { it.copy(companionStatus = status) }
            if (prefs.autoCheckUpdates) {
                delay(3500L)
                GitHubSelfUpdater.checkForUpdate(silentIfUpToDate = true)
            }
        }

        viewModelScope.launch {
            repository.preferences.collect { prefs ->
                ProxyAndSafetyDetector.updateCustomRules(prefs.customAllowlistDomains, prefs.customBlocklistDomains)
                GeckoEngineProvider.updateCustomDomainRules(prefs.customAllowlistDomains, prefs.customBlocklistDomains)
                DnsBootPrefs.syncCustomRules(appContext, prefs.customAllowlistDomains, prefs.customBlocklistDomains)
                DnsBootPrefs.saveProvider(appContext, prefs.strictDnsProvider)
                if (prefs.dnsBlockedLogs.isNotEmpty()) {
                    SakeAuraDnsVpnService.seedBlockedLogs(prefs.dnsBlockedLogs)
                }
            }
        }

        viewModelScope.launch {
            repository.offlineSites.collect { sites ->
                val savedCount = sites.count { it.localHtmlPath.isNotBlank() && it.sizeBytes > 0L }
                _storageBreakdown.value = offlineManager.computeStorageBreakdown(savedCount)
            }
        }

        viewModelScope.launch {
            SakeAuraDnsVpnService.isRunning.collect { refreshDeviceProtectionStatus() }
        }
        viewModelScope.launch {
            SakeAuraDnsVpnService.blockedQueriesCount.collect { refreshDeviceProtectionStatus() }
        }
        viewModelScope.launch {
            SakeAuraDnsVpnService.recentBlockedLogs.collect { logs ->
                if (logs.isNotEmpty()) {
                    repository.saveDnsBlockedLogs(logs)
                }
            }
        }
        viewModelScope.launch {
            repository.preferences.collect { prefs ->
                DnsBootPrefs.setPrivateDnsAutoRestore(appContext, prefs.privateDnsAutoRestoreEnabled)
                PrivateDnsWatchdog.loadStats(appContext)
                PrivateDnsWatchdog.syncPeriodicWatchdogJob(appContext, prefs.privateDnsAutoRestoreEnabled)
                if (prefs.privateDnsAutoRestoreEnabled) {
                    PrivateDnsWatchdog.checkAndRestoreIfNeeded(appContext)
                }
                _deviceProtectionStatus.value = DevicePolicyHelper.readStatus(appContext, prefs.strictDnsProvider)
            }
        }

        val restored = TabSessionStore.restore(appContext)
        if (restored != null) {
            val activeRestored = restored.tabs.firstOrNull { it.id == restored.activeTabId } ?: restored.tabs.first()
            _uiState.update {
                it.copy(
                    tabs = restored.tabs,
                    activeTabId = activeRestored.id,
                    omniboxInput = activeRestored.url
                )
            }
            if (!activeRestored.isSpeedDial) {
                restoreTabSessionIfNeeded(activeRestored.id)
                enforceActiveSessionBudget(activeRestored.id)
            } else {
                refreshSessionCounts()
            }
        } else {
            createTab(isIncognito = false, initialUrl = null, select = true)
        }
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
            isDesktopMode = desktopDefault,
            lastActiveAt = System.currentTimeMillis()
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
        } else if (select) {
            enforceActiveSessionBudget(tab.id)
        } else {
            refreshSessionCounts()
        }
        persistOpenTabsNow()
        return tab.id
    }

    fun selectTab(tabId: String) {
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        val now = System.currentTimeMillis()
        updateTab(tabId) { it.copy(lastActiveAt = now) }
        _uiState.update {
            it.copy(
                activeTabId = tabId,
                omniboxInput = tab.url,
                isOmniboxFocused = false,
                isFindBarVisible = false,
                findInPageQuery = "",
                isImmersiveMode = tab.isAppMode
            )
        }
        if (!tab.isSpeedDial && sessions[tabId] == null) {
            restoreTabSessionIfNeeded(tabId)
        }
        enforceActiveSessionBudget(tabId)
        persistOpenTabsNow()
    }

    fun switchToAdjacentTab(offset: Int) {
        val tabs = _uiState.value.tabs
        if (tabs.size <= 1 || offset == 0) return
        val currentIdx = tabs.indexOfFirst { it.id == _uiState.value.activeTabId }.coerceAtLeast(0)
        val nextIdx = (currentIdx + offset + tabs.size) % tabs.size
        selectTab(tabs[nextIdx].id)
    }

    fun closeTab(tabId: String) {
        val closingTab = _uiState.value.tabs.firstOrNull { it.id == tabId }
        if (closingTab != null && !closingTab.isIncognito && !closingTab.isSpeedDial && closingTab.url.isNotBlank()) {
            val snapshot = closingTab.copy(isLoading = false, progress = 0, isHibernated = true, savedSessionState = null)
            _recentlyClosedTabs.update { prev ->
                (listOf(snapshot) + prev.filterNot { it.id == snapshot.id }).take(MAX_RECENTLY_CLOSED_TABS)
            }
            _undoCloseEvents.tryEmit(closingTab.title.ifBlank { closingTab.url })
        }
        sessions.remove(tabId)?.apply {
            stop()
            close()
        }
        _uiState.update { state ->
            val remaining = state.tabs.filterNot { it.id == tabId }
            if (remaining.isEmpty()) {
                val fresh = BrowserTab()
                state.copy(
                    tabs = listOf(fresh),
                    activeTabId = fresh.id,
                    omniboxInput = "",
                    isOmniboxFocused = false,
                    isImmersiveMode = false
                )
            } else {
                val nextActive = if (state.activeTabId == tabId) {
                    remaining.maxByOrNull { it.lastActiveAt } ?: remaining.last()
                } else {
                    remaining.firstOrNull { it.id == state.activeTabId } ?: remaining.last()
                }
                state.copy(
                    tabs = remaining,
                    activeTabId = nextActive.id,
                    omniboxInput = nextActive.url,
                    isImmersiveMode = nextActive.isAppMode
                )
            }
        }
        val activeId = _uiState.value.activeTabId
        if (_uiState.value.activeTab?.let { !it.isSpeedDial } == true && sessions[activeId] == null) {
            restoreTabSessionIfNeeded(activeId)
        }
        enforceActiveSessionBudget(activeId)
        persistOpenTabsNow()
    }

    fun closeAllTabs(filter: TabsFilter) {
        val currentTabs = _uiState.value.tabs
        val toClose = when (filter) {
            TabsFilter.ALL -> currentTabs
            TabsFilter.NORMAL -> currentTabs.filter { !it.isIncognito }
            TabsFilter.INCOGNITO -> currentTabs.filter { it.isIncognito }
        }
        if (toClose.isEmpty()) return

        val closeIds = toClose.mapTo(HashSet()) { it.id }
        val normalSnapshots = toClose
            .filter { !it.isIncognito && !it.isSpeedDial && it.url.isNotBlank() }
            .map { it.copy(isLoading = false, progress = 0, isHibernated = true, savedSessionState = null) }
        if (normalSnapshots.isNotEmpty()) {
            _recentlyClosedTabs.update { prev ->
                val seen = HashSet<String>()
                (normalSnapshots.reversed() + prev)
                    .filter { seen.add(it.id) }
                    .take(MAX_RECENTLY_CLOSED_TABS)
            }
        }
        for (id in closeIds) {
            sessions.remove(id)?.apply {
                stop()
                close()
            }
        }
        _uiState.update { state ->
            val remaining = state.tabs.filterNot { it.id in closeIds }
            if (remaining.isEmpty()) {
                val fresh = BrowserTab()
                state.copy(
                    tabs = listOf(fresh),
                    activeTabId = fresh.id,
                    omniboxInput = "",
                    isOmniboxFocused = false,
                    isImmersiveMode = false
                )
            } else {
                val nextActive = if (state.activeTabId in closeIds) {
                    remaining.maxByOrNull { it.lastActiveAt } ?: remaining.last()
                } else {
                    remaining.firstOrNull { it.id == state.activeTabId } ?: remaining.last()
                }
                state.copy(
                    tabs = remaining,
                    activeTabId = nextActive.id,
                    omniboxInput = nextActive.url,
                    isImmersiveMode = nextActive.isAppMode
                )
            }
        }
        val activeId = _uiState.value.activeTabId
        if (_uiState.value.activeTab?.let { !it.isSpeedDial } == true && sessions[activeId] == null) {
            restoreTabSessionIfNeeded(activeId)
        }
        enforceActiveSessionBudget(activeId)
        persistOpenTabsNow()
        val label = when (filter) {
            TabsFilter.ALL -> "tab(s)"
            TabsFilter.NORMAL -> "normal tab(s)"
            TabsFilter.INCOGNITO -> "Incognito tab(s)"
        }
        _toastEvents.tryEmit("Closed ${toClose.size} $label")
    }

    fun reopenLastClosedTab() {
        val stack = _recentlyClosedTabs.value
        val toRestore = stack.firstOrNull() ?: return
        _recentlyClosedTabs.value = stack.drop(1)
        val restoredTab = toRestore.copy(
            id = UUID.randomUUID().toString(),
            lastActiveAt = System.currentTimeMillis(),
            isHibernated = false
        )
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + restoredTab,
                activeTabId = restoredTab.id,
                omniboxInput = restoredTab.url,
                isOmniboxFocused = false,
                isImmersiveMode = restoredTab.isAppMode
            )
        }
        if (!restoredTab.isSpeedDial && restoredTab.url.isNotBlank()) {
            loadUrlInTab(restoredTab.id, restoredTab.url)
        } else {
            enforceActiveSessionBudget(restoredTab.id)
        }
        persistOpenTabsNow()
    }

    fun persistOpenTabsNow() {
        val state = _uiState.value
        if (state.tabs.isEmpty()) return
        TabSessionStore.save(appContext, state.tabs, state.activeTabId)
    }

    fun updateOmniboxInput(text: String) {
        _uiState.update { it.copy(omniboxInput = text) }
    }

    fun setOmniboxFocused(focused: Boolean) {
        _uiState.update { it.copy(isOmniboxFocused = focused) }
    }

    fun submitOmnibox(rawInput: String) {
        submitOmniboxWithEngine(rawInput, preferences.value.searchEngine)
    }

    fun submitOmniboxWithEngine(rawInput: String, engine: SearchEngine) {
        val active = _uiState.value.activeTab ?: return
        val destination = SafeSearchEnforcer.buildOmniboxDestination(
            rawInput = rawInput,
            engine = engine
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
                includeFullAssets = preferences.value.offlineFullBundle,
                authedFetcher = { url -> GeckoEngineProvider.fetchSameOriginHtmlWithSession(url) },
                authedAssetFetcher = { url -> GeckoEngineProvider.fetchSameOriginBytesWithSession(url) }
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

        if (_offlineBundleProgress.value.isRunning) {
            _toastEvents.tryEmit("An offline download is already running")
            return
        }
        val activeUrl = active.url
        val wasFastCache = active.isFastCacheActive
        updateTab(active.id) { it.copy(isSyncingOffline = true) }
        offlineBundleJob?.cancel()
        offlineBundleJob = viewModelScope.launch {
            try {
                // Capture the exact rendered DOM if the user is viewing this page live (keeps signed-in state!)
                val liveCapture = if (!wasFastCache) {
                    GeckoEngineProvider.captureLivePageDom(activeUrl)
                } else {
                    null
                }
                _offlineBundleProgress.value = OfflineBundleProgress(
                    isRunning = true,
                    stage = if (liveCapture != null) "Capturing signed-in page…" else "Preparing offline save…",
                    percent = 6,
                    targetLabel = active.title.ifBlank { activeUrl }
                )
                val res = offlineManager.downloadAndCacheSite(
                    rawUrl = activeUrl,
                    titleHint = active.title,
                    desktopMode = active.isDesktopMode,
                    pinOffline = true,
                    extraBlockedDomains = syncedCompanionDomains,
                    includeFullAssets = preferences.value.offlineFullBundle,
                    liveInitialCapture = liveCapture,
                    authedFetcher = { url -> GeckoEngineProvider.fetchSameOriginHtmlWithSession(url) },
                    authedAssetFetcher = { url -> GeckoEngineProvider.fetchSameOriginBytesWithSession(url) },
                    onProgress = { snap ->
                        _offlineBundleProgress.value = OfflineBundleProgress(
                            isRunning = true,
                            stage = snap.stage,
                            percent = snap.percent,
                            targetLabel = active.title.ifBlank { activeUrl },
                            pagesDone = snap.pagesDone,
                            pagesTotal = snap.pagesTotal,
                            assetsDone = snap.assetsDone,
                            totalBytes = snap.totalBytes
                        )
                    }
                )
                res.onSuccess { outcome ->
                    updateTab(active.id) {
                        it.copy(
                            isFastCacheActive = true,
                            isSyncingOffline = false,
                            lastSyncedAt = outcome.entity.lastSyncedAt
                        )
                    }
                    val sizeLabel = OfflineSiteManager.formatBytes(outcome.entity.sizeBytes)
                    val summary = if (outcome.isAuthenticatedSnapshot) {
                        "Saved signed-in snapshot (${outcome.pageCount} page(s), $sizeLabel)"
                    } else {
                        "Saved offline (${outcome.pageCount} page(s), $sizeLabel)"
                    }
                    _offlineBundleProgress.value = OfflineBundleProgress(
                        isRunning = false,
                        percent = 100,
                        lastResultMessage = summary,
                        isError = false,
                        pagesDone = outcome.pageCount,
                        pagesTotal = outcome.pageCount,
                        assetsDone = outcome.bundledAssetCount,
                        totalBytes = outcome.entity.sizeBytes
                    )
                    if (outcome.isAuthenticatedSnapshot) {
                        repository.recordSignedInSite(outcome.entity.normalizedUrl, outcome.entity.title)
                    }
                    _toastEvents.tryEmit(summary)
                }.onFailure { err ->
                    updateTab(active.id) { it.copy(isSyncingOffline = false) }
                    val msg = err.message.orEmpty()
                    when {
                        msg == "SESSION_EXPIRED" -> {
                            val warning = "Session expired — sign in and tap Save to update"
                            _offlineBundleProgress.value = OfflineBundleProgress(
                                isRunning = false,
                                lastResultMessage = warning,
                                isError = true
                            )
                            _toastEvents.tryEmit(warning)
                        }
                        msg.startsWith("NON_HTML:") -> {
                            _offlineBundleProgress.value = OfflineBundleProgress(isRunning = false)
                            downloadDirectUrl(activeUrl, msg.removePrefix("NON_HTML:"))
                        }
                        else -> {
                            val failureMsg = msg.ifBlank { "Unable to save site offline" }
                            _offlineBundleProgress.value = OfflineBundleProgress(
                                isRunning = false,
                                lastResultMessage = failureMsg,
                                isError = true
                            )
                            _toastEvents.tryEmit(failureMsg)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                updateTab(active.id) { it.copy(isSyncingOffline = false) }
                throw ce
            }
        }
    }

    fun cancelOfflineBundle() {
        val wasRunning = _offlineBundleProgress.value.isRunning || offlineBundleJob?.isActive == true
        offlineBundleJob?.cancel()
        offlineBundleJob = null
        val active = _uiState.value.activeTab
        if (active != null && active.isSyncingOffline) {
            updateTab(active.id) { it.copy(isSyncingOffline = false) }
        }
        if (wasRunning) {
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = false,
                percent = 0,
                lastResultMessage = "Offline download cancelled",
                isError = false
            )
            _toastEvents.tryEmit("Offline download cancelled")
        }
    }

    fun openOfflineSite(site: OfflineSiteEntity, launchAsApp: Boolean? = null) {
        val active = _uiState.value.activeTab ?: return
        val check = ProxyAndSafetyDetector.evaluateUrl(site.normalizedUrl, syncedCompanionDomains)
        if (check.isBlocked) {
            viewModelScope.launch { offlineManager.deleteOfflineSite(site) }
            _toastEvents.tryEmit("Restricted site removed")
            return
        }

        val asApp = launchAsApp ?: preferences.value.openSavedSitesAsApp
        val session = ensureSession(active)
        val localFileUri = offlineManager.resolveLocalFileUri(site)
        val now = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                omniboxInput = site.normalizedUrl,
                isOmniboxFocused = false,
                isImmersiveMode = asApp
            )
        }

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
                    lastSyncedAt = site.lastSyncedAt,
                    lastActiveAt = now,
                    isHibernated = false,
                    isAppMode = asApp
                )
            }
            // Instant local app-like load from disk — zero network wait, zero Binder crash on Android 7!
            session.loadUri(localFileUri)
            enforceActiveSessionBudget(active.id)
            viewModelScope.launch {
                repository.addHistory(site.title, site.normalizedUrl)
                offlineManager.recordVisitOnly(site.normalizedUrl, site.title)
            }
        } else {
            if (asApp) {
                openWebApp(site.normalizedUrl, site.title)
            } else {
                loadUrlInTab(active.id, site.normalizedUrl)
            }
        }
    }

    fun openOfflinePagesSheet(site: OfflineSiteEntity) {
        viewModelScope.launch {
            val pages = offlineManager.listPagesForOfflineSite(site)
            if (pages.isEmpty()) {
                _toastEvents.tryEmit("No saved offline pages found")
                return@launch
            }
            _offlinePagesSheetState.value = OfflinePagesSheetState(site = site, pages = pages)
        }
    }

    fun openOfflinePagesForActiveTab() {
        val active = _uiState.value.activeTab ?: return
        val normalized = offlineManager.normalizeUrl(active.url)
        val matched = offlineSites.value.firstOrNull { site ->
            site.localHtmlPath.isNotBlank() && (
                site.normalizedUrl.equals(normalized, ignoreCase = true) ||
                    (site.host.isNotBlank() && active.url.contains(site.host, ignoreCase = true))
                )
        }
        if (matched != null) {
            openOfflinePagesSheet(matched)
        } else {
            _toastEvents.tryEmit("No saved offline bundle for this site")
        }
    }

    fun closeOfflinePagesSheet() {
        _offlinePagesSheetState.value = null
    }

    fun openOfflineBundlePage(site: OfflineSiteEntity, page: SavedOfflinePage) {
        val active = _uiState.value.activeTab ?: return
        val check = ProxyAndSafetyDetector.evaluateUrl(page.originalUrl, syncedCompanionDomains)
        if (check.isBlocked) {
            _toastEvents.tryEmit("Restricted or unsafe page blocked")
            return
        }
        val session = ensureSession(active)
        val now = System.currentTimeMillis()
        _offlinePagesSheetState.value = null
        _uiState.update {
            it.copy(
                omniboxInput = page.originalUrl,
                isOmniboxFocused = false
            )
        }
        updateTab(active.id) {
            it.copy(
                title = if (page.relPath == "index.html") site.title else "${site.title} • ${page.displayLabel}",
                url = page.originalUrl,
                isSpeedDial = false,
                isLoading = false,
                progress = 100,
                isSecure = page.originalUrl.startsWith("https://"),
                isFastCacheActive = true,
                isSyncingOffline = false,
                lastSyncedAt = site.lastSyncedAt,
                lastActiveAt = now,
                isHibernated = false
            )
        }
        session.loadUri(page.fileUri)
        enforceActiveSessionBudget(active.id)
    }

    fun openSiteLive(rawUrl: String) {
        val active = _uiState.value.activeTab ?: return
        val destination = SafeSearchEnforcer.buildOmniboxDestination(
            rawInput = rawUrl,
            engine = preferences.value.searchEngine
        )
        val check = ProxyAndSafetyDetector.evaluateUrl(destination, syncedCompanionDomains)
        if (check.isBlocked) {
            closeProxyTabSilently(active.id, check.category ?: BlockCategory.HIDDEN_PROXY)
            return
        }
        _offlinePagesSheetState.value = null
        val session = ensureSession(active)
        val now = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                omniboxInput = destination,
                isOmniboxFocused = false
            )
        }
        updateTab(active.id) {
            it.copy(
                url = destination,
                isSpeedDial = false,
                isLoading = true,
                progress = 15,
                isFastCacheActive = false,
                lastActiveAt = now,
                isHibernated = false
            )
        }
        session.loadUri(destination)
        enforceActiveSessionBudget(active.id)
    }

    fun openWebApp(rawUrl: String, title: String? = null, fromHomeShortcut: Boolean = false) {
        val destination = SafeSearchEnforcer.buildOmniboxDestination(
            rawInput = rawUrl,
            engine = preferences.value.searchEngine
        )
        val check = ProxyAndSafetyDetector.evaluateUrl(destination, syncedCompanionDomains)
        if (check.isBlocked) {
            _toastEvents.tryEmit("Restricted or unsafe site blocked")
            return
        }

        val targetTab = if (fromHomeShortcut) {
            val existing = _uiState.value.tabs.firstOrNull {
                it.url.equals(destination, ignoreCase = true)
            }
            if (existing != null) {
                selectTab(existing.id)
                existing
            } else {
                val id = createTab(isIncognito = false, initialUrl = null, select = true)
                _uiState.value.tabs.first { it.id == id }
            }
        } else {
            _uiState.value.activeTab ?: return
        }

        val now = System.currentTimeMillis()
        updateTab(targetTab.id) {
            it.copy(
                title = title?.takeIf { t -> t.isNotBlank() } ?: it.title,
                url = destination,
                isSpeedDial = false,
                isAppMode = true,
                lastActiveAt = now,
                isHibernated = false
            )
        }
        _uiState.update {
            it.copy(
                omniboxInput = destination,
                isOmniboxFocused = false,
                isImmersiveMode = true
            )
        }

        val session = ensureSession(targetTab)
        enforceActiveSessionBudget(targetTab.id)

        viewModelScope.launch {
            val cached = offlineManager.getCachedSite(destination)
            val localFileUri = cached?.let { offlineManager.resolveLocalFileUri(it) }
            if (cached != null && localFileUri != null) {
                updateTab(targetTab.id) {
                    it.copy(
                        title = cached.title,
                        isLoading = false,
                        progress = 100,
                        isSecure = destination.startsWith("https://"),
                        isFastCacheActive = true,
                        lastSyncedAt = cached.lastSyncedAt,
                        isAppMode = true
                    )
                }
                session.loadUri(localFileUri)
                repository.addHistory(cached.title, destination)
                offlineManager.recordVisitOnly(destination, cached.title)
            } else {
                updateTab(targetTab.id) {
                    it.copy(isLoading = true, progress = 12, isFastCacheActive = false, isAppMode = true)
                }
                session.loadUri(destination)
            }
        }
    }

    fun exitAppMode() {
        val active = _uiState.value.activeTab
        if (active != null) {
            updateTab(active.id) { it.copy(isAppMode = false) }
        }
        _uiState.update { it.copy(isImmersiveMode = false) }
    }

    fun pinSiteToHomeScreen(title: String, url: String) {
        val check = ProxyAndSafetyDetector.evaluateUrl(url, syncedCompanionDomains)
        if (check.isBlocked) {
            _toastEvents.tryEmit("Restricted or unsafe site cannot be pinned")
            return
        }
        WebAppShortcutHelper.pinSiteShortcut(appContext, title, url)
            .onSuccess { msg -> _toastEvents.tryEmit(msg) }
            .onFailure { err -> _toastEvents.tryEmit(err.message ?: "Unable to pin shortcut") }
    }

    fun syncAllOfflineSites() {
        if (_offlineBundleProgress.value.isRunning) return
        offlineBundleJob?.cancel()
        offlineBundleJob = viewModelScope.launch {
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = true,
                stage = "Syncing saved offline bundles…",
                percent = 10,
                targetLabel = "Saved Sites"
            )
            _toastEvents.tryEmit("Syncing saved sites...")
            val (count, protectedSkipped) = offlineManager.syncAllSavedSites(
                extraBlockedDomains = syncedCompanionDomains,
                includeFullAssets = preferences.value.offlineFullBundle,
                authedFetcher = { url -> GeckoEngineProvider.fetchSameOriginHtmlWithSession(url) },
                authedAssetFetcher = { url -> GeckoEngineProvider.fetchSameOriginBytesWithSession(url) },
                onSiteProgress = { idx, total, site, snap ->
                    val overallPct = (((idx * 100) + snap.percent) / total.coerceAtLeast(1)).coerceIn(5, 99)
                    _offlineBundleProgress.value = OfflineBundleProgress(
                        isRunning = true,
                        stage = "(${idx + 1}/$total) ${site.title}: ${snap.stage}",
                        percent = overallPct,
                        targetLabel = site.title,
                        pagesDone = snap.pagesDone,
                        pagesTotal = snap.pagesTotal,
                        assetsDone = snap.assetsDone,
                        totalBytes = snap.totalBytes
                    )
                }
            )
            val msg = when {
                count > 0 && protectedSkipped > 0 ->
                    "Synced $count site(s) • kept $protectedSkipped signed-in copy(s)"
                count > 0 ->
                    "Synced $count offline site bundle(s)"
                protectedSkipped > 0 ->
                    "Kept $protectedSkipped signed-in copy(s) — open & tap Save to refresh"
                else ->
                    "No sites synced (check network)"
            }
            _offlineBundleProgress.value = OfflineBundleProgress(
                isRunning = false,
                stage = "",
                percent = if (count > 0) 100 else 0,
                lastResultMessage = msg,
                isError = count == 0 && protectedSkipped == 0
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
        val active = _uiState.value.activeTab
        val matchesActiveLive = active != null &&
            !active.isFastCacheActive &&
            !active.isSpeedDial &&
            offlineManager.normalizeUrl(active.url).equals(offlineManager.normalizeUrl(destination), ignoreCase = true)

        _offlineBundleProgress.value = OfflineBundleProgress(
            isRunning = true,
            stage = if (matchesActiveLive) "Capturing open signed-in page…" else "Preparing multi-page bundle…",
            percent = 5,
            targetLabel = destination
        )

        offlineBundleJob?.cancel()
        offlineBundleJob = viewModelScope.launch {
            val liveCapture = if (matchesActiveLive && active != null) {
                GeckoEngineProvider.captureLivePageDom(active.url)
            } else {
                null
            }
            val res = offlineManager.downloadAndCacheSite(
                rawUrl = destination,
                titleHint = if (matchesActiveLive) active?.title else null,
                desktopMode = preferences.value.desktopModeByDefault,
                pinOffline = true,
                extraBlockedDomains = syncedCompanionDomains,
                includeFullAssets = fullBundle,
                liveInitialCapture = liveCapture,
                authedFetcher = { url -> GeckoEngineProvider.fetchSameOriginHtmlWithSession(url) },
                authedAssetFetcher = { url -> GeckoEngineProvider.fetchSameOriginBytesWithSession(url) },
                onProgress = { snap ->
                    _offlineBundleProgress.value = OfflineBundleProgress(
                        isRunning = true,
                        stage = snap.stage,
                        percent = snap.percent,
                        targetLabel = destination,
                        pagesDone = snap.pagesDone,
                        pagesTotal = snap.pagesTotal,
                        assetsDone = snap.assetsDone,
                        totalBytes = snap.totalBytes
                    )
                }
            )
            res.onSuccess { outcome ->
                val sizeLabel = OfflineSiteManager.formatBytes(outcome.entity.sizeBytes)
                val authSuffix = if (outcome.isAuthenticatedSnapshot) " • signed-in" else ""
                val summary = "Ready offline: ${outcome.entity.title} (${outcome.pageCount} page(s), ${outcome.bundledAssetCount} assets, $sizeLabel$authSuffix)"
                if (outcome.isAuthenticatedSnapshot) {
                    repository.recordSignedInSite(outcome.entity.normalizedUrl, outcome.entity.title)
                }
                _offlineBundleProgress.value = OfflineBundleProgress(
                    isRunning = false,
                    percent = 100,
                    lastResultMessage = summary,
                    isError = false,
                    pagesDone = outcome.pageCount,
                    pagesTotal = outcome.pageCount,
                    assetsDone = outcome.bundledAssetCount,
                    totalBytes = outcome.entity.sizeBytes
                )
                _toastEvents.tryEmit(summary)
                if (accountState.value.user != null) {
                    syncCloudDataNow(silent = true)
                }
            }.onFailure { err ->
                val msg = if (err.message == "SESSION_EXPIRED") {
                    "Session expired — open the site, sign in, and tap Save."
                } else {
                    "Download failed: ${err.message ?: "network error"}"
                }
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
        offlineBundleJob?.cancel()
        offlineBundleJob = viewModelScope.launch {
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
                    includeFullAssets = fullBundle,
                    authedFetcher = { reqUrl -> GeckoEngineProvider.fetchSameOriginHtmlWithSession(reqUrl) },
                    authedAssetFetcher = { reqUrl -> GeckoEngineProvider.fetchSameOriginBytesWithSession(reqUrl) },
                    onProgress = { snap ->
                        val overallPct = (((index * 100) + snap.percent) / targets.size).coerceIn(5, 99)
                        _offlineBundleProgress.value = OfflineBundleProgress(
                            isRunning = true,
                            stage = "(${index + 1}/${targets.size}) $title: ${snap.stage}",
                            percent = overallPct,
                            targetLabel = title,
                            pagesDone = snap.pagesDone,
                            pagesTotal = snap.pagesTotal,
                            assetsDone = snap.assetsDone,
                            totalBytes = snap.totalBytes
                        )
                    }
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
            refreshStorageBreakdown()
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

    fun refreshStorageBreakdown() {
        viewModelScope.launch {
            val savedCount = offlineSites.value.count { it.localHtmlPath.isNotBlank() && it.sizeBytes > 0L }
            _storageBreakdown.value = offlineManager.computeStorageBreakdown(savedCount)
        }
    }

    fun clearWebCacheOnly() {
        viewModelScope.launch {
            val freedDirs = offlineManager.clearWebCacheDirectories()
            runCatching {
                runtime.storageController.clearData(StorageController.ClearFlags.ALL_CACHES).accept(
                    {
                        refreshStorageBreakdown()
                        _toastEvents.tryEmit("Cleared web cache (${OfflineSiteManager.formatBytes(freedDirs)} freed)")
                    },
                    {
                        refreshStorageBreakdown()
                        _toastEvents.tryEmit("Cleared app cache (${OfflineSiteManager.formatBytes(freedDirs)})")
                    }
                )
            }.onFailure {
                refreshStorageBreakdown()
                _toastEvents.tryEmit("Cleared web cache")
            }
        }
    }

    fun deleteOfflineSite(site: OfflineSiteEntity) {
        viewModelScope.launch {
            offlineManager.deleteOfflineSite(site)
            refreshStorageBreakdown()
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
        updateTab(tabId) { it.copy(lastActiveAt = System.currentTimeMillis(), isHibernated = false) }
        val session = ensureSession(tab)
        enforceActiveSessionBudget(tabId)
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

    fun updateSpeedDialShortcut(id: Long, title: String, rawUrl: String) {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return
        val normalized = SafeSearchEnforcer.buildOmniboxDestination(
            rawInput = clean,
            engine = preferences.value.searchEngine
        )
        val check = ProxyAndSafetyDetector.evaluateUrl(normalized, syncedCompanionDomains)
        if (check.isBlocked) {
            _toastEvents.tryEmit("Restricted or unsafe site cannot be saved")
            return
        }
        val resolvedTitle = title.trim().ifBlank {
            runCatching { Uri.parse(normalized).host?.removePrefix("www.") }.getOrNull() ?: clean
        }
        viewModelScope.launch {
            repository.updateBookmark(id, resolvedTitle, normalized)
            _toastEvents.tryEmit("Updated $resolvedTitle")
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

    fun exportBookmarksToUri(uri: Uri) {
        val current = bookmarks.value
        if (current.isEmpty()) {
            _toastEvents.tryEmit("No bookmarks to export")
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val html = BookmarksHtmlCodec.exportToNetscapeHtml(current)
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(html.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Unable to open output file")
                    current.size
                }
            }
            res.onSuccess { count ->
                _toastEvents.tryEmit("Exported $count bookmark(s) to HTML")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.message ?: "Export failed")
            }
        }
    }

    fun importBookmarksFromUri(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val html = appContext.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        if (bytes.size > 2 * 1024 * 1024) error("Bookmarks file exceeds 2 MB limit")
                        String(bytes, Charsets.UTF_8)
                    } ?: error("Unable to read selected file")
                    val parsed = BookmarksHtmlCodec.parseNetscapeHtml(html)
                    var imported = 0
                    var blocked = 0
                    for (entry in parsed) {
                        val check = ProxyAndSafetyDetector.evaluateUrl(entry.url, syncedCompanionDomains)
                        if (check.isBlocked) {
                            blocked++
                            continue
                        }
                        repository.insertBookmarkIfMissing(
                            title = entry.title,
                            url = entry.url,
                            isSpeedDial = false
                        )
                        imported++
                    }
                    imported to blocked
                }
            }
            res.onSuccess { (imported, blocked) ->
                val msg = when {
                    imported == 0 && blocked > 0 -> "Skipped $blocked unsafe bookmark(s)"
                    imported == 0 -> "No valid bookmarks found in file"
                    blocked > 0 -> "Imported $imported bookmark(s) • skipped $blocked unsafe"
                    else -> "Imported $imported bookmark(s)"
                }
                _toastEvents.tryEmit(msg)
            }.onFailure { err ->
                _toastEvents.tryEmit(err.message ?: "Import failed")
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
        val guessedName = runCatching { Uri.parse(url).lastPathSegment?.substringAfterLast('/') }.getOrNull().orEmpty()
        if (isEligibleForSafeApkGate(url, guessedName, mimeTypeHint.orEmpty())) {
            routeCandidateApkThroughGate(
                url = url,
                fileName = guessedName.ifBlank { "candidate.apk" },
                initialStream = null,
                pageReferer = activeUrl
            )
            return
        }
        downloader.downloadUrl(
            url = url,
            mimeTypeHint = mimeTypeHint,
            pageReferer = activeUrl,
            extraBlockedDomains = syncedCompanionDomains,
            onBlocked = {
                viewModelScope.launch { repository.incrementBlockedThreatCount() }
            },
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

    fun cancelDownload(id: Long) {
        downloader.cancelDownload(id)
        _toastEvents.tryEmit("Cancelling download…")
    }

    fun retryDownload(download: DownloadEntity) {
        downloader.retryDownload(
            download = download,
            extraBlockedDomains = syncedCompanionDomains,
            onBlocked = {
                viewModelScope.launch { repository.incrementBlockedThreatCount() }
            },
            onStarted = { fileName ->
                _toastEvents.tryEmit("Retrying $fileName…")
            },
            onCompleted = { fileName, success, err ->
                _toastEvents.tryEmit(
                    if (success) "Downloaded: $fileName" else (err ?: "Download failed: $fileName")
                )
            }
        )
    }

    fun deleteDownload(id: Long) {
        downloader.cancelDownload(id)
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

    fun setSpeedProfile(profile: SpeedProfile) {
        GeckoEngineProvider.updateTrackerBlocking(profile != SpeedProfile.FULL)
        viewModelScope.launch { repository.setSpeedProfile(profile) }
        val note = when (profile) {
            SpeedProfile.ULTRA_LITE -> "Ultra-Lite active (web font saving applies on next restart)"
            SpeedProfile.BALANCED -> "Balanced mode active: trackers & autoplay blocked"
            SpeedProfile.FULL -> "Full Quality active (safety shields remain locked)"
        }
        _toastEvents.tryEmit(note)
    }

    fun setBlockAutoplay(enabled: Boolean) {
        viewModelScope.launch { repository.setBlockAutoplay(enabled) }
    }

    fun setOpenSavedSitesAsApp(enabled: Boolean) {
        viewModelScope.launch { repository.setOpenSavedSitesAsApp(enabled) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        hasLoadedPreferences = true
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setBottomAddressBar(enabled: Boolean) {
        hasLoadedPreferences = true
        viewModelScope.launch { repository.setBottomAddressBar(enabled) }
    }

    fun setDarkWebPages(enabled: Boolean) {
        hasLoadedPreferences = true
        viewModelScope.launch { repository.setDarkWebPages(enabled) }
    }

    fun syncDarkWebMode(isDarkThemeActive: Boolean) {
        val effectiveDarkWeb = preferences.value.darkWebPages && isDarkThemeActive
        GeckoEngineProvider.updateDarkWebPages(effectiveDarkWeb)
    }

    fun setLockIncognitoTabs(enabled: Boolean) {
        hasLoadedPreferences = true
        if (enabled) {
            _isIncognitoUnlocked.value = true
        } else {
            _isIncognitoUnlocked.value = false
        }
        viewModelScope.launch { repository.setLockIncognitoTabs(enabled) }
    }

    fun unlockIncognitoSession() {
        _isIncognitoUnlocked.value = true
    }

    fun lockIncognitoSession() {
        if (preferences.value.lockIncognitoTabs) {
            _isIncognitoUnlocked.value = false
        }
    }

    fun syncSiteTextZooms(zooms: Map<String, Int>) {
        GeckoEngineProvider.updateSiteZooms(zooms)
    }

    fun setSiteTextZoom(host: String, zoomPercent: Int) {
        val cleanHost = host.trim().lowercase(java.util.Locale.US).removePrefix("www.")
        if (cleanHost.isBlank()) return
        val clamped = zoomPercent.coerceIn(80, 150)
        viewModelScope.launch { repository.setSiteTextZoom(cleanHost, clamped) }
        GeckoEngineProvider.applyActivePageZoom(clamped)
    }

    fun addCustomBlocklistDomain(raw: String) {
        viewModelScope.launch {
            val normalized = repository.addCustomBlocklistDomain(raw)
            if (normalized == null) {
                _toastEvents.tryEmit("Enter a valid domain like example.com")
                return@launch
            }
            _toastEvents.tryEmit("Blocked $normalized")
            val active = _uiState.value.activeTab
            if (active != null && !active.isSpeedDial && active.url.isNotBlank()) {
                val activeHost = runCatching { Uri.parse(active.url).host }.getOrNull().orEmpty()
                if (ProxyAndSafetyDetector.hostMatchesRule(activeHost, setOf(normalized))) {
                    closeProxyTabSilently(active.id, BlockCategory.CUSTOM_RULE)
                }
            }
        }
    }

    fun removeCustomBlocklistDomain(domain: String) {
        viewModelScope.launch {
            repository.removeCustomBlocklistDomain(domain)
            _toastEvents.tryEmit("Removed $domain from blocklist")
        }
    }

    fun addCustomAllowlistDomain(raw: String) {
        viewModelScope.launch {
            val normalized = repository.addCustomAllowlistDomain(raw)
            if (normalized == null) {
                _toastEvents.tryEmit("Enter a valid domain like example.com")
            } else {
                _toastEvents.tryEmit("Allowlisted $normalized")
            }
        }
    }

    fun removeCustomAllowlistDomain(domain: String) {
        viewModelScope.launch {
            repository.removeCustomAllowlistDomain(domain)
            _toastEvents.tryEmit("Removed $domain from allowlist")
        }
    }

    fun setAntiTamperPin(pin: String): Boolean {
        if (!AntiTamperGuard.isValidNewPin(pin)) {
            _toastEvents.tryEmit("PIN must be 4–12 digits")
            return false
        }
        val hashed = AntiTamperGuard.hashPin(pin)
        viewModelScope.launch {
            repository.setAntiTamperPinHash(hashed)
            _toastEvents.tryEmit("Anti-tamper PIN saved")
        }
        return true
    }

    fun verifyAntiTamperPinWithLockout(pin: String): PinVerificationResult {
        val prefs = preferences.value
        val now = System.currentTimeMillis()
        val remaining = AntiTamperGuard.remainingPinLockoutMillis(prefs.pinLockedUntilMillis, now)
        if (remaining > 0L) {
            return PinVerificationResult.LockedOut(prefs.pinLockedUntilMillis)
        }
        val stored = prefs.antiTamperPinHash
        if (stored.isNotBlank() && AntiTamperGuard.verifyPin(pin, stored)) {
            if (prefs.failedPinAttempts > 0 || prefs.pinLockedUntilMillis > 0L) {
                viewModelScope.launch {
                    repository.recordPinLockoutState(failedAttempts = 0, lockedUntilMillis = 0L)
                }
            }
            return PinVerificationResult.Success
        }
        val nextAttempts = prefs.failedPinAttempts + 1
        val lockoutDuration = AntiTamperGuard.computePinLockoutDurationMillis(nextAttempts)
        val lockedUntil = if (lockoutDuration > 0L) now + lockoutDuration else 0L
        viewModelScope.launch {
            repository.recordPinLockoutState(failedAttempts = nextAttempts, lockedUntilMillis = lockedUntil)
        }
        return PinVerificationResult.Failed(attempts = nextAttempts, lockedUntilMillis = lockedUntil)
    }

    fun removeAntiTamperPin() {
        viewModelScope.launch {
            repository.setAntiTamperPinHash("")
            _toastEvents.tryEmit("Anti-tamper PIN removed")
        }
    }

    fun addSafeApkAllowlistDomain(raw: String) {
        viewModelScope.launch {
            val normalized = repository.addSafeApkAllowlistDomain(raw)
            if (normalized == null) {
                _toastEvents.tryEmit("Enter a valid domain like github.com")
            } else if (ProxyAndSafetyDetector.isHardBlockedInstallerSource("https://$normalized/")) {
                repository.removeSafeApkAllowlistDomain(normalized)
                _toastEvents.tryEmit("Mirror stores & browser sites cannot be allowlisted")
            } else {
                _toastEvents.tryEmit("Added $normalized to Safe APK sources")
            }
        }
    }

    fun removeSafeApkAllowlistDomain(domain: String) {
        viewModelScope.launch {
            repository.removeSafeApkAllowlistDomain(domain)
            _toastEvents.tryEmit("Removed $domain from Safe APK sources")
        }
    }

    fun setApkCooldownMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.setApkCooldownMinutes(minutes)
            _toastEvents.tryEmit(
                if (minutes <= 0) "Cooling-off timer turned off"
                else "Safe APK cooling-off set to ${minutes}m"
            )
        }
    }

    fun refreshDeviceProtectionStatus() {
        val prefs = preferences.value
        PrivateDnsWatchdog.loadStats(appContext)
        PrivateDnsWatchdog.syncPeriodicWatchdogJob(appContext, prefs.privateDnsAutoRestoreEnabled)
        if (prefs.privateDnsAutoRestoreEnabled) {
            PrivateDnsWatchdog.checkAndRestoreIfNeeded(appContext)
        }
        _deviceProtectionStatus.value = DevicePolicyHelper.readStatus(
            appContext,
            prefs.strictDnsProvider
        )
    }

    fun setStrictDnsProvider(provider: StrictDnsProvider) {
        viewModelScope.launch {
            repository.setStrictDnsProvider(provider)
            if (SakeAuraDnsVpnService.isRunning.value) {
                SakeAuraDnsVpnService.start(appContext, provider)
            }
            val msg = DevicePolicyHelper.enforceStrictPoliciesIfPermitted(appContext, provider)
            refreshDeviceProtectionStatus()
            _toastEvents.tryEmit(msg ?: "DNS filter set to ${provider.displayName}")
        }
    }

    fun setDnsVpnAutoStartEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDnsVpnAutoStartEnabled(enabled)
            _toastEvents.tryEmit(
                if (enabled) "DNS shield will auto-start on boot"
                else "DNS shield auto-start disabled"
            )
        }
    }

    fun setPrivateDnsAutoRestoreEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setPrivateDnsAutoRestoreEnabled(enabled)
            PrivateDnsWatchdog.syncPeriodicWatchdogJob(appContext, enabled)
            if (enabled) {
                val repaired = PrivateDnsWatchdog.checkAndRestoreIfNeeded(appContext)
                refreshDeviceProtectionStatus()
                _toastEvents.tryEmit(
                    if (repaired) "Private DNS auto-restore enabled & restored now"
                    else "Silent Private DNS auto-restore enabled"
                )
            } else {
                _toastEvents.tryEmit("Silent Private DNS auto-restore paused")
            }
        }
    }

    fun clearDnsBlockedLogs() {
        SakeAuraDnsVpnService.clearBlockedLogs()
        viewModelScope.launch {
            repository.clearDnsBlockedLogs()
            _toastEvents.tryEmit("DNS blocked log cleared")
        }
    }

    fun clearApkScanLogs() {
        viewModelScope.launch {
            repository.clearApkScanLogs()
            _toastEvents.tryEmit("APK scan history cleared")
        }
    }

    fun onDnsVpnConsentResult(granted: Boolean) {
        if (granted) {
            viewModelScope.launch { repository.setDnsVpnAutoStartEnabled(true) }
            SakeAuraDnsVpnService.start(appContext, preferences.value.strictDnsProvider)
            _toastEvents.tryEmit("Device-wide DNS shield started (auto-starts on boot)")
        } else {
            _toastEvents.tryEmit("VPN permission denied — DNS shield not started")
        }
        refreshDeviceProtectionStatus()
    }

    fun stopDnsVpn() {
        viewModelScope.launch { repository.setDnsVpnAutoStartEnabled(false) }
        SakeAuraDnsVpnService.stop(appContext)
        _toastEvents.tryEmit("Device-wide DNS shield stopped")
        refreshDeviceProtectionStatus()
    }

    fun applyStrictDevicePolicies() {
        val result = DevicePolicyHelper.enforceStrictPoliciesIfPermitted(
            appContext,
            preferences.value.strictDnsProvider
        )
        refreshDeviceProtectionStatus()
        _toastEvents.tryEmit(
            result ?: "Grant Device Owner or WRITE_SECURE_SETTINGS via ADB for OS-level locks"
        )
    }

    private fun isEligibleForSafeApkGate(
        url: String,
        fileName: String = "",
        contentType: String = ""
    ): Boolean {
        if (ProxyAndSafetyDetector.isHardBlockedInstallerSource(url, fileName)) return false
        if (!ProxyAndSafetyDetector.isStandaloneApkUrl(url, fileName, contentType)) return false
        val host = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
        val prefs = preferences.value
        return prefs.isAntiTamperPinEnabled ||
            ProxyAndSafetyDetector.hostMatchesRule(host, prefs.safeApkAllowlistDomains)
    }

    fun routeCandidateApkThroughGate(
        url: String,
        fileName: String,
        initialStream: java.io.InputStream?,
        pageReferer: String?
    ) {
        val cleanName = fileName.ifBlank { "candidate.apk" }
        _pendingApkGate.value = PendingApkGateState.Inspecting(cleanName, url)
        viewModelScope.launch {
            when (val result = SafeApkQuarantineManager.downloadAndInspectApk(
                context = appContext,
                url = url,
                displayName = cleanName,
                initialStream = initialStream,
                pageReferer = pageReferer
            )) {
                is ApkInspectionResult.Safe -> {
                    repository.appendApkScanLog(
                        ApkScanLogEntry(
                            fileName = result.fileName,
                            packageName = result.packageName,
                            appLabel = result.appLabel,
                            outcome = ApkScanOutcome.SAFE_PASSED,
                            reason = "Passed manifest & package checks",
                            sha256Short = result.sha256Short,
                            timestampMillis = System.currentTimeMillis()
                        )
                    )
                    _pendingApkGate.value = PendingApkGateState.SafeReady(
                        safe = result,
                        detectedAtMillis = System.currentTimeMillis()
                    )
                }
                is ApkInspectionResult.Rejected -> {
                    repository.incrementBlockedThreatCount()
                    repository.appendApkScanLog(
                        ApkScanLogEntry(
                            fileName = result.fileName,
                            packageName = result.packageName.orEmpty(),
                            appLabel = "",
                            outcome = ApkScanOutcome.REJECTED_DELETED,
                            reason = result.reason,
                            sha256Short = "",
                            timestampMillis = System.currentTimeMillis()
                        )
                    )
                    _pendingApkGate.value = PendingApkGateState.Rejected(result)
                }
            }
        }
    }

    fun approveAndReleasePendingApk() {
        val current = _pendingApkGate.value as? PendingApkGateState.SafeReady ?: return
        _pendingApkGate.value = null
        viewModelScope.launch {
            SafeApkQuarantineManager.releaseVerifiedApkToDownloadsAndPrompt(appContext, current.safe)
                .onSuccess { releasedName ->
                    repository.appendApkScanLog(
                        ApkScanLogEntry(
                            fileName = current.safe.fileName,
                            packageName = current.safe.packageName,
                            appLabel = current.safe.appLabel,
                            outcome = ApkScanOutcome.RELEASED_INSTALL,
                            reason = "Approved & released for install",
                            sha256Short = current.safe.sha256Short,
                            timestampMillis = System.currentTimeMillis()
                        )
                    )
                    _toastEvents.tryEmit("Verified APK ready to install: $releasedName")
                }
                .onFailure { err ->
                    _toastEvents.tryEmit(err.message ?: "Unable to release verified APK")
                }
        }
    }

    fun dismissPendingApkGate() {
        val current = _pendingApkGate.value
        if (current is PendingApkGateState.SafeReady) {
            ApkSafetyInspector.safeDelete(java.io.File(current.safe.filePath))
        }
        _pendingApkGate.value = null
    }

    fun markActiveSiteAsSignedIn() {
        val active = _uiState.value.activeTab ?: return
        if (active.isSpeedDial || active.isIncognito || active.url.isBlank()) return
        viewModelScope.launch {
            repository.recordSignedInSite(active.url, active.title)
            _toastEvents.tryEmit("Added to Signed-In Sites")
        }
    }

    fun removeSignedInSite(host: String) {
        viewModelScope.launch {
            repository.removeSignedInSite(host)
        }
    }

    fun saveSignedInSiteOffline(url: String) {
        val active = _uiState.value.activeTab
        val activeHost = active?.let { runCatching { Uri.parse(it.url).host }.getOrNull()?.lowercase()?.removePrefix("www.") }
        val targetHost = runCatching { Uri.parse(url).host }.getOrNull()?.lowercase()?.removePrefix("www.")
        if (active != null && !active.isSpeedDial && !active.isFastCacheActive &&
            !activeHost.isNullOrBlank() && activeHost == targetHost
        ) {
            downloadOrSyncActiveSite()
        } else {
            downloadFullPageFromSettings(url)
        }
    }

    fun saveActivePageAsPdf() {
        val active = _uiState.value.activeTab ?: return
        if (active.isSpeedDial || active.url.isBlank()) {
            _toastEvents.tryEmit("Open a web page first to save as PDF")
            return
        }
        val session = sessions[active.id]
        if (session == null) {
            _toastEvents.tryEmit("Page is still loading — try again in a moment")
            return
        }
        _toastEvents.tryEmit("Exporting page as PDF…")
        runCatching {
            session.saveAsPdf().accept(
                { pdfStream ->
                    if (pdfStream == null) {
                        _toastEvents.tryEmit("Unable to generate PDF for this page")
                        return@accept
                    }
                    downloader.saveGeneratedPdfStream(
                        titleHint = active.title,
                        sourceUrl = active.url,
                        pdfStream = pdfStream,
                        onStarted = { _ -> },
                        onCompleted = { fileName, success, err ->
                            _toastEvents.tryEmit(
                                if (success) "Saved PDF: $fileName"
                                else (err ?: "PDF export failed")
                            )
                        }
                    )
                },
                { err ->
                    _toastEvents.tryEmit(err?.message ?: "Unable to export PDF")
                }
            )
        }.onFailure { err ->
            _toastEvents.tryEmit(err.message ?: "PDF export is unavailable on this page")
        }
    }

    fun setReaderFontScale(scale: Float) {
        viewModelScope.launch { repository.setReaderFontScale(scale) }
    }

    fun setReaderTheme(theme: ReaderTheme) {
        viewModelScope.launch { repository.setReaderTheme(theme) }
    }

    fun openReaderMode() {
        val active = _uiState.value.activeTab ?: return
        if (active.isSpeedDial || active.url.isBlank()) return
        val targetUrl = active.url
        val titleHint = active.title
        _readerModeState.value = ReaderModeState.Loading(targetUrl, titleHint)
        viewModelScope.launch {
            val check = ProxyAndSafetyDetector.evaluateUrl(targetUrl, syncedCompanionDomains)
            if (check.isBlocked) {
                _readerModeState.value = ReaderModeState.Idle
                closeProxyTabSilently(active.id, check.category ?: BlockCategory.HIDDEN_PROXY)
                return@launch
            }
            val cachedLocalPath = offlineSites.value.firstOrNull {
                it.normalizedUrl.equals(targetUrl, ignoreCase = true) && it.localHtmlPath.isNotBlank()
            }?.localHtmlPath
            val result = ReaderModeExtractor.loadArticle(
                url = targetUrl,
                titleHint = titleHint,
                localHtmlPath = cachedLocalPath
            )
            _readerModeState.value = result.fold(
                onSuccess = { ReaderModeState.Ready(it) },
                onFailure = { ReaderModeState.Error(targetUrl, it.message ?: "Unable to extract article.") }
            )
        }
    }

    fun closeReaderMode() {
        _readerModeState.value = ReaderModeState.Idle
    }

    fun clearBrowsingData() {
        viewModelScope.launch {
            repository.clearHistory()
            offlineManager.clearWebCacheDirectories()
            runCatching {
                val flags = StorageController.ClearFlags.COOKIES or
                    StorageController.ClearFlags.ALL_CACHES or
                    StorageController.ClearFlags.DOM_STORAGES
                runtime.storageController.clearData(flags).accept(
                    {
                        refreshStorageBreakdown()
                        _toastEvents.tryEmit("Cleared history, cache & cookies")
                    },
                    {
                        refreshStorageBreakdown()
                        _toastEvents.tryEmit("History cleared (cache reset skipped)")
                    }
                )
            }.onFailure {
                refreshStorageBreakdown()
                _toastEvents.tryEmit("Browsing history cleared")
            }
        }
    }

    fun onMemoryPressure(severe: Boolean) {
        val keepId = _uiState.value.activeTabId
        val maxKeep = if (severe) 1 else MAX_ACTIVE_SESSIONS
        hibernateExcessSessions(keepVisibleId = keepId, maxLive = maxKeep)
    }

    fun freeMemoryNow() {
        val keepId = _uiState.value.activeTabId
        val paused = hibernateExcessSessions(keepVisibleId = keepId, maxLive = 1)
        _toastEvents.tryEmit(
            if (paused > 0) "Freed memory • paused $paused background tab(s)"
            else "Memory is already clean"
        )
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

    fun onContentPermissionDecision(allow: Boolean, rememberChoice: Boolean = false) {
        val pending = _contentPermissionRequest.value ?: return
        _contentPermissionRequest.value = null
        pending.result.complete(
            if (allow) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
            else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
        )
        if (rememberChoice && !pending.isIncognito && pending.host.isNotBlank()) {
            viewModelScope.launch {
                repository.setSitePermission(pending.host, pending.permKey, allow)
            }
        }
    }

    fun setRememberedSitePermission(host: String, permKey: String, allow: Boolean) {
        viewModelScope.launch {
            repository.setSitePermission(host, permKey, allow)
            val label = BrowserRepository.permissionDisplayLabel(permKey)
            val action = if (allow) "Allowed" else "Blocked"
            _toastEvents.tryEmit("$action $label for $host")
        }
    }

    fun clearRememberedSitePermission(host: String, permKey: String) {
        viewModelScope.launch {
            repository.removeSitePermission(host, permKey)
            val label = BrowserRepository.permissionDisplayLabel(permKey)
            _toastEvents.tryEmit("Reset $label permission for $host")
        }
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
            BlockCategory.APP_INSTALLER_BYPASS -> "App / browser installer blocked & tab closed"
            BlockCategory.ADULT_CONTENT, BlockCategory.GAMBLING -> "Restricted site blocked & tab closed"
            BlockCategory.CUSTOM_RULE -> "Custom blocklist domain blocked & tab closed"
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
                val guessedName = runCatching { Uri.parse(request.uri).lastPathSegment?.substringAfterLast('/') }
                    .getOrNull().orEmpty()
                if (isEligibleForSafeApkGate(request.uri, guessedName)) {
                    routeCandidateApkThroughGate(
                        url = request.uri,
                        fileName = guessedName.ifBlank { "candidate.apk" },
                        initialStream = null,
                        pageReferer = _uiState.value.tabs.firstOrNull { it.id == tab.id }?.url
                    )
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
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
                    // Keep the real https:// URL in omnibox when browsing local offline bundle pages
                    if (offlineManager.isOfflineBundleFileUri(safeUrl)) {
                        val mappedUrl = offlineManager.resolveOriginalUrlForLocalFileUri(safeUrl)
                        if (!mappedUrl.isNullOrBlank()) {
                            updateTab(tab.id) { it.copy(url = mappedUrl, isSpeedDial = false, isFastCacheActive = true) }
                            if (_uiState.value.activeTabId == tab.id && !_uiState.value.isOmniboxFocused) {
                                _uiState.update { it.copy(omniboxInput = mappedUrl) }
                            }
                        }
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
                if (!latest.isIncognito) {
                    persistOpenTabsNow()
                }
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
                            includeFullAssets = preferences.value.offlineFullBundle,
                            authedFetcher = { reqUrl -> GeckoEngineProvider.fetchSameOriginHtmlWithSession(reqUrl) },
                            authedAssetFetcher = { reqUrl -> GeckoEngineProvider.fetchSameOriginBytesWithSession(reqUrl) }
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

            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState
            ) {
                val serialized = runCatching { sessionState.toString() }.getOrNull() ?: return
                if (serialized.length <= maxSavedSessionStateChars) {
                    updateTab(tab.id) { it.copy(savedSessionState = serialized) }
                }
            }
        }

        session.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                val existing = _uiState.value.tabs.firstOrNull { it.id == tab.id } ?: return
                // Only update UI state when crossing the top threshold to avoid scroll-frame recompositions.
                val wasAtTop = existing.scrollY <= 2
                val isAtTop = scrollY <= 2
                if (wasAtTop != isAtTop) {
                    updateTab(tab.id) { it.copy(scrollY = scrollY.coerceAtLeast(0)) }
                }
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
                val respUrl = response.uri
                val contentType = response.headers["content-type"]
                    ?: response.headers["Content-Type"]
                    ?: ""
                val disposition = response.headers["content-disposition"]
                    ?: response.headers["Content-Disposition"]
                    ?: ""
                val fileName = disposition
                    .substringAfter("filename=", "")
                    .substringBefore(';')
                    .trim('"', ' ')
                    .ifBlank {
                        runCatching { Uri.parse(respUrl).lastPathSegment?.substringAfterLast('/') }.getOrNull().orEmpty()
                    }
                if (isEligibleForSafeApkGate(respUrl, fileName, contentType)) {
                    routeCandidateApkThroughGate(
                        url = respUrl,
                        fileName = fileName.ifBlank { "candidate.apk" },
                        initialStream = response.body,
                        pageReferer = activeUrl
                    )
                    return
                }
                downloader.enqueueExternalResponse(
                    response = response,
                    pageReferer = activeUrl,
                    extraBlockedDomains = syncedCompanionDomains,
                    onBlocked = {
                        viewModelScope.launch { repository.incrementBlockedThreatCount() }
                    },
                    onStarted = { startedFileName ->
                        _toastEvents.tryEmit("Downloading $startedFileName to Downloads/SakeAura")
                    },
                    onCompleted = { doneFileName, success, err ->
                        _toastEvents.tryEmit(
                            if (success) "Downloaded: $doneFileName" else (err ?: "Download failed: $doneFileName")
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

            override fun onCrash(session: GeckoSession) {
                recoverDeadTabSession(tab.id)
            }

            override fun onKill(session: GeckoSession) {
                recoverDeadTabSession(tab.id)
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
                if (perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ||
                    perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE
                ) {
                    val prefs = preferences.value
                    val shouldDeny = prefs.blockAutoplay || prefs.speedProfile != SpeedProfile.FULL
                    result.complete(
                        if (shouldDeny) GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                        else GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    )
                    return result
                }
                val (permKey, label) = when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION ->
                        BrowserRepository.PERM_GEOLOCATION to "Location"
                    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS ->
                        BrowserRepository.PERM_PROTECTED_MEDIA to "Protected Media Playback"
                    GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION ->
                        BrowserRepository.PERM_NOTIFICATIONS to "Notifications"
                    GeckoSession.PermissionDelegate.PERMISSION_XR ->
                        "xr" to "XR / VR Device"
                    else ->
                        "perm_${perm.permission}" to "Site Permission"
                }
                val rawHost = runCatching { Uri.parse(perm.uri).host }.getOrNull().orEmpty().ifBlank { perm.uri.orEmpty() }
                val cleanHost = BrowserRepository.normalizeZoomHost(rawHost).ifBlank { rawHost }
                val entryKey = BrowserRepository.sitePermissionEntryKey(cleanHost, permKey)
                val savedChoice = if (entryKey != null) preferences.value.sitePermissions[entryKey] else null
                if (savedChoice != null) {
                    result.complete(
                        if (savedChoice) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                        else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                    )
                    return result
                }
                _contentPermissionRequest.value = PendingContentPermissionRequest(
                    host = cleanHost,
                    permKey = permKey,
                    permissionTypeLabel = label,
                    isIncognito = tab.isIncognito,
                    result = result
                )
                return result
            }
        }

        session.open(runtime)
        sessions[tab.id] = session
        refreshSessionCounts()
        return session
    }

    private fun enforceActiveSessionBudget(visibleTabId: String) {
        sessions.forEach { (id, s) ->
            val isVisible = id == visibleTabId
            runCatching {
                s.setActive(isVisible)
                s.setPriorityHint(
                    if (isVisible) GeckoSession.PRIORITY_HIGH else GeckoSession.PRIORITY_DEFAULT
                )
            }
        }
        hibernateExcessSessions(keepVisibleId = visibleTabId, maxLive = MAX_ACTIVE_SESSIONS)
    }

    private fun hibernateExcessSessions(keepVisibleId: String, maxLive: Int): Int {
        if (sessions.size <= maxLive) {
            refreshSessionCounts()
            return 0
        }
        val tabOrder = _uiState.value.tabs
            .filter { sessions.containsKey(it.id) }
            .sortedWith(
                compareByDescending<BrowserTab> { it.id == keepVisibleId }
                    .thenByDescending { it.lastActiveAt }
            )
        val toKeep = tabOrder.take(maxLive).map { it.id }.toSet()
        var evicted = 0
        val iter = sessions.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.key !in toKeep) {
                runCatching {
                    entry.value.setActive(false)
                    entry.value.stop()
                    entry.value.close()
                }
                iter.remove()
                updateTab(entry.key) { it.copy(isHibernated = true, isLoading = false) }
                evicted++
            }
        }
        refreshSessionCounts()
        return evicted
    }

    private fun restoreTabSessionIfNeeded(tabId: String) {
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        if (sessions.containsKey(tabId)) return
        val session = ensureSession(tab)
        updateTab(tabId) { it.copy(isHibernated = false, lastActiveAt = System.currentTimeMillis()) }
        val saved = tab.savedSessionState
        if (!saved.isNullOrBlank()) {
            val restored = runCatching {
                val state = GeckoSession.SessionState.fromString(saved)
                if (state != null) {
                    session.restoreState(state)
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
            if (restored) {
                return
            }
        }
        if (tab.url.startsWith("http://", true) || tab.url.startsWith("https://", true)) {
            loadUrlInTab(tabId, tab.url)
        }
    }

    private fun recoverDeadTabSession(tabId: String) {
        sessions.remove(tabId)?.let { dead ->
            runCatching { dead.close() }
        }
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        val isActive = _uiState.value.activeTabId == tabId
        updateTab(tabId) { it.copy(isHibernated = !isActive, isLoading = false) }
        if (isActive && !tab.isSpeedDial) {
            restoreTabSessionIfNeeded(tabId)
            enforceActiveSessionBudget(tabId)
            _toastEvents.tryEmit("Tab recovered to stay steady")
        } else {
            refreshSessionCounts()
        }
    }

    private fun refreshSessionCounts() {
        val live = sessions.size
        val hibernated = _uiState.value.tabs.count { it.isHibernated }
        _uiState.update { it.copy(liveSessionCount = live, hibernatedTabCount = hibernated) }
    }

    companion object {
        const val MAX_ACTIVE_SESSIONS = 2
        private const val MAX_RECENTLY_CLOSED_TABS = 5
        private const val MAX_SAVED_SESSION_STATE_CHARS = 256 * 1024
        private const val LOW_RAM_SAVED_SESSION_STATE_CHARS = 96 * 1024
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
