package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.auth.AccountAuthUiState
import com.example.auth.DeviceAuthHelper
import com.example.browser.BrowserTab
import com.example.browser.BrowserViewModel
import com.example.browser.ReaderModeState
import com.example.data.AppThemeMode
import com.example.data.BookmarkEntity
import com.example.data.HistoryEntity
import com.example.data.OfflineCrawlerHelpers
import com.example.data.OfflineSiteEntity
import com.example.data.SignedInSiteRecord
import com.example.data.readBootBottomAddressBar
import com.example.data.readBootLockIncognito
import com.example.data.readBootThemeMode
import com.example.browser.PinVerificationResult
import android.net.VpnService
import com.example.shield.AntiTamperGuard
import com.example.shield.DevicePolicyHelper
import com.example.shield.PrivateDnsWatchdog
import com.example.shield.SakeAuraDnsVpnService
import com.example.shield.SearchEngine
import com.example.updater.UpdateState
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

@Composable
fun SakeAuraApp(viewModel: BrowserViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val offlineSites by viewModel.offlineSites.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val accountState by viewModel.accountState.collectAsStateWithLifecycle()
    val offlineBundleProgress by viewModel.offlineBundleProgress.collectAsStateWithLifecycle()
    val readerModeState by viewModel.readerModeState.collectAsStateWithLifecycle()
    val offlinePagesSheetState by viewModel.offlinePagesSheetState.collectAsStateWithLifecycle()
    val recentlyClosedTabs by viewModel.recentlyClosedTabs.collectAsStateWithLifecycle()
    val isIncognitoUnlocked by viewModel.isIncognitoUnlocked.collectAsStateWithLifecycle()
    val storageBreakdown by viewModel.storageBreakdown.collectAsStateWithLifecycle()
    val androidPermRequest by viewModel.androidPermissionRequest.collectAsStateWithLifecycle()
    val contentPermRequest by viewModel.contentPermissionRequest.collectAsStateWithLifecycle()
    val deviceProtectionStatus by viewModel.deviceProtectionStatus.collectAsStateWithLifecycle()
    val pendingApkGate by viewModel.pendingApkGate.collectAsStateWithLifecycle()
    val privateDnsRestoreStats by PrivateDnsWatchdog.restoreStats.collectAsStateWithLifecycle()
    val liveDnsBlockedLogs by SakeAuraDnsVpnService.recentBlockedLogs.collectAsStateWithLifecycle()
    val effectiveDnsBlockedLogs = remember(liveDnsBlockedLogs, preferences.dnsBlockedLogs) {
        if (liveDnsBlockedLogs.isNotEmpty()) liveDnsBlockedLogs else preferences.dnsBlockedLogs
    }

    var activeSheet by remember { mutableStateOf(ActiveSheet.NONE) }
    var showAddShortcutDialog by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<BookmarkEntity?>(null) }
    var pendingAuthPurpose by remember { mutableStateOf<String?>(null) }
    var pinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }
    var pinDialogReason by remember { mutableStateOf("") }
    var pinDialogError by remember { mutableStateOf<String?>(null) }
    var pinDialogLockedUntilMillis by remember { mutableStateOf(0L) }
    var pendingPinCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val view = LocalView.current
    val systemDark = isSystemInDarkTheme()
    val bootTheme = remember { readBootThemeMode(context.applicationContext) }
    val bootTopSearchBar = remember { readBootBottomAddressBar(context.applicationContext) }
    val bootLockIncognito = remember { readBootLockIncognito(context.applicationContext) }
    val resolvedTheme = if (viewModel.hasLoadedPreferences) preferences.themeMode else bootTheme
    val dockAddressAtTop = if (viewModel.hasLoadedPreferences) preferences.bottomAddressBar else bootTopSearchBar
    val useLockIncognito = if (viewModel.hasLoadedPreferences) preferences.lockIncognitoTabs else bootLockIncognito
    val isDarkTheme = when (resolvedTheme) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    LaunchedEffect(isDarkTheme, preferences.darkWebPages) {
        viewModel.syncDarkWebMode(isDarkTheme)
    }

    LaunchedEffect(preferences.siteTextZoomMap) {
        viewModel.syncSiteTextZooms(preferences.siteTextZoomMap)
    }

    val confirmDeviceCredentialLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val purpose = pendingAuthPurpose
        pendingAuthPurpose = null
        if (res.resultCode == Activity.RESULT_OK) {
            if (purpose == "disable_incognito_lock") {
                viewModel.setLockIncognitoTabs(false)
            } else {
                viewModel.unlockIncognitoSession()
            }
        }
    }

    val requestDeviceAuth: (String) -> Unit = { purpose ->
        val activityContext = context.findActivity() ?: context
        if (!DeviceAuthHelper.isDeviceSecure(activityContext)) {
            uiScope.launch {
                snackbarHostState.showSnackbar("Set a device PIN, pattern, or fingerprint in Android Settings first")
            }
        } else {
            pendingAuthPurpose = purpose
            DeviceAuthHelper.promptUnlockIncognito(
                context = activityContext,
                onSuccess = {
                    pendingAuthPurpose = null
                    if (purpose == "disable_incognito_lock") {
                        viewModel.setLockIncognitoTabs(false)
                    } else {
                        viewModel.unlockIncognitoSession()
                    }
                },
                onError = { msg ->
                    pendingAuthPurpose = null
                    uiScope.launch { snackbarHostState.showSnackbar(msg) }
                },
                onLaunchConfirmCredentialIntent = { intent ->
                    confirmDeviceCredentialLauncher.launch(intent)
                }
            )
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val title = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Document.pdf" } ?: "Document.pdf"
            viewModel.openPdfUri(uri, title)
        }
    }

    val exportBookmarksLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBookmarksToUri(uri)
        }
    }

    val importBookmarksLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBookmarksFromUri(uri)
        }
    }

    val isAppModeActive = uiState.activeTab?.isAppMode == true
    val isFullScreenActive = uiState.isFullScreen || uiState.isImmersiveMode || isAppModeActive
    val hideSystemBars = isFullScreenActive && uiState.activePdf == null && readerModeState is ReaderModeState.Idle

    LaunchedEffect(hideSystemBars, isDarkTheme) {
        val window = context.findActivity()?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDarkTheme
        controller.isAppearanceLightNavigationBars = !isDarkTheme
        if (hideSystemBars) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        viewModel.onAndroidPermissionsResult(allGranted)
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val dnsVpnConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        viewModel.onDnsVpnConsentResult(res.resultCode == Activity.RESULT_OK)
    }

    val deviceAdminLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        viewModel.refreshDeviceProtectionStatus()
    }

    val openPinSetup: () -> Unit = {
        pinDialogMode = PinDialogMode.SETUP
        pinDialogReason = "Choose a 4–12 digit PIN to protect Safe APK unlocks, domain rules, and DNS controls."
        pinDialogError = null
        pinDialogLockedUntilMillis = 0L
        pendingPinCallback = { newPin ->
            if (AntiTamperGuard.isValidNewPin(newPin) && viewModel.setAntiTamperPin(newPin)) {
                pinDialogMode = null
                pendingPinCallback = null
            } else {
                pinDialogError = "PIN must be 4–12 digits"
            }
        }
    }

    val runWithAntiTamperPin: (String, () -> Unit) -> Unit = { reason, action ->
        if (!preferences.isAntiTamperPinEnabled) {
            action()
        } else {
            pinDialogMode = PinDialogMode.VERIFY
            pinDialogReason = reason
            pinDialogError = null
            pinDialogLockedUntilMillis = preferences.pinLockedUntilMillis
            pendingPinCallback = { entered ->
                when (val result = viewModel.verifyAntiTamperPinWithLockout(entered)) {
                    is PinVerificationResult.Success -> {
                        pinDialogMode = null
                        pinDialogError = null
                        pinDialogLockedUntilMillis = 0L
                        pendingPinCallback = null
                        action()
                    }
                    is PinVerificationResult.LockedOut -> {
                        pinDialogLockedUntilMillis = result.lockedUntilMillis
                        pinDialogError = null
                    }
                    is PinVerificationResult.Failed -> {
                        pinDialogLockedUntilMillis = result.lockedUntilMillis
                        pinDialogError = if (result.lockedUntilMillis > 0L) {
                            null
                        } else {
                            val left = (3 - result.attempts).coerceAtLeast(1)
                            "Incorrect PIN ($left more before lockout)"
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                legacyStorageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        viewModel.attemptSilentSignIn(context)
    }

    LaunchedEffect(androidPermRequest) {
        androidPermRequest?.let { req ->
            permissionLauncher.launch(req.permissions)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.undoCloseEvents.collect { title ->
            val shortTitle = if (title.length > 26) title.take(25) + "…" else title
            val res = snackbarHostState.showSnackbar(
                message = "Closed $shortTitle",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.reopenLastClosedTab()
            }
        }
    }

    val activeTab = uiState.activeTab
    val activePdf = uiState.activePdf

    if (activePdf != null) {
        PdfViewerScreen(
            pdfDoc = activePdf,
            onClose = viewModel::closePdf
        )
        return
    }

    if (readerModeState !is ReaderModeState.Idle) {
        ReaderModeScreen(
            state = readerModeState,
            appThemeMode = resolvedTheme,
            fontScale = preferences.readerFontScale,
            readerTheme = preferences.readerTheme,
            onChangeFontScale = viewModel::setReaderFontScale,
            onSelectReaderTheme = viewModel::setReaderTheme,
            onRetry = viewModel::openReaderMode,
            onClose = viewModel::closeReaderMode
        )
        return
    }

    BackHandler(
        enabled = activeSheet != ActiveSheet.NONE ||
            uiState.contextElement != null ||
            uiState.isOmniboxFocused ||
            uiState.isImmersiveMode ||
            isAppModeActive ||
            (activeTab != null && !activeTab.isSpeedDial)
    ) {
        when {
            uiState.contextElement != null -> viewModel.dismissContextMenu()
            activeSheet != ActiveSheet.NONE -> activeSheet = ActiveSheet.NONE
            uiState.isOmniboxFocused -> {
                focusManager.clearFocus()
                viewModel.setOmniboxFocused(false)
            }
            activeTab != null && activeTab.canGoBack -> viewModel.goBack()
            isAppModeActive -> viewModel.exitAppMode()
            uiState.isImmersiveMode -> viewModel.setImmersiveMode(false)
            else -> viewModel.goBack()
        }
    }

    val isIncognitoLockedOverlay = activeTab?.isIncognito == true && useLockIncognito && !isIncognitoUnlocked

    val isOnSpeedDial = activeTab == null || activeTab.isSpeedDial
    val isBookmarkedActive = activeTab != null && !activeTab.isSpeedDial && bookmarks.any { it.url == activeTab.url }

    val omniboxFocusRequester = remember { FocusRequester() }
    val addressCapsuleContent: @Composable () -> Unit = {
        AddressCapsuleBar(
            activeTab = activeTab,
            tabCount = uiState.tabs.size,
            omniboxInput = if (isIncognitoLockedOverlay) "Incognito Locked" else uiState.omniboxInput,
            isFocused = uiState.isOmniboxFocused && !isIncognitoLockedOverlay,
            isFindVisible = uiState.isFindBarVisible && !isIncognitoLockedOverlay,
            findQuery = uiState.findInPageQuery,
            applyStatusBarsPadding = dockAddressAtTop,
            focusRequester = omniboxFocusRequester,
            onSwitchTabByOffset = viewModel::switchToAdjacentTab,
            onInputChange = { next -> if (!isIncognitoLockedOverlay) viewModel.updateOmniboxInput(next) },
            onFocusChange = { focused -> if (!isIncognitoLockedOverlay) viewModel.setOmniboxFocused(focused) },
            onSubmit = {
                focusManager.clearFocus()
                viewModel.submitOmnibox(uiState.omniboxInput)
            },
            onPreDownloadAndOpen = {
                focusManager.clearFocus()
                viewModel.preDownloadAndOpen(uiState.omniboxInput)
            },
            onClear = { viewModel.updateOmniboxInput("") },
            onShieldClick = {
                activeSheet = if (!isIncognitoLockedOverlay && activeTab != null && !activeTab.isSpeedDial) {
                    ActiveSheet.SITE_INFO
                } else {
                    ActiveSheet.SETTINGS
                }
            },
            onFindQueryChange = { q -> viewModel.updateFindQuery(q, findNext = true) },
            onFindPrev = { viewModel.updateFindQuery(uiState.findInPageQuery, findNext = false) },
            onFindNext = { viewModel.updateFindQuery(uiState.findInPageQuery, findNext = true) },
            onCloseFind = viewModel::toggleFindBar
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (!isFullScreenActive) {
                when {
                    dockAddressAtTop -> addressCapsuleContent()
                    !isOnSpeedDial && !isIncognitoLockedOverlay -> PageMastheadBar(
                        activeTab = activeTab,
                        accountState = accountState,
                        isBookmarked = isBookmarkedActive,
                        onShieldClick = { activeSheet = ActiveSheet.SITE_INFO },
                        onToggleBookmark = viewModel::toggleCurrentBookmark,
                        onSaveActiveSiteOffline = viewModel::downloadOrSyncActiveSite,
                        onReloadOrStop = viewModel::reloadOrStop,
                        onAccountClick = { activeSheet = ActiveSheet.SETTINGS }
                    )
                    else -> Unit
                }
            }
        },
        bottomBar = {
            if (!isFullScreenActive) {
                DockedCommandDeck(
                    activeTab = activeTab,
                    tabCount = uiState.tabs.size,
                    showAddressCapsule = !dockAddressAtTop,
                    addressCapsule = addressCapsuleContent,
                    onBack = viewModel::goBack,
                    onForward = viewModel::goForward,
                    onHome = viewModel::navigateHome,
                    onReloadOrStop = viewModel::reloadOrStop,
                    onOpenTabs = { activeSheet = ActiveSheet.TABS },
                    onOpenMenu = { activeSheet = ActiveSheet.MENU }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(
                    if (!isFullScreenActive && !dockAddressAtTop && (isOnSpeedDial || isIncognitoLockedOverlay)) {
                        Modifier.statusBarsPadding()
                    } else Modifier
                )
        ) {
            if (isIncognitoLockedOverlay) {
                IncognitoLockOverlay(
                    onUnlockClick = { requestDeviceAuth("unlock_incognito") },
                    onOpenNormalTab = { viewModel.createTab(isIncognito = false, initialUrl = null, select = true) }
                )
            } else if (isOnSpeedDial) {
                SpeedDialWorkspace(
                    activeTab = activeTab,
                    bookmarks = bookmarks,
                    offlineSites = offlineSites,
                    signedInSites = preferences.signedInSites,
                    blockedTrackerCount = preferences.blockedTrackerCount,
                    blockedThreatCount = preferences.blockedThreatCount,
                    accountState = accountState,
                    updateState = updateState,
                    onFocusSearch = {
                        viewModel.updateOmniboxInput("")
                        viewModel.setOmniboxFocused(true)
                        runCatching { omniboxFocusRequester.requestFocus() }
                    },
                    onAddShortcut = { showAddShortcutDialog = true },
                    onEditShortcut = { editingShortcut = it },
                    onOpenWebApp = { url, title -> viewModel.openWebApp(url, title) },
                    onPinToHomeScreen = viewModel::pinSiteToHomeScreen,
                    onDeleteShortcut = viewModel::deleteBookmark,
                    onOpenBookmark = { url -> viewModel.loadUrlInTab(activeTab?.id ?: return@SpeedDialWorkspace, url) },
                    onOpenOfflineSite = { viewModel.openOfflineSite(it) },
                    onOpenSignedInSite = { url -> viewModel.loadUrlInTab(activeTab?.id ?: return@SpeedDialWorkspace, url) },
                    onSaveSignedInSiteOffline = viewModel::saveSignedInSiteOffline,
                    onRemoveSignedInSite = viewModel::removeSignedInSite,
                    onSyncAllOffline = viewModel::syncAllOfflineSites,
                    onOpenBookmarks = { activeSheet = ActiveSheet.BOOKMARKS },
                    onOpenHistory = { activeSheet = ActiveSheet.HISTORY },
                    onOpenDownloads = { activeSheet = ActiveSheet.DOWNLOADS },
                    onOpenSettings = { activeSheet = ActiveSheet.SETTINGS }
                )
            } else {
                val activeSession = activeTab?.let { viewModel.getSessionForTab(it.id) }
                if (activeSession != null) {
                    GeckoBrowserCanvas(
                        session = activeSession,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (uiState.isOmniboxFocused && !isFullScreenActive && !isIncognitoLockedOverlay) {
                OmniboxSuggestionsOverlay(
                    query = uiState.omniboxInput,
                    activeUrl = activeTab?.url?.takeIf { !activeTab.isSpeedDial },
                    activeSearchEngine = preferences.searchEngine,
                    history = history,
                    bookmarks = bookmarks,
                    offlineSites = offlineSites,
                    anchorBottom = !dockAddressAtTop,
                    onSelectUrl = { url ->
                        focusManager.clearFocus()
                        viewModel.setOmniboxFocused(false)
                        activeTab?.let { viewModel.loadUrlInTab(it.id, url) }
                    },
                    onPasteAndGo = { pasted ->
                        focusManager.clearFocus()
                        viewModel.submitOmnibox(pasted)
                    },
                    onPreDownloadUrl = { url ->
                        focusManager.clearFocus()
                        viewModel.setOmniboxFocused(false)
                        viewModel.preDownloadAndOpen(url)
                    },
                    onSubmitQuery = {
                        focusManager.clearFocus()
                        viewModel.submitOmnibox(uiState.omniboxInput)
                    },
                    onSubmitWithEngine = { engine ->
                        focusManager.clearFocus()
                        viewModel.submitOmniboxWithEngine(uiState.omniboxInput, engine)
                    },
                    onDismiss = {
                        focusManager.clearFocus()
                        viewModel.setOmniboxFocused(false)
                    }
                )
            }

            if ((uiState.isImmersiveMode || isAppModeActive) && !uiState.isFullScreen) {
                Surface(
                    onClick = {
                        if (isAppModeActive) viewModel.exitAppMode()
                        else viewModel.setImmersiveMode(false)
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .size(48.dp)
                        .testTag("exit_fullscreen_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.FullscreenExit,
                            contentDescription = if (isAppModeActive) "Exit web app mode" else "Exit full screen",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }

    if (showAddShortcutDialog) {
        ShortcutDialog(
            initialTitle = "",
            initialUrl = "",
            isEditing = false,
            onSave = { title, url ->
                viewModel.addSpeedDialShortcut(title, url)
                showAddShortcutDialog = false
            },
            onDismiss = { showAddShortcutDialog = false }
        )
    }

    editingShortcut?.let { shortcut ->
        ShortcutDialog(
            initialTitle = shortcut.title,
            initialUrl = shortcut.url,
            isEditing = true,
            onSave = { title, url ->
                viewModel.updateSpeedDialShortcut(shortcut.id, title, url)
                editingShortcut = null
            },
            onDismiss = { editingShortcut = null }
        )
    }

    contentPermRequest?.let { req ->
        var rememberChoice by remember(req.host, req.permKey, req.isIncognito) {
            mutableStateOf(!req.isIncognito)
        }
        AlertDialog(
            onDismissRequest = { viewModel.onContentPermissionDecision(allow = false, rememberChoice = false) },
            title = { Text("Site Permission Request") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${req.host} requests access to ${req.permissionTypeLabel}.")
                    if (req.isIncognito) {
                        Text(
                            text = "Incognito choices apply only to this private session.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { rememberChoice = !rememberChoice }
                                .padding(horizontal = 4.dp)
                                .testTag("permission_remember_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = rememberChoice,
                                onCheckedChange = { rememberChoice = it },
                                modifier = Modifier.testTag("permission_remember_checkbox")
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Remember choice for ${req.host}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onContentPermissionDecision(allow = true, rememberChoice = rememberChoice) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("permission_allow_button")
                ) {
                    Text("Allow")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.onContentPermissionDecision(allow = false, rememberChoice = rememberChoice) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("permission_block_button")
                ) {
                    Text("Block")
                }
            }
        )
    }

    uiState.contextElement?.let { element ->
        ContextElementSheet(
            element = element,
            onDownloadUrl = { url, mime -> viewModel.downloadDirectUrl(url, mime) },
            onPreDownloadSite = viewModel::preDownloadAndOpen,
            onOpenNewTab = { url, incognito -> viewModel.createTab(isIncognito = incognito, initialUrl = url, select = true) },
            onCopyUrl = viewModel::copyUrlToClipboard,
            onDismiss = viewModel::dismissContextMenu
        )
    }

    when (activeSheet) {
        ActiveSheet.NONE -> Unit
        ActiveSheet.TABS -> TabsBottomSheet(
            tabs = uiState.tabs,
            activeTabId = uiState.activeTabId,
            recentlyClosedCount = recentlyClosedTabs.size,
            maskIncognitoDetails = useLockIncognito && !isIncognitoUnlocked,
            onSelectTab = { id ->
                viewModel.selectTab(id)
                activeSheet = ActiveSheet.NONE
            },
            onCloseTab = viewModel::closeTab,
            onCloseAllTabs = viewModel::closeAllTabs,
            onReopenClosedTab = viewModel::reopenLastClosedTab,
            onNewTab = { incognito ->
                viewModel.createTab(isIncognito = incognito, initialUrl = null, select = true)
                activeSheet = ActiveSheet.NONE
            },
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
        ActiveSheet.MENU -> {
            val isBookmarked = activeTab != null && bookmarks.any { it.url == activeTab.url }
            BrowserMenuSheet(
                activeTab = activeTab,
                accountState = accountState,
                isBookmarked = isBookmarked,
                isImmersiveMode = uiState.isImmersiveMode,
                onToggleBookmark = viewModel::toggleCurrentBookmark,
                onSaveSiteOffline = viewModel::downloadOrSyncActiveSite,
                onToggleDesktopMode = viewModel::toggleDesktopMode,
                onToggleImmersive = viewModel::toggleImmersiveMode,
                onOpenReaderMode = viewModel::openReaderMode,
                onOpenOfflinePages = viewModel::openOfflinePagesForActiveTab,
                onPinToHomeScreen = viewModel::pinSiteToHomeScreen,
                onSaveAsPdf = viewModel::saveActivePageAsPdf,
                onOpenPdfPicker = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                onFindInPage = viewModel::toggleFindBar,
                onShare = viewModel::shareActivePage,
                onOpenBookmarks = { activeSheet = ActiveSheet.BOOKMARKS },
                onOpenHistory = { activeSheet = ActiveSheet.HISTORY },
                onOpenDownloads = { activeSheet = ActiveSheet.DOWNLOADS },
                onOpenSettings = { activeSheet = ActiveSheet.SETTINGS },
                onDismiss = { activeSheet = ActiveSheet.NONE }
            )
        }
        ActiveSheet.BOOKMARKS -> BookmarksSheet(
            bookmarks = bookmarks,
            onOpenUrl = { url -> activeTab?.let { viewModel.loadUrlInTab(it.id, url) } },
            onPreDownloadUrl = viewModel::preDownloadAndOpen,
            onPinToHomeScreen = viewModel::pinSiteToHomeScreen,
            onExportHtml = { exportBookmarksLauncher.launch("sakeaura_bookmarks.html") },
            onImportHtml = {
                importBookmarksLauncher.launch(arrayOf("text/html", "application/xhtml+xml", "text/plain"))
            },
            onDeleteBookmark = viewModel::deleteBookmark,
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
        ActiveSheet.HISTORY -> HistorySheet(
            history = history,
            onOpenUrl = { url -> activeTab?.let { viewModel.loadUrlInTab(it.id, url) } },
            onPreDownloadUrl = viewModel::preDownloadAndOpen,
            onDeleteItem = viewModel::deleteHistoryItem,
            onClearAll = viewModel::clearHistory,
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
        ActiveSheet.DOWNLOADS -> DownloadsSheet(
            downloads = downloads,
            offlineSites = offlineSites,
            signedInSites = preferences.signedInSites,
            storageBreakdown = storageBreakdown,
            onOpenDownload = viewModel::openDownload,
            onOpenSourceSite = { url -> activeTab?.let { viewModel.loadUrlInTab(it.id, url) } },
            onCancelDownload = viewModel::cancelDownload,
            onRetryDownload = viewModel::retryDownload,
            onDeleteDownload = viewModel::deleteDownload,
            onOpenPdfPicker = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
            onOpenOfflineSite = { viewModel.openOfflineSite(it) },
            onOpenOfflinePages = viewModel::openOfflinePagesSheet,
            onSaveOfflineSiteUrl = viewModel::downloadFullPageFromSettings,
            onSaveSignedInSiteOffline = viewModel::saveSignedInSiteOffline,
            onRemoveSignedInSite = viewModel::removeSignedInSite,
            onPinToHomeScreen = viewModel::pinSiteToHomeScreen,
            onSyncAllOffline = viewModel::syncAllOfflineSites,
            onClearWebCache = viewModel::clearWebCacheOnly,
            onDeleteOfflineSite = viewModel::deleteOfflineSite,
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
        ActiveSheet.SETTINGS -> SettingsSheet(
            activeUrl = activeTab?.url?.takeIf { !activeTab.isSpeedDial },
            accountState = accountState,
            preferences = preferences,
            offlineSites = offlineSites,
            storageBreakdown = storageBreakdown,
            bundleProgress = offlineBundleProgress,
            liveSessionCount = uiState.liveSessionCount,
            hibernatedTabCount = uiState.hibernatedTabCount,
            isLowRamDevice = viewModel.isLowRamDevice,
            companionStatus = uiState.companionStatus,
            deviceProtectionStatus = deviceProtectionStatus,
            dnsBlockedLogs = effectiveDnsBlockedLogs,
            packageName = context.packageName,
            updateState = updateState,
            onSignInGoogle = { viewModel.signInWithGoogle(context) },
            onSyncAccountNow = { viewModel.syncCloudDataNow(silent = false) },
            onSignOutAccount = viewModel::signOutAccount,
            onSelectSearchEngine = viewModel::setSearchEngine,
            onSelectSpeedProfile = viewModel::setSpeedProfile,
            onSelectThemeMode = viewModel::setThemeMode,
            onToggleBottomAddressBar = viewModel::setBottomAddressBar,
            onToggleDarkWebPages = viewModel::setDarkWebPages,
            onToggleLockIncognito = { enabled ->
                if (enabled) {
                    if (!DeviceAuthHelper.isDeviceSecure(context)) {
                        uiScope.launch {
                            snackbarHostState.showSnackbar("Set a device PIN, pattern, or fingerprint in Android Settings first")
                        }
                    } else {
                        viewModel.setLockIncognitoTabs(true)
                    }
                } else {
                    val hasLockedIncognito = uiState.tabs.any { it.isIncognito } && !isIncognitoUnlocked
                    if (hasLockedIncognito && DeviceAuthHelper.isDeviceSecure(context)) {
                        requestDeviceAuth("disable_incognito_lock")
                    } else {
                        viewModel.setLockIncognitoTabs(false)
                    }
                }
            },
            onAddBlocklistDomain = viewModel::addCustomBlocklistDomain,
            onRemoveBlocklistDomain = { domain ->
                runWithAntiTamperPin("Enter your PIN to remove $domain from the blocklist.") {
                    viewModel.removeCustomBlocklistDomain(domain)
                }
            },
            onAddAllowlistDomain = { domain ->
                runWithAntiTamperPin("Enter your PIN to allowlist $domain.") {
                    viewModel.addCustomAllowlistDomain(domain)
                }
            },
            onRemoveAllowlistDomain = { domain ->
                runWithAntiTamperPin("Enter your PIN to remove $domain from the allowlist.") {
                    viewModel.removeCustomAllowlistDomain(domain)
                }
            },
            onSetupPin = openPinSetup,
            onChangePin = {
                runWithAntiTamperPin("Enter your current PIN before choosing a new one.") {
                    openPinSetup()
                }
            },
            onRemovePin = {
                runWithAntiTamperPin("Enter your PIN to remove anti-tamper protection.") {
                    viewModel.removeAntiTamperPin()
                }
            },
            onSetApkCooldownMinutes = { mins ->
                if (mins < preferences.apkCooldownMinutes && preferences.isAntiTamperPinEnabled) {
                    runWithAntiTamperPin("Enter your PIN to shorten the Safe APK cooling-off timer.") {
                        viewModel.setApkCooldownMinutes(mins)
                    }
                } else {
                    viewModel.setApkCooldownMinutes(mins)
                }
            },
            onAddSafeApkDomain = { domain ->
                runWithAntiTamperPin("Enter your PIN to add a trusted APK source.") {
                    viewModel.addSafeApkAllowlistDomain(domain)
                }
            },
            onRemoveSafeApkDomain = { domain ->
                runWithAntiTamperPin("Enter your PIN to remove $domain from Safe APK sources.") {
                    viewModel.removeSafeApkAllowlistDomain(domain)
                }
            },
            onClearApkScanLogs = {
                runWithAntiTamperPin("Enter your PIN to clear the APK scan history.") {
                    viewModel.clearApkScanLogs()
                }
            },
            onSelectDnsProvider = viewModel::setStrictDnsProvider,
            onToggleDnsVpn = { enable ->
                if (enable) {
                    val prepareIntent = VpnService.prepare(context)
                    if (prepareIntent != null) {
                        dnsVpnConsentLauncher.launch(prepareIntent)
                    } else {
                        viewModel.onDnsVpnConsentResult(true)
                    }
                } else {
                    runWithAntiTamperPin("Enter your PIN to stop the device-wide DNS shield.") {
                        viewModel.stopDnsVpn()
                    }
                }
            },
            onToggleDnsAutoStart = { enable ->
                if (enable) {
                    viewModel.setDnsVpnAutoStartEnabled(true)
                } else {
                    runWithAntiTamperPin("Enter your PIN to disable DNS shield auto-start on boot.") {
                        viewModel.setDnsVpnAutoStartEnabled(false)
                    }
                }
            },
            privateDnsRestoreStats = privateDnsRestoreStats,
            onTogglePrivateDnsAutoRestore = { enable ->
                if (enable) {
                    viewModel.setPrivateDnsAutoRestoreEnabled(true)
                } else {
                    runWithAntiTamperPin("Enter your PIN to pause silent Private DNS auto-restore.") {
                        viewModel.setPrivateDnsAutoRestoreEnabled(false)
                    }
                }
            },
            onClearDnsBlockedLogs = {
                runWithAntiTamperPin("Enter your PIN to clear the DNS blocked log.") {
                    viewModel.clearDnsBlockedLogs()
                }
            },
            onApplyStrictPolicies = viewModel::applyStrictDevicePolicies,
            onActivateDeviceAdmin = {
                runCatching {
                    deviceAdminLauncher.launch(DevicePolicyHelper.buildActivateAdminIntent(context))
                }
            },
            onCopyAdbCommand = { cmd ->
                viewModel.copyUrlToClipboard(cmd)
                uiScope.launch { snackbarHostState.showSnackbar("ADB command copied") }
            },
            onClearBrowsingData = viewModel::clearBrowsingData,
            onToggleBlockAutoplay = viewModel::setBlockAutoplay,
            onToggleOpenSavedAsApp = viewModel::setOpenSavedSitesAsApp,
            onFreeMemoryNow = viewModel::freeMemoryNow,
            onToggleDesktopDefault = viewModel::setDesktopModeByDefault,
            onToggleAutoCheckUpdates = viewModel::setAutoCheckUpdates,
            onToggleAutoCacheRepeat = viewModel::setAutoCacheRepeatVisits,
            onToggleOfflineFullBundle = viewModel::setOfflineFullBundle,
            onDownloadFullPage = viewModel::downloadFullPageFromSettings,
            onCancelOfflineBundle = viewModel::cancelOfflineBundle,
            onDownloadAllSpeedDials = viewModel::downloadAllSpeedDialSites,
            onSyncAllOffline = viewModel::syncAllOfflineSites,
            onClearWebCache = viewModel::clearWebCacheOnly,
            onClearOfflineCache = viewModel::clearAllOfflineCache,
            onCheckUpdates = viewModel::checkForUpdatesManually,
            onDownloadUpdate = viewModel::downloadUpdate,
            onInstallReadyUpdate = viewModel::installReadyUpdate,
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
        ActiveSheet.SITE_INFO -> {
            val infoTab = activeTab
            if (infoTab != null && !infoTab.isSpeedDial) {
                SiteInfoSheet(
                    activeTab = infoTab,
                    preferences = preferences,
                    onChangeTextZoom = viewModel::setSiteTextZoom,
                    onCopyUrl = viewModel::copyUrlToClipboard,
                    onSaveOffline = viewModel::downloadOrSyncActiveSite,
                    onMarkSignedIn = viewModel::markActiveSiteAsSignedIn,
                    onSetSitePermission = viewModel::setRememberedSitePermission,
                    onResetSitePermission = viewModel::clearRememberedSitePermission,
                    onToggleAllowlistDomain = { host, allow ->
                        if (allow) viewModel.addCustomAllowlistDomain(host)
                        else viewModel.removeCustomAllowlistDomain(host)
                    },
                    onBlockDomain = viewModel::addCustomBlocklistDomain,
                    onSaveAsPdf = viewModel::saveActivePageAsPdf,
                    onOpenOfflinePages = viewModel::openOfflinePagesForActiveTab,
                    onOpenSettings = { activeSheet = ActiveSheet.SETTINGS },
                    onDismiss = { activeSheet = ActiveSheet.NONE }
                )
            } else {
                activeSheet = ActiveSheet.NONE
            }
        }
    }

    offlinePagesSheetState?.let { sheetState ->
        OfflineBundlePagesSheet(
            site = sheetState.site,
            pages = sheetState.pages,
            activeUrl = activeTab?.url?.takeIf { !activeTab.isSpeedDial },
            onSelectPage = { page -> viewModel.openOfflineBundlePage(sheetState.site, page) },
            onOpenLive = { url -> viewModel.openSiteLive(url) },
            onDismiss = viewModel::closeOfflinePagesSheet
        )
    }

    pendingApkGate?.let { gateState ->
        SafeApkGateDialog(
            state = gateState,
            cooldownMinutes = preferences.apkCooldownMinutes,
            isPinEnabled = preferences.isAntiTamperPinEnabled,
            onUnlockAndInstall = {
                runWithAntiTamperPin("Enter your PIN to release this verified APK for installation.") {
                    viewModel.approveAndReleasePendingApk()
                }
            },
            onDismiss = viewModel::dismissPendingApkGate
        )
    }

    pinDialogMode?.let { mode ->
        AntiTamperPinDialog(
            mode = mode,
            reasonText = pinDialogReason,
            errorMessage = pinDialogError,
            lockedUntilMillis = pinDialogLockedUntilMillis,
            onSubmit = { entered ->
                pendingPinCallback?.invoke(entered)
            },
            onDismiss = {
                pinDialogMode = null
                pinDialogError = null
                pendingPinCallback = null
            }
        )
    }
}

@Composable
private fun PageMastheadBar(
    activeTab: BrowserTab?,
    accountState: AccountAuthUiState,
    isBookmarked: Boolean,
    onShieldClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSaveActiveSiteOffline: () -> Unit,
    onReloadOrStop: () -> Unit,
    onAccountClick: () -> Unit
) {
    val isIncognito = activeTab?.isIncognito == true
    val host = remember(activeTab?.url) {
        runCatching { Uri.parse(activeTab?.url.orEmpty()).host?.removePrefix("www.") }.getOrNull().orEmpty()
    }
    val headline = activeTab?.title?.takeIf { it.isNotBlank() } ?: host.ifBlank { "SakeAura" }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("page_masthead_bar")
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onShieldClick,
                    modifier = Modifier.testTag("omnibox_shield_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    isIncognito -> MaterialTheme.colorScheme.tertiaryContainer
                                    activeTab?.isFastCacheActive == true -> MaterialTheme.colorScheme.secondaryContainer
                                    activeTab?.isSecure == true -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isIncognito -> Icons.Rounded.PrivacyTip
                                activeTab?.isSecure == true -> Icons.Outlined.Lock
                                else -> Icons.Outlined.Shield
                            },
                            contentDescription = stringResource(R.string.cd_shield),
                            tint = when {
                                isIncognito -> MaterialTheme.colorScheme.tertiary
                                activeTab?.isFastCacheActive == true -> MaterialTheme.colorScheme.secondary
                                activeTab?.isSecure == true -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onShieldClick)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = host.ifBlank { if (isIncognito) "Private session" else "Protected" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (activeTab?.isFastCacheActive == true || activeTab?.isSyncingOffline == true) {
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = if (activeTab.isSyncingOffline) "SYNC" else "OFFLINE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onToggleBookmark,
                    modifier = Modifier.testTag("masthead_bookmark_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bookmark,
                        contentDescription = stringResource(R.string.cd_bookmark),
                        tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onSaveActiveSiteOffline,
                    modifier = Modifier.testTag("omnibox_save_site_button")
                ) {
                    Icon(
                        imageVector = if (activeTab?.isFastCacheActive == true) {
                            Icons.Filled.OfflinePin
                        } else {
                            Icons.Outlined.DownloadForOffline
                        },
                        contentDescription = stringResource(R.string.cd_download_site_offline),
                        tint = if (activeTab?.isFastCacheActive == true) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onReloadOrStop,
                    modifier = Modifier.testTag("omnibox_reload_button")
                ) {
                    Icon(
                        imageVector = if (activeTab?.isLoading == true) Icons.Outlined.Close else Icons.Outlined.Refresh,
                        contentDescription = stringResource(
                            if (activeTab?.isLoading == true) R.string.cd_stop else R.string.cd_reload
                        ),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onAccountClick,
                    modifier = Modifier.testTag("omnibox_account_button")
                ) {
                    val user = accountState.user
                    if (user != null) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = user.displayName.take(1).uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = stringResource(R.string.cd_account_sync),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            if (activeTab != null && activeTab.isLoading && !activeTab.isSpeedDial) {
                LinearProgressIndicator(
                    progress = { (activeTab.progress.coerceIn(5, 100)) / 100f },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            }
        }
    }
}

@Composable
private fun AddressCapsuleBar(
    activeTab: BrowserTab?,
    tabCount: Int,
    omniboxInput: String,
    isFocused: Boolean,
    isFindVisible: Boolean,
    findQuery: String,
    applyStatusBarsPadding: Boolean,
    focusRequester: FocusRequester,
    onSwitchTabByOffset: (Int) -> Unit,
    onInputChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onPreDownloadAndOpen: () -> Unit,
    onClear: () -> Unit,
    onShieldClick: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onFindPrev: () -> Unit,
    onFindNext: () -> Unit,
    onCloseFind: () -> Unit
) {
    val isIncognito = activeTab?.isIncognito == true

    Surface(
        color = if (applyStatusBarsPadding) MaterialTheme.colorScheme.surface else Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.then(if (applyStatusBarsPadding) Modifier.statusBarsPadding() else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (applyStatusBarsPadding && activeTab != null && activeTab.isLoading && !activeTab.isSpeedDial) {
                LinearProgressIndicator(
                    progress = { (activeTab.progress.coerceIn(5, 100)) / 100f },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            }

            AnimatedVisibility(visible = isFindVisible) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (findQuery.isEmpty()) {
                                Text(
                                    "Find in page…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            BasicTextField(
                                value = findQuery,
                                onValueChange = onFindQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth().testTag("find_in_page_input")
                            )
                        }
                    }
                    IconButton(onClick = onFindPrev) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                    }
                    IconButton(onClick = onFindNext) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                    }
                    IconButton(onClick = onCloseFind) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close find bar")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = when {
                        isIncognito -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.58f)
                        isFocused -> MaterialTheme.colorScheme.surface
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)
                    },
                    border = BorderStroke(
                        width = if (isFocused) 1.5.dp else 1.dp,
                        color = when {
                            isFocused -> MaterialTheme.colorScheme.primary
                            isIncognito -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("address_capsule_container")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onShieldClick,
                            modifier = Modifier.testTag("address_search_icon_button")
                        ) {
                            Icon(
                                imageVector = when {
                                    isFocused || omniboxInput.isBlank() -> Icons.Outlined.Search
                                    isIncognito -> Icons.Rounded.PrivacyTip
                                    activeTab?.isSecure == true -> Icons.Outlined.Lock
                                    else -> Icons.Outlined.Shield
                                },
                                contentDescription = stringResource(R.string.cd_shield),
                                tint = when {
                                    isFocused -> MaterialTheme.colorScheme.primary
                                    isIncognito -> MaterialTheme.colorScheme.tertiary
                                    activeTab?.isSecure == true -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        val displayText = if (isFocused) {
                            omniboxInput
                        } else {
                            val host = runCatching { Uri.parse(omniboxInput).host }.getOrNull()
                            if (!host.isNullOrBlank()) host.removePrefix("www.") else omniboxInput
                        }

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (displayText.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.omnibox_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = displayText,
                                onValueChange = onInputChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (!isFocused && displayText.isNotEmpty()) FontWeight.Medium else FontWeight.Normal
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go
                                ),
                                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    .onFocusChanged { state -> onFocusChange(state.isFocused) }
                                    .testTag("omnibox_input")
                            )
                        }

                        if (isFocused && omniboxInput.isNotEmpty()) {
                            IconButton(
                                onClick = onPreDownloadAndOpen,
                                modifier = Modifier.testTag("omnibox_predownload_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DownloadForOffline,
                                    contentDescription = stringResource(R.string.cd_predownload_site),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = onClear,
                                modifier = Modifier.testTag("omnibox_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_clear_omnibox),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else if (!isFocused && tabCount > 1) {
                            IconButton(
                                onClick = { onSwitchTabByOffset(-1) },
                                modifier = Modifier.testTag("tab_prev_step_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronLeft,
                                    contentDescription = "Previous tab",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { onSwitchTabByOffset(1) },
                                modifier = Modifier.testTag("tab_next_step_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Next tab",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (applyStatusBarsPadding) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            }
        }
    }
}

@Composable
private fun DockedCommandDeck(
    activeTab: BrowserTab?,
    tabCount: Int,
    showAddressCapsule: Boolean,
    addressCapsule: @Composable () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onReloadOrStop: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenMenu: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("browser_bottom_bar")
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            if (showAddressCapsule) {
                Spacer(Modifier.height(4.dp))
                addressCapsule()
            }

            Row(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = activeTab != null && (activeTab.canGoBack || !activeTab.isSpeedDial),
                    modifier = Modifier.testTag("nav_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onForward,
                    enabled = activeTab?.canGoForward == true,
                    modifier = Modifier.testTag("nav_forward_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = stringResource(R.string.cd_forward),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Surface(
                    onClick = onHome,
                    shape = RoundedCornerShape(14.dp),
                    color = if (activeTab?.isSpeedDial == true) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("nav_home_button")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Home,
                            contentDescription = stringResource(R.string.cd_home),
                            tint = if (activeTab?.isSpeedDial == true) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (!showAddressCapsule && activeTab != null && !activeTab.isSpeedDial) {
                    IconButton(
                        onClick = onReloadOrStop,
                        modifier = Modifier.testTag("deck_reload_button")
                    ) {
                        Icon(
                            imageVector = if (activeTab.isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                            contentDescription = stringResource(
                                if (activeTab.isLoading) R.string.cd_stop else R.string.cd_reload
                            ),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Surface(
                    onClick = onOpenTabs,
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("nav_tabs_button")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            border = BorderStroke(1.6.dp, MaterialTheme.colorScheme.onSurface),
                            color = Color.Transparent
                        ) {
                            Text(
                                text = tabCount.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onOpenMenu,
                    modifier = Modifier.testTag("nav_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = stringResource(R.string.cd_menu),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedDialWorkspace(
    activeTab: BrowserTab?,
    bookmarks: List<BookmarkEntity>,
    offlineSites: List<OfflineSiteEntity>,
    signedInSites: List<SignedInSiteRecord>,
    blockedTrackerCount: Int,
    blockedThreatCount: Int,
    accountState: AccountAuthUiState,
    updateState: UpdateState,
    onFocusSearch: () -> Unit,
    onAddShortcut: () -> Unit,
    onEditShortcut: (BookmarkEntity) -> Unit,
    onOpenWebApp: (String, String) -> Unit,
    onPinToHomeScreen: (String, String) -> Unit,
    onDeleteShortcut: (Long) -> Unit,
    onOpenBookmark: (String) -> Unit,
    onOpenOfflineSite: (OfflineSiteEntity) -> Unit,
    onOpenSignedInSite: (String) -> Unit,
    onSaveSignedInSiteOffline: (String) -> Unit,
    onRemoveSignedInSite: (String) -> Unit,
    onSyncAllOffline: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isIncognito = activeTab?.isIncognito == true
    val cachedSites = remember(offlineSites) {
        offlineSites.filter { it.localHtmlPath.isNotBlank() }
    }
    var offlineQuery by remember { mutableStateOf("") }
    val filteredSites = remember(cachedSites, offlineQuery) {
        val q = offlineQuery.trim()
        if (q.isEmpty()) cachedSites.take(10)
        else cachedSites.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.normalizedUrl.contains(q, ignoreCase = true)
        }.take(10)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 154.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
        ) {
            item(key = "workspace_header", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isIncognito) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isIncognito) Icons.Rounded.PrivacyTip else Icons.Outlined.Shield,
                                    contentDescription = null,
                                    tint = if (isIncognito) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (isIncognito) "Private Mode" else "SakeAura",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isIncognito) {
                                    "Isolated session • no history saved"
                                } else {
                                    "Protected browser & offline reader"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val user = accountState.user
                        Surface(
                            onClick = onOpenSettings,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("workspace_settings_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (user != null) {
                                    Text(
                                        text = user.displayName.take(1).uppercase(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = "Open settings",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "workspace_search_card", span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    onClick = onFocusSearch,
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)),
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("workspace_search_launcher")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.omnibox_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isIncognito) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        ) {
                            Text(
                                text = if (isIncognito) "PRIVATE" else "SAFE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isIncognito) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            if (updateState is UpdateState.UpdateAvailable || updateState is UpdateState.ReadyToInstall) {
                item(key = "update_banner", span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("update_available_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (updateState is UpdateState.UpdateAvailable) {
                                    "Update ${updateState.release.tagName} available"
                                } else {
                                    "Update ${(updateState as UpdateState.ReadyToInstall).release.tagName} ready to install"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Install",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            item(key = "protection_metrics", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WorkspaceStatTile(
                        value = blockedTrackerCount.toString(),
                        label = "Trackers",
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    WorkspaceStatTile(
                        value = blockedThreatCount.toString(),
                        label = "Blocked",
                        accent = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                    WorkspaceStatTile(
                        value = cachedSites.size.toString(),
                        label = "Saved Sites",
                        accent = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "bento_hub_header", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WorkspaceHubCard(
                            icon = Icons.Outlined.Bookmark,
                            label = "Bookmarks",
                            subtitle = if (bookmarks.isEmpty()) "Save links" else "${bookmarks.size} saved",
                            onClick = onOpenBookmarks,
                            modifier = Modifier.weight(1f)
                        )
                        WorkspaceHubCard(
                            icon = Icons.Outlined.History,
                            label = "History",
                            subtitle = "Recent visits",
                            onClick = onOpenHistory,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WorkspaceHubCard(
                            icon = Icons.Outlined.Download,
                            label = "Downloads",
                            subtitle = "Files & offline",
                            onClick = onOpenDownloads,
                            modifier = Modifier.weight(1f)
                        )
                        WorkspaceHubCard(
                            icon = Icons.Rounded.Add,
                            label = "Add Site",
                            subtitle = "Pin shortcut",
                            onClick = onAddShortcut,
                            modifier = Modifier.weight(1f).testTag("add_shortcut_button")
                        )
                    }
                }
            }

            item(key = "pinned_header", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (bookmarks.isEmpty()) "Pinned Sites" else "Pinned Sites (${bookmarks.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            if (bookmarks.isEmpty()) {
                item(key = "empty_shortcuts", span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Language,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "No pinned sites yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Add portals or docs for one-tap access.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = onAddShortcut,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("empty_add_shortcut_button")
                            ) {
                                Text("Add")
                            }
                        }
                    }
                }
            } else {
                items(bookmarks, key = { it.id }) { item ->
                    val shortHost = remember(item.url) {
                        runCatching { Uri.parse(item.url).host?.removePrefix("www.") }.getOrNull().orEmpty()
                    }
                    val badgeTone = kotlin.math.abs(item.title.hashCode()) % 3
                    val badgeBg = when (badgeTone) {
                        0 -> MaterialTheme.colorScheme.primaryContainer
                        1 -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val badgeFg = when (badgeTone) {
                        0 -> MaterialTheme.colorScheme.onPrimaryContainer
                        1 -> MaterialTheme.colorScheme.onSecondaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Surface(
                        onClick = { onOpenBookmark(item.url) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 66.dp)
                            .testTag("speed_dial_${item.title}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(badgeBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = item.title.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = badgeFg,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (shortHost.isNotBlank()) {
                                    Text(
                                        text = shortHost,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            var menuExpanded by remember { mutableStateOf(false) }
                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier.testTag("shortcut_menu_${item.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MoreVert,
                                        contentDescription = "Shortcut options",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Open as Web App") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.OpenInFull, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onOpenWebApp(item.url, item.title)
                                        },
                                        modifier = Modifier.testTag("shortcut_open_webapp_${item.id}")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Edit") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onEditShortcut(item)
                                        },
                                        modifier = Modifier.testTag("shortcut_edit_${item.id}")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Add to Home Screen") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onPinToHomeScreen(item.title, item.url)
                                        },
                                        modifier = Modifier.testTag("shortcut_pin_${item.id}")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Remove") },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onDeleteShortcut(item.id)
                                        },
                                        modifier = Modifier.testTag("remove_shortcut_${item.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!isIncognito && signedInSites.isNotEmpty()) {
                item(key = "signed_in_quick_section", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Signed-In Sites (${signedInSites.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Tap to save offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        signedInSites.forEach { record ->
                            val isSavedOffline = cachedSites.any { it.host.equals(record.host, ignoreCase = true) }
                            Surface(
                                onClick = { onOpenSignedInSite(record.url) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 60.dp)
                                    .testTag("speed_dial_signed_in_${record.host}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.VerifiedUser,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = record.title.ifBlank { record.host },
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isSavedOffline) "${record.host} • Saved offline" else record.host,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSavedOffline) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onSaveSignedInSiteOffline(record.url) },
                                        modifier = Modifier.testTag("speed_dial_save_signed_in_${record.host}")
                                    ) {
                                        Icon(
                                            imageVector = if (isSavedOffline) Icons.Filled.OfflinePin else Icons.Outlined.DownloadForOffline,
                                            contentDescription = "Save ${record.host} offline",
                                            tint = if (isSavedOffline) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveSignedInSite(record.host) },
                                        modifier = Modifier.testTag("speed_dial_remove_signed_in_${record.host}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Dismiss ${record.host}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (cachedSites.isNotEmpty()) {
                item(key = "offline_section", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Offline Library (${cachedSites.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            TextButton(
                                onClick = onSyncAllOffline,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sync All")
                            }
                        }

                        if (cachedSites.size >= 2) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (offlineQuery.isEmpty()) {
                                            Text(
                                                text = "Filter offline archives…",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        BasicTextField(
                                            value = offlineQuery,
                                            onValueChange = { offlineQuery = it },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("speed_dial_offline_search_input")
                                        )
                                    }
                                    if (offlineQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { offlineQuery = "" },
                                            modifier = Modifier.testTag("speed_dial_offline_search_clear")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Clear offline search",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredSites.isEmpty()) {
                            Text(
                                text = "No saved sites match \"$offlineQuery\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        } else {
                            filteredSites.forEach { site ->
                                Surface(
                                    onClick = { onOpenOfflineSite(site) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 58.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(MaterialTheme.colorScheme.secondaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.OfflinePin,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = site.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val pageWord = if (site.pageCount > 1) "${site.pageCount} pages" else "1 page"
                                            Text(
                                                text = "${site.host} • $pageWord • ${(site.sizeBytes / 1024L).coerceAtLeast(1L)} KB",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceStatTile(
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WorkspaceHubCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        modifier = modifier.heightIn(min = 64.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private enum class SuggestionSource {
    OFFLINE,
    BOOKMARK,
    HISTORY
}

private data class OmniboxSuggestion(
    val title: String,
    val url: String,
    val source: SuggestionSource
)

@Composable
private fun OmniboxSuggestionsOverlay(
    query: String,
    activeUrl: String?,
    activeSearchEngine: SearchEngine,
    history: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    offlineSites: List<OfflineSiteEntity>,
    anchorBottom: Boolean,
    onSelectUrl: (String) -> Unit,
    onPasteAndGo: (String) -> Unit,
    onPreDownloadUrl: (String) -> Unit,
    onSubmitQuery: () -> Unit,
    onSubmitWithEngine: (SearchEngine) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardSnippet = remember(activeUrl) {
        readClipboardSnippet(context)?.takeIf { pasted ->
            activeUrl.isNullOrBlank() || !pasted.equals(activeUrl.trim(), ignoreCase = true)
        }
    }
    val isClipboardUrl = remember(clipboardSnippet) {
        clipboardSnippet != null && OfflineCrawlerHelpers.isLikelyUrlText(clipboardSnippet)
    }

    val trimmed = query.trim()
    val suggestions = remember(trimmed, history, bookmarks, offlineSites) {
        val combined = buildList {
            offlineSites
                .filter { it.localHtmlPath.isNotBlank() }
                .forEach { add(OmniboxSuggestion(it.title, it.normalizedUrl, SuggestionSource.OFFLINE)) }
            bookmarks.forEach { add(OmniboxSuggestion(it.title, it.url, SuggestionSource.BOOKMARK)) }
            history.forEach { add(OmniboxSuggestion(it.title.ifBlank { it.url }, it.url, SuggestionSource.HISTORY)) }
        }.distinctBy { it.url }

        if (trimmed.isEmpty()) {
            combined.take(10)
        } else {
            combined.filter {
                it.title.contains(trimmed, ignoreCase = true) ||
                    it.url.contains(trimmed, ignoreCase = true)
            }.take(12)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f))
            .clickable(onClick = onDismiss)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(if (anchorBottom) Alignment.BottomCenter else Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clickable(enabled = false) {}
        ) {
            LazyColumn(
                reverseLayout = anchorBottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!clipboardSnippet.isNullOrBlank()) {
                    item(key = "clipboard_paste_and_go") {
                        Surface(
                            onClick = { onPasteAndGo(clipboardSnippet) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .padding(bottom = 4.dp)
                                .testTag("omnibox_paste_and_go_chip")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentPaste,
                                        contentDescription = if (isClipboardUrl) "Paste link and go" else "Paste text and search",
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isClipboardUrl) "Link copied — Paste & Go" else "Copied text — Paste & Search",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = clipboardSnippet,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (trimmed.isNotEmpty()) {
                    item(key = "submit_query") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                .clickable(onClick = onSubmitQuery)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("omnibox_suggestion_go"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = trimmed,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    }

                    item(key = "quick_search_switcher") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .testTag("omnibox_quick_search_switcher")
                        ) {
                            items(SearchEngine.entries, key = { it.name }) { engine ->
                                val isDefault = engine == activeSearchEngine
                                FilterChip(
                                    selected = isDefault,
                                    onClick = { onSubmitWithEngine(engine) },
                                    label = {
                                        Text(
                                            text = engine.displayName,
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("omnibox_search_engine_${engine.name}")
                                )
                            }
                        }
                    }
                }

                if (suggestions.isEmpty() && trimmed.isEmpty()) {
                    item(key = "empty_hint") {
                        Text(
                            text = "Type a website address or search query. Saved offline sites, bookmarks, and history appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 18.dp)
                        )
                    }
                } else {
                    items(suggestions, key = { "${it.source}_${it.url}" }) { item ->
                        val badgeColor = when (item.source) {
                            SuggestionSource.OFFLINE -> MaterialTheme.colorScheme.secondaryContainer
                            SuggestionSource.BOOKMARK -> MaterialTheme.colorScheme.primaryContainer
                            SuggestionSource.HISTORY -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        val iconTint = when (item.source) {
                            SuggestionSource.OFFLINE -> MaterialTheme.colorScheme.secondary
                            SuggestionSource.BOOKMARK -> MaterialTheme.colorScheme.primary
                            SuggestionSource.HISTORY -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectUrl(item.url) }
                                .padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 6.dp)
                                .testTag("omnibox_suggestion_item"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(badgeColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (item.source) {
                                        SuggestionSource.OFFLINE -> Icons.Filled.OfflinePin
                                        SuggestionSource.BOOKMARK -> Icons.Outlined.Bookmark
                                        SuggestionSource.HISTORY -> Icons.Outlined.History
                                    },
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onPreDownloadUrl(item.url) }) {
                                Icon(
                                    imageVector = Icons.Outlined.DownloadForOffline,
                                    contentDescription = "Save page offline",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutDialog(
    initialTitle: String,
    initialUrl: String,
    isEditing: Boolean,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit shortcut" else "Add shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_title_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL") },
                    placeholder = { Text("example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, url) },
                enabled = url.isNotBlank(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("shortcut_save_button")
            ) {
                Text(if (isEditing) "Save" else "Add")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun GeckoBrowserCanvas(
    session: GeckoSession,
    modifier: Modifier = Modifier
) {
    var viewRef by remember { mutableStateOf<GeckoView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            viewRef?.releaseSession()
        }
    }

    AndroidView(
        modifier = modifier.testTag("geckoview_canvas"),
        factory = { context ->
            GeckoView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                overScrollMode = android.view.View.OVER_SCROLL_NEVER
                setSession(session)
                viewRef = this
            }
        },
        update = { view ->
            if (view.session !== session) {
                view.setSession(session)
            }
        }
    )
}

private fun readClipboardSnippet(context: Context): String? {
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        if (!cm.hasPrimaryClip()) return null
        val desc = cm.primaryClipDescription ?: return null
        val hasText = desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
        if (!hasText) return null
        val raw = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        raw.takeIf { it.isNotBlank() && it.length <= 2048 }
    }.getOrNull()
}

@Composable
private fun IncognitoLockOverlay(
    onUnlockClick: () -> Unit,
    onOpenNormalTab: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .testTag("incognito_lock_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 4.dp,
            modifier = Modifier.widthIn(max = 380.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Incognito tabs locked",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
                Text(
                    text = "Incognito Tabs Locked",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Verify your fingerprint, face, or device PIN to view private browsing tabs.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = onUnlockClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("incognito_unlock_button")
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock Incognito")
                }
                TextButton(
                    onClick = onOpenNormalTab,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("incognito_open_normal_button")
                ) {
                    Text("Open Normal Tab")
                }
            }
        }
    }
}


