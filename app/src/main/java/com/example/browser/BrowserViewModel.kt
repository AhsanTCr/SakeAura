package com.example.browser

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BookmarkEntity
import com.example.data.BrowserDownloader
import com.example.data.BrowserPreferences
import com.example.data.BrowserRepository
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.engine.GeckoEngineProvider
import com.example.shield.BlockCategory
import com.example.shield.ProxyAndSafetyDetector
import com.example.shield.SafeSearchEnforcer
import com.example.shield.SearchEngine
import com.example.shield.SheildlenzPolicyBridge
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
    val isDesktopMode: Boolean = false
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

data class BrowserUiState(
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String = "",
    val omniboxInput: String = "",
    val isOmniboxFocused: Boolean = false,
    val isFullScreen: Boolean = false,
    val findInPageQuery: String = "",
    val isFindBarVisible: Boolean = false,
    val companionStatus: SheildlenzPolicyBridge.CompanionStatus =
        SheildlenzPolicyBridge.CompanionStatus(false, false, 0)
) {
    val activeTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = BrowserRepository(appContext)
    private val downloader = BrowserDownloader(appContext, repository, viewModelScope)

    private val runtime: GeckoRuntime by lazy { GeckoEngineProvider.getRuntime(appContext) }
    private val sessions = mutableMapOf<String, GeckoSession>()
    private var syncedCompanionDomains: Set<String> = emptySet()

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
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

    val updateState: StateFlow<UpdateState> = GitHubSelfUpdater.state

    init {
        GeckoEngineProvider.setGuardEventListener { event ->
            val currentTab = _uiState.value.activeTab ?: return@setGuardEventListener
            if (event.type == "PROXY_DOM_DETECTED" || event.type == "PROXY_REQUEST_BLOCKED") {
                closeProxyTabSilently(currentTab.id, BlockCategory.HIDDEN_PROXY)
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

    fun navigateHome() {
        val active = _uiState.value.activeTab ?: return
        sessions[active.id]?.stop()
        updateTab(active.id) {
            it.copy(
                title = if (it.isIncognito) "Incognito Shield" else "Speed Dial",
                url = "",
                isSpeedDial = true,
                isLoading = false,
                progress = 0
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
        updateTab(tabId) {
            it.copy(
                url = normalized,
                isSpeedDial = false,
                isLoading = true,
                progress = 10
            )
        }
        if (_uiState.value.activeTabId == tabId) {
            _uiState.update { it.copy(omniboxInput = normalized, isOmniboxFocused = false) }
        }
        session.loadUri(normalized)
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
            session.reload()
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
        viewModelScope.launch { repository.deleteBookmark(id) }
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

    fun openDownload(download: DownloadEntity) {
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

    /**
     * Silently closes a tab when a hidden proxy, unblocker, DoH bypass, or unsafe site is detected.
     * Never persists discovered proxy domains to user custom blocklists.
     */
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
                if (safeUrl.isNotBlank()) {
                    val check = ProxyAndSafetyDetector.evaluateUrl(safeUrl, syncedCompanionDomains)
                    if (check.isBlocked) {
                        closeProxyTabSilently(tab.id, check.category ?: BlockCategory.HIDDEN_PROXY)
                        return
                    }
                    updateTab(tab.id) { it.copy(url = safeUrl, isSpeedDial = false) }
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
                updateTab(tab.id) { it.copy(isLoading = true, progress = 15) }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                updateTab(tab.id) { it.copy(progress = progress, isLoading = progress < 100) }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                updateTab(tab.id) { it.copy(isLoading = false, progress = 100) }
                val latest = _uiState.value.tabs.firstOrNull { it.id == tab.id } ?: return
                if (!latest.isIncognito && latest.url.isNotBlank()) {
                    viewModelScope.launch {
                        repository.addHistory(latest.title, latest.url)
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
                downloader.enqueueExternalResponse(response) { fileName ->
                    _toastEvents.tryEmit("Downloading $fileName")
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
        sessions.values.forEach { it.close() }
        sessions.clear()
    }
}
