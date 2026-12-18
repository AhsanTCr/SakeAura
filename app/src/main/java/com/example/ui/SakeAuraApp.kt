package com.example.ui

import android.Manifest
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.auth.AccountAuthUiState
import com.example.browser.BrowserTab
import com.example.browser.BrowserViewModel
import com.example.data.BookmarkEntity
import com.example.data.BrowserPreferences
import com.example.data.OfflineSiteEntity
import com.example.shield.SheildlenzPolicyBridge
import com.example.updater.UpdateState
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
    val androidPermRequest by viewModel.androidPermissionRequest.collectAsStateWithLifecycle()
    val contentPermRequest by viewModel.contentPermissionRequest.collectAsStateWithLifecycle()

    var activeSheet by remember { mutableStateOf(ActiveSheet.NONE) }
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        viewModel.onAndroidPermissionsResult(allGranted)
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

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

    val activeTab = uiState.activeTab

    BackHandler(enabled = activeSheet != ActiveSheet.NONE || uiState.contextElement != null || (activeTab != null && !activeTab.isSpeedDial)) {
        when {
            uiState.contextElement != null -> viewModel.dismissContextMenu()
            activeSheet != ActiveSheet.NONE -> activeSheet = ActiveSheet.NONE
            else -> viewModel.goBack()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (!uiState.isFullScreen) {
                OmniboxTopBar(
                    activeTab = activeTab,
                    accountState = accountState,
                    omniboxInput = uiState.omniboxInput,
                    isFocused = uiState.isOmniboxFocused,
                    isFindVisible = uiState.isFindBarVisible,
                    findQuery = uiState.findInPageQuery,
                    onInputChange = viewModel::updateOmniboxInput,
                    onFocusChange = viewModel::setOmniboxFocused,
                    onSubmit = {
                        focusManager.clearFocus()
                        viewModel.submitOmnibox(uiState.omniboxInput)
                    },
                    onPreDownloadAndOpen = {
                        focusManager.clearFocus()
                        viewModel.preDownloadAndOpen(uiState.omniboxInput)
                    },
                    onSaveActiveSiteOffline = viewModel::downloadOrSyncActiveSite,
                    onClear = { viewModel.updateOmniboxInput("") },
                    onReloadOrStop = viewModel::reloadOrStop,
                    onShieldClick = { activeSheet = ActiveSheet.SETTINGS },
                    onAccountClick = { activeSheet = ActiveSheet.SETTINGS },
                    onFindQueryChange = { q -> viewModel.updateFindQuery(q, findNext = true) },
                    onFindPrev = { viewModel.updateFindQuery(uiState.findInPageQuery, findNext = false) },
                    onFindNext = { viewModel.updateFindQuery(uiState.findInPageQuery, findNext = true) },
                    onCloseFind = viewModel::toggleFindBar
                )
            }
        },
        bottomBar = {
            if (!uiState.isFullScreen) {
                BrowserBottomBar(
                    activeTab = activeTab,
                    tabCount = uiState.tabs.size,
                    onBack = viewModel::goBack,
                    onForward = viewModel::goForward,
                    onHome = viewModel::navigateHome,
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
        ) {
            if (activeTab == null || activeTab.isSpeedDial) {
                SpeedDialWorkspace(
                    activeTab = activeTab,
                    bookmarks = bookmarks,
                    offlineSites = offlineSites,
                    preferences = preferences,
                    companionStatus = uiState.companionStatus,
                    updateState = updateState,
                    onOpenBookmark = { url -> viewModel.loadUrlInTab(activeTab?.id ?: return@SpeedDialWorkspace, url) },
                    onOpenOfflineSite = viewModel::openOfflineSite,
                    onSyncAllOffline = viewModel::syncAllOfflineSites,
                    onOpenSettings = { activeSheet = ActiveSheet.SETTINGS }
                )
            } else {
                val activeSession = viewModel.getSessionForTab(activeTab.id)
                if (activeSession != null) {
                    GeckoBrowserCanvas(
                        session = activeSession,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    contentPermRequest?.let { req ->
        AlertDialog(
            onDismissRequest = { viewModel.onContentPermissionDecision(false) },
            title = { Text("Site Permission Request") },
            text = { Text("${req.host} requests access to ${req.permissionTypeLabel}.") },
            confirmButton = {
                Button(onClick = { viewModel.onContentPermissionDecision(true) }) {
                    Text("Allow")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onContentPermissionDecision(false) }) {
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
            onSelectTab = { id ->
                viewModel.selectTab(id)
                activeSheet = ActiveSheet.NONE
            },
            onCloseTab = viewModel::closeTab,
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
                onToggleBookmark = viewModel::toggleCurrentBookmark,
                onSaveSiteOffline = viewModel::downloadOrSyncActiveSite,
                onToggleDesktopMode = viewModel::toggleDesktopMode,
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
            onDeleteBookmark = viewModel::deleteBookmark,
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
        ActiveSheet.HISTORY -> HistorySheet(
            history = history,
            onOpenUrl = { url -> activeTab?.let { viewModel.loadUrlInTab(it.id, url) } },
            onDeleteItem = viewModel::deleteHistoryItem,
            onClearAll = viewModel::clearHistory,
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
        ActiveSheet.DOWNLOADS -> DownloadsSheet(
            downloads = downloads,
            offlineSites = offlineSites,
            onOpenDownload = viewModel::openDownload,
            onDeleteDownload = viewModel::deleteDownload,
            onOpenOfflineSite = viewModel::openOfflineSite,
            onSyncAllOffline = viewModel::syncAllOfflineSites,
            onDeleteOfflineSite = viewModel::deleteOfflineSite,
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
        ActiveSheet.SETTINGS -> SettingsSheet(
            activeUrl = activeTab?.url?.takeIf { !activeTab.isSpeedDial },
            accountState = accountState,
            preferences = preferences,
            offlineSites = offlineSites,
            bundleProgress = offlineBundleProgress,
            companionStatus = uiState.companionStatus,
            updateState = updateState,
            onSignInGoogle = { viewModel.signInWithGoogle(context) },
            onSyncAccountNow = { viewModel.syncCloudDataNow(silent = false) },
            onSignOutAccount = viewModel::signOutAccount,
            onSelectSearchEngine = viewModel::setSearchEngine,
            onToggleDesktopDefault = viewModel::setDesktopModeByDefault,
            onToggleAutoCheckUpdates = viewModel::setAutoCheckUpdates,
            onToggleAutoCacheRepeat = viewModel::setAutoCacheRepeatVisits,
            onToggleOfflineFullBundle = viewModel::setOfflineFullBundle,
            onDownloadFullPage = viewModel::downloadFullPageFromSettings,
            onDownloadAllSpeedDials = viewModel::downloadAllSpeedDialSites,
            onSyncAllOffline = viewModel::syncAllOfflineSites,
            onClearOfflineCache = viewModel::clearAllOfflineCache,
            onCheckUpdates = viewModel::checkForUpdatesManually,
            onDownloadUpdate = viewModel::downloadUpdate,
            onInstallReadyUpdate = viewModel::installReadyUpdate,
            onDismiss = { activeSheet = ActiveSheet.NONE }
        )
    }
}

@Composable
private fun OmniboxTopBar(
    activeTab: BrowserTab?,
    accountState: AccountAuthUiState,
    omniboxInput: String,
    isFocused: Boolean,
    isFindVisible: Boolean,
    findQuery: String,
    onInputChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onPreDownloadAndOpen: () -> Unit,
    onSaveActiveSiteOffline: () -> Unit,
    onClear: () -> Unit,
    onReloadOrStop: () -> Unit,
    onShieldClick: () -> Unit,
    onAccountClick: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onFindPrev: () -> Unit,
    onFindNext: () -> Unit,
    onCloseFind: () -> Unit
) {
    val isIncognito = activeTab?.isIncognito == true
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (isIncognito) {
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onShieldClick,
                            modifier = Modifier.testTag("omnibox_shield_button")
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
                                    activeTab?.isSecure == true || activeTab?.isSpeedDial == true ->
                                        MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(20.dp)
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
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go
                                ),
                                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                                modifier = Modifier
                                    .fillMaxWidth()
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
                                    tint = MaterialTheme.colorScheme.secondary,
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
                        } else if (activeTab != null && !activeTab.isSpeedDial) {
                            IconButton(
                                onClick = onSaveActiveSiteOffline,
                                modifier = Modifier.testTag("omnibox_save_site_button")
                            ) {
                                Icon(
                                    imageVector = if (activeTab.isFastCacheActive) {
                                        Icons.Filled.OfflinePin
                                    } else {
                                        Icons.Outlined.DownloadForOffline
                                    },
                                    contentDescription = stringResource(R.string.cd_download_site_offline),
                                    tint = if (activeTab.isFastCacheActive) {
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
                                    imageVector = if (activeTab.isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                                    contentDescription = stringResource(
                                        if (activeTab.isLoading) R.string.cd_stop else R.string.cd_reload
                                    ),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                if (!isFocused) {
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = onAccountClick,
                        modifier = Modifier.testTag("omnibox_account_button")
                    ) {
                        val user = accountState.user
                        if (user != null) {
                            Box(contentAlignment = Alignment.Center) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = user.displayName.take(1).uppercase(),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondary)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AccountCircle,
                                contentDescription = stringResource(R.string.cd_account_sync),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }

            if (activeTab != null && !activeTab.isSpeedDial && (activeTab.isFastCacheActive || activeTab.isSyncingOffline)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activeTab.isSyncingOffline) {
                            "Fast Cache Active • Syncing latest page..."
                        } else {
                            "Fast Offline Cache • Synced"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            AnimatedVisibility(visible = isFindVisible) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (findQuery.isEmpty()) {
                                Text("Find in page...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

            if (activeTab != null && activeTab.isLoading && !activeTab.isSpeedDial) {
                LinearProgressIndicator(
                    progress = { (activeTab.progress.coerceIn(5, 100)) / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            } else {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

@Composable
private fun BrowserBottomBar(
    activeTab: BrowserTab?,
    tabCount: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenMenu: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.surfaceVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = activeTab != null && (activeTab.canGoBack || !activeTab.isSpeedDial),
                    modifier = Modifier.testTag("nav_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
                IconButton(
                    onClick = onForward,
                    enabled = activeTab?.canGoForward == true,
                    modifier = Modifier.testTag("nav_forward_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = stringResource(R.string.cd_forward))
                }
                IconButton(
                    onClick = onHome,
                    modifier = Modifier.testTag("nav_home_button")
                ) {
                    Icon(Icons.Outlined.Home, contentDescription = stringResource(R.string.cd_home))
                }
                Surface(
                    onClick = onOpenTabs,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("nav_tabs_button")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            border = BorderStroke(1.8.dp, MaterialTheme.colorScheme.onSurface),
                            color = Color.Transparent
                        ) {
                            Text(
                                text = tabCount.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onOpenMenu,
                    modifier = Modifier.testTag("nav_menu_button")
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.cd_menu))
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
    preferences: BrowserPreferences,
    companionStatus: SheildlenzPolicyBridge.CompanionStatus,
    updateState: UpdateState,
    onOpenBookmark: (String) -> Unit,
    onOpenOfflineSite: (OfflineSiteEntity) -> Unit,
    onSyncAllOffline: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isIncognito = activeTab?.isIncognito == true
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.background
    val cachedSites = remember(offlineSites) {
        offlineSites.filter { it.localHtmlPath.isNotBlank() && (it.isPinnedOffline || it.visitCount >= 2) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primary.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.12f),
                        radius = size.width * 0.75f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondary.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.36f),
                        radius = size.width * 0.6f
                    )
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ),
                border = BorderStroke(
                    1.dp,
                    if (isIncognito) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isIncognito) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isIncognito) Icons.Rounded.PrivacyTip else Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (isIncognito) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isIncognito) "Incognito Shield Active" else "SakeAura Browser",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                text = "GeckoView Engine • Hidden-Proxy, Nudify & SafeSearch Locked",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShieldMetricPill(
                            label = "${preferences.blockedThreatCount} Blocked",
                            modifier = Modifier.weight(1f)
                        )
                        ShieldMetricPill(
                            label = preferences.searchEngine.displayName,
                            modifier = Modifier.weight(1.4f)
                        )
                    }
                    if (companionStatus.isSignatureTrusted) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Sheildlenz Companion Verified (${companionStatus.syncedDomainCount} synced rules)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            if (updateState is UpdateState.UpdateAvailable || updateState is UpdateState.ReadyToInstall) {
                Spacer(Modifier.height(12.dp))
                Card(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth().testTag("update_available_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (updateState is UpdateState.UpdateAvailable) {
                                "Update ${updateState.release.tagName} available — tap to verify & install"
                            } else {
                                "Update ${(updateState as UpdateState.ReadyToInstall).release.tagName} verified & ready — tap to install"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (cachedSites.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Fast Offline & Repeat Sites",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    TextButton(onClick = onSyncAllOffline, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Sync All")
                    }
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(cachedSites.take(10), key = { it.normalizedUrl }) { site ->
                        Card(
                            onClick = { onOpenOfflineSite(site) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.10f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                            modifier = Modifier.width(156.dp).heightIn(min = 68.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = site.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${site.visitCount} visits • Offline Synced",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.speed_dial_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(12.dp))

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(bookmarks.take(12), key = { it.id }) { item ->
                    Card(
                        onClick = { onOpenBookmark(item.url) },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp)
                            .testTag("speed_dial_${item.title}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = item.title.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldMetricPill(label: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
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
