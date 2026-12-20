package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import android.net.Uri
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.auth.AccountAuthUiState
import com.example.browser.BrowserTab
import com.example.browser.OfflineBundleProgress
import com.example.browser.PendingContextElement
import com.example.data.AppThemeMode
import com.example.data.BookmarkEntity
import com.example.data.BrowserPreferences
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.data.HistoryGroupingHelper
import com.example.data.OfflineSiteEntity
import com.example.data.SavedOfflinePage
import com.example.data.SpeedProfile
import com.example.data.TabsFilter
import com.example.shield.SearchEngine
import com.example.shield.SheildlenzPolicyBridge
import com.example.updater.ReleaseMetadata
import com.example.updater.UpdateState
import java.text.DateFormat
import java.util.Date

enum class ActiveSheet {
    NONE,
    TABS,
    MENU,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    SETTINGS,
    SITE_INFO
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabsBottomSheet(
    tabs: List<BrowserTab>,
    activeTabId: String,
    recentlyClosedCount: Int,
    maskIncognitoDetails: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseAllTabs: (TabsFilter) -> Unit,
    onReopenClosedTab: () -> Unit,
    onNewTab: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf(TabsFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showConfirmCloseAll by remember { mutableStateOf(false) }

    val normalCount = remember(tabs) { tabs.count { !it.isIncognito } }
    val incognitoCount = remember(tabs) { tabs.count { it.isIncognito } }

    val filterTabs = remember(tabs, selectedFilter) {
        when (selectedFilter) {
            TabsFilter.ALL -> tabs
            TabsFilter.NORMAL -> tabs.filter { !it.isIncognito }
            TabsFilter.INCOGNITO -> tabs.filter { it.isIncognito }
        }
    }

    val visibleTabs = remember(filterTabs, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            filterTabs
        } else {
            filterTabs.filter {
                it.title.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true)
            }
        }
    }

    if (showConfirmCloseAll) {
        val targetLabel = when (selectedFilter) {
            TabsFilter.ALL -> "all ${filterTabs.size} tab(s)"
            TabsFilter.NORMAL -> "all ${filterTabs.size} normal tab(s)"
            TabsFilter.INCOGNITO -> "all ${filterTabs.size} Incognito tab(s)"
        }
        AlertDialog(
            onDismissRequest = { showConfirmCloseAll = false },
            title = { Text("Close tabs?") },
            text = { Text("This will close $targetLabel. Normal pages can still be reopened.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmCloseAll = false
                        onCloseAllTabs(selectedFilter)
                        if (selectedFilter == TabsFilter.ALL) onDismiss()
                    },
                    modifier = Modifier.testTag("tabs_confirm_close_all_button")
                ) {
                    Text("Close All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmCloseAll = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.tabs_title) + " (${tabs.size})",
                    style = MaterialTheme.typography.headlineSmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onNewTab(true) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("new_incognito_tab_button")
                    ) {
                        Icon(Icons.Rounded.PrivacyTip, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Incognito")
                    }
                    Button(
                        onClick = { onNewTab(false) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("new_tab_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Tab")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == TabsFilter.ALL,
                    onClick = { selectedFilter = TabsFilter.ALL },
                    label = { Text("All (${tabs.size})", maxLines = 1) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("tabs_filter_all")
                )
                FilterChip(
                    selected = selectedFilter == TabsFilter.NORMAL,
                    onClick = { selectedFilter = TabsFilter.NORMAL },
                    label = { Text("Normal ($normalCount)", maxLines = 1) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("tabs_filter_normal")
                )
                FilterChip(
                    selected = selectedFilter == TabsFilter.INCOGNITO,
                    onClick = { selectedFilter = TabsFilter.INCOGNITO },
                    label = { Text("Incognito ($incognitoCount)", maxLines = 1) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("tabs_filter_incognito")
                )
            }

            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search open tabs…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear tab search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tabs_search_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedFilter == TabsFilter.INCOGNITO) {
                        "Incognito tabs keep the same strict safety shields."
                    } else {
                        "Showing ${visibleTabs.size} tab(s)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (filterTabs.isNotEmpty()) {
                    TextButton(
                        onClick = { showConfirmCloseAll = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tabs_close_all_button")
                    ) {
                        Text(
                            text = when (selectedFilter) {
                                TabsFilter.ALL -> "Close All"
                                TabsFilter.NORMAL -> "Close Normal"
                                TabsFilter.INCOGNITO -> "Close Incognito"
                            },
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (recentlyClosedCount > 0) {
                FilledTonalButton(
                    onClick = {
                        onReopenClosedTab()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("reopen_closed_tab_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Undo,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Reopen closed tab ($recentlyClosedCount)")
                }
                Spacer(Modifier.height(8.dp))
            }

            if (visibleTabs.isEmpty()) {
                Text(
                    text = when {
                        searchQuery.isNotBlank() -> "No open tabs match \"$searchQuery\"."
                        selectedFilter == TabsFilter.INCOGNITO -> "No Incognito tabs open."
                        else -> "No normal tabs open."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleTabs, key = { it.id }) { tab ->
                        val isSelected = tab.id == activeTabId
                        Card(
                            onClick = { onSelectTab(tab.id) },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                }
                            ),
                            border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tab_card_${tab.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (tab.isIncognito) Icons.Rounded.PrivacyTip else Icons.Outlined.Shield,
                                    contentDescription = null,
                                    tint = if (tab.isIncognito) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    val hideDetails = tab.isIncognito && maskIncognitoDetails
                                    Text(
                                        text = when {
                                            hideDetails -> "Locked Incognito Tab"
                                            else -> tab.title.ifBlank { "Speed Dial" }
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            hideDetails -> "Unlock with fingerprint or PIN to view"
                                            else -> tab.url.ifBlank {
                                                if (tab.isIncognito) "Incognito Shield Home" else "Speed Dial Workspace"
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onCloseTab(tab.id) },
                                    modifier = Modifier.testTag("close_tab_${tab.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.cd_close_tab),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(
    activeTab: BrowserTab?,
    accountState: AccountAuthUiState,
    isBookmarked: Boolean,
    isImmersiveMode: Boolean,
    onToggleBookmark: () -> Unit,
    onSaveSiteOffline: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onToggleImmersive: () -> Unit,
    onOpenReaderMode: () -> Unit,
    onOpenOfflinePages: () -> Unit,
    onPinToHomeScreen: (String, String) -> Unit,
    onSaveAsPdf: () -> Unit,
    onOpenPdfPicker: () -> Unit,
    onFindInPage: () -> Unit,
    onShare: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Surface(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("menu_account_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccountCircle,
                        contentDescription = null,
                        tint = if (accountState.user != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = accountState.user?.displayName ?: "Sign in to SakeAura",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = accountState.user?.email?.takeIf { it.isNotBlank() }
                                ?: "Sync bookmarks & offline sites with Google",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (accountState.user != null) "Sync" else "Sign in",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MenuQuickAction(
                    icon = if (isBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                    label = if (isBookmarked) "Saved" else "Bookmark",
                    enabled = activeTab != null && !activeTab.isSpeedDial,
                    modifier = Modifier.weight(1f).testTag("menu_bookmark_action"),
                    onClick = { onToggleBookmark(); onDismiss() }
                )
                MenuQuickAction(
                    icon = Icons.Outlined.DownloadForOffline,
                    label = "Save Site",
                    enabled = activeTab != null && !activeTab.isSpeedDial,
                    modifier = Modifier.weight(1f).testTag("menu_save_offline_action"),
                    onClick = { onSaveSiteOffline(); onDismiss() }
                )
                MenuQuickAction(
                    icon = Icons.Outlined.DesktopWindows,
                    label = if (activeTab?.isDesktopMode == true) "Mobile" else "Desktop",
                    enabled = activeTab != null,
                    modifier = Modifier.weight(1f).testTag("menu_desktop_action"),
                    onClick = { onToggleDesktopMode(); onDismiss() }
                )
                MenuQuickAction(
                    icon = Icons.Outlined.Search,
                    label = "Find",
                    enabled = activeTab != null && !activeTab.isSpeedDial,
                    modifier = Modifier.weight(1f).testTag("menu_find_action"),
                    onClick = { onFindInPage(); onDismiss() }
                )
                MenuQuickAction(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    enabled = activeTab != null && !activeTab.isSpeedDial,
                    modifier = Modifier.weight(1f).testTag("menu_share_action"),
                    onClick = { onShare(); onDismiss() }
                )
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(6.dp))

            MenuListRow(
                icon = if (isImmersiveMode) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                title = if (isImmersiveMode) "Exit Full Screen" else "Full Screen (App Mode)",
                tag = "menu_toggle_fullscreen",
                onClick = { onToggleImmersive(); onDismiss() }
            )
            if (activeTab != null && !activeTab.isSpeedDial) {
                MenuListRow(
                    icon = Icons.Outlined.MenuBook,
                    title = "Reader Mode",
                    tag = "menu_reader_mode_action",
                    onClick = { onOpenReaderMode(); onDismiss() }
                )
            }
            if (activeTab != null && activeTab.isFastCacheActive) {
                MenuListRow(
                    icon = Icons.AutoMirrored.Outlined.List,
                    title = "Saved Offline Pages",
                    tag = "menu_saved_offline_pages_action",
                    onClick = { onOpenOfflinePages(); onDismiss() }
                )
            }
            if (activeTab != null && !activeTab.isSpeedDial && activeTab.url.startsWith("http", ignoreCase = true)) {
                MenuListRow(
                    icon = Icons.Outlined.AddToHomeScreen,
                    title = "Add to Home Screen",
                    tag = "menu_pin_home_screen",
                    onClick = {
                        onPinToHomeScreen(activeTab.title, activeTab.url)
                        onDismiss()
                    }
                )
            }
            if (activeTab != null && !activeTab.isSpeedDial && activeTab.url.isNotBlank()) {
                MenuListRow(
                    icon = Icons.Outlined.PictureAsPdf,
                    title = "Save Page as PDF",
                    tag = "menu_save_pdf_action",
                    onClick = { onSaveAsPdf(); onDismiss() }
                )
            }
            MenuListRow(
                icon = Icons.Outlined.PictureAsPdf,
                title = "Open PDF Document",
                tag = "menu_open_pdf",
                onClick = { onOpenPdfPicker(); onDismiss() }
            )
            MenuListRow(Icons.Outlined.Bookmark, "Bookmarks & Speed Dial", "menu_open_bookmarks", onOpenBookmarks)
            MenuListRow(Icons.Outlined.History, "Browsing History", "menu_open_history", onOpenHistory)
            MenuListRow(Icons.Outlined.Download, "Downloads & Offline Sites", "menu_open_downloads", onOpenDownloads)
            MenuListRow(Icons.Outlined.Settings, "Settings & Self-Updater", "menu_open_settings", onOpenSettings)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MenuQuickAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.7f else 0.3f),
        modifier = modifier.heightIn(min = 64.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MenuListRow(
    icon: ImageVector,
    title: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextElementSheet(
    element: PendingContextElement,
    onDownloadUrl: (String, String?) -> Unit,
    onPreDownloadSite: (String) -> Unit,
    onOpenNewTab: (String, Boolean) -> Unit,
    onCopyUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            val headerTitle = element.title?.takeIf { it.isNotBlank() }
                ?: element.altText?.takeIf { it.isNotBlank() }
                ?: element.linkUri
                ?: element.srcUri
                ?: "Page Element"
            Text(
                text = headerTitle,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))

            element.srcUri?.let { src ->
                MenuListRow(
                    icon = Icons.Outlined.Download,
                    title = "Download Image / Media",
                    tag = "context_download_image"
                ) {
                    onDownloadUrl(src, null)
                    onDismiss()
                }
            }
            element.linkUri?.let { link ->
                MenuListRow(
                    icon = Icons.Outlined.Download,
                    title = "Download Linked File",
                    tag = "context_download_link"
                ) {
                    onDownloadUrl(link, null)
                    onDismiss()
                }
                MenuListRow(
                    icon = Icons.Outlined.DownloadForOffline,
                    title = "Pre-download & Open Site Offline",
                    tag = "context_predownload_site"
                ) {
                    onPreDownloadSite(link)
                    onDismiss()
                }
                MenuListRow(
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    title = "Open in New Tab",
                    tag = "context_open_new_tab"
                ) {
                    onOpenNewTab(link, false)
                    onDismiss()
                }
                MenuListRow(
                    icon = Icons.Rounded.PrivacyTip,
                    title = "Open in Incognito Shield Tab",
                    tag = "context_open_incognito_tab"
                ) {
                    onOpenNewTab(link, true)
                    onDismiss()
                }
                MenuListRow(
                    icon = Icons.Outlined.ContentCopy,
                    title = "Copy Link Address",
                    tag = "context_copy_link"
                ) {
                    onCopyUrl(link)
                    onDismiss()
                }
            } ?: element.srcUri?.let { src ->
                MenuListRow(
                    icon = Icons.Outlined.ContentCopy,
                    title = "Copy Media URL",
                    tag = "context_copy_src"
                ) {
                    onCopyUrl(src)
                    onDismiss()
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    bookmarks: List<BookmarkEntity>,
    onOpenUrl: (String) -> Unit,
    onPreDownloadUrl: (String) -> Unit,
    onPinToHomeScreen: (String, String) -> Unit,
    onExportHtml: () -> Unit,
    onImportHtml: () -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.bookmarks_title), style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onImportHtml,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bookmarks_import_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Upload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Import")
                    }
                    TextButton(
                        onClick = onExportHtml,
                        enabled = bookmarks.isNotEmpty(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bookmarks_export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Export")
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (bookmarks.isEmpty()) {
                Text(
                    "No saved bookmarks yet. You can also import an HTML bookmarks file.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                    items(bookmarks, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clickable { onOpenUrl(item.url); onDismiss() }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onPinToHomeScreen(item.title, item.url); onDismiss() }) {
                                Icon(Icons.Outlined.AddToHomeScreen, contentDescription = "Add to home screen", modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { onPreDownloadUrl(item.url); onDismiss() }) {
                                Icon(Icons.Outlined.DownloadForOffline, contentDescription = "Pre-download & open offline", modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { onDeleteBookmark(item.id) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Remove bookmark", modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySheet(
    history: List<HistoryEntity>,
    onOpenUrl: (String) -> Unit,
    onPreDownloadUrl: (String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredHistory = remember(history, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            history
        } else {
            history.filter {
                it.title.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.history_title), style = MaterialTheme.typography.headlineSmall)
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClearAll, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Clear All")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search history or URL...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_search_input")
            )
            Spacer(Modifier.height(10.dp))
            if (filteredHistory.isEmpty()) {
                Text(
                    text = if (history.isEmpty()) "No history recorded." else "No matching history or URLs found.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                val groupedHistory = remember(filteredHistory) {
                    HistoryGroupingHelper.groupHistoryByDate(filteredHistory)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                    groupedHistory.forEach { (bucket, entries) ->
                        item(key = "history_header_${bucket.name}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = bucket.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("history_section_${bucket.name.lowercase()}")
                                )
                                Text(
                                    text = "(${entries.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                        items(entries, key = { it.id }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable { onOpenUrl(entry.url); onDismiss() }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title.ifBlank { entry.url },
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onPreDownloadUrl(entry.url); onDismiss() },
                                    modifier = Modifier.testTag("history_download_${entry.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DownloadForOffline,
                                        contentDescription = "Save page offline",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(onClick = { onDeleteItem(entry.id) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = "Delete history entry",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsSheet(
    downloads: List<DownloadEntity>,
    offlineSites: List<OfflineSiteEntity>,
    onOpenDownload: (DownloadEntity) -> Unit,
    onCancelDownload: (Long) -> Unit,
    onRetryDownload: (DownloadEntity) -> Unit,
    onDeleteDownload: (Long) -> Unit,
    onOpenPdfPicker: () -> Unit,
    onOpenOfflineSite: (OfflineSiteEntity) -> Unit,
    onOpenOfflinePages: (OfflineSiteEntity) -> Unit,
    onPinToHomeScreen: (String, String) -> Unit,
    onSyncAllOffline: () -> Unit,
    onDeleteOfflineSite: (OfflineSiteEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedSection by remember { mutableIntStateOf(0) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Downloads & Offline", style = MaterialTheme.typography.headlineSmall)
                if (selectedSection == 0) {
                    TextButton(
                        onClick = { onOpenPdfPicker(); onDismiss() },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("downloads_open_pdf_button")
                    ) {
                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open PDF")
                    }
                } else if (offlineSites.isNotEmpty()) {
                    TextButton(
                        onClick = onSyncAllOffline,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("sync_all_offline_button")
                    ) {
                        Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sync All")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedSection == 0,
                    onClick = { selectedSection = 0 },
                    label = { Text("Files (${downloads.size})") },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("downloads_files_tab")
                )
                FilterChip(
                    selected = selectedSection == 1,
                    onClick = { selectedSection = 1 },
                    label = { Text("Offline Sites (${offlineSites.size})") },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("downloads_offline_tab")
                )
            }
            Spacer(Modifier.height(10.dp))

            if (selectedSection == 0) {
                if (downloads.isEmpty()) {
                    Text("No downloaded files yet. Saved files go to Downloads/SakeAura.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                        items(downloads, key = { it.id }) { dl ->
                            val isPdf = dl.mimeType.contains("pdf", ignoreCase = true) ||
                                dl.fileName.endsWith(".pdf", ignoreCase = true)
                            val isDownloading = dl.status == "DOWNLOADING"
                            val isCompleted = dl.status == "COMPLETED"
                            val canRetry = dl.status == "FAILED" || dl.status == "CANCELLED"
                            val hasTotal = dl.totalBytes > 0L
                            val progress = if (hasTotal) {
                                (dl.downloadedBytes.toFloat() / dl.totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            val statusColor = when (dl.status) {
                                "COMPLETED" -> MaterialTheme.colorScheme.secondary
                                "FAILED" -> MaterialTheme.colorScheme.error
                                "DOWNLOADING" -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val sizeLabel = if (hasTotal) {
                                "${formatTransferBytes(dl.downloadedBytes)} / ${formatTransferBytes(dl.totalBytes)}"
                            } else {
                                formatTransferBytes(dl.downloadedBytes)
                            }
                            val statusLine = buildString {
                                append(
                                    when (dl.status) {
                                        "DOWNLOADING" -> if (hasTotal) "${(progress * 100f).toInt()}%" else "Downloading"
                                        "COMPLETED" -> "Completed"
                                        "CANCELLED" -> "Cancelled"
                                        "FAILED" -> "Failed"
                                        else -> dl.status
                                    }
                                )
                                append(" • ")
                                append(sizeLabel)
                                if (isCompleted && isPdf) append(" • Tap to view PDF")
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = isCompleted) { onOpenDownload(dl) }
                                    .padding(vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isPdf) Icons.Outlined.PictureAsPdf else Icons.Outlined.Download,
                                        contentDescription = null,
                                        tint = if (isPdf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dl.fileName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = statusLine,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isDownloading) {
                                        IconButton(
                                            onClick = { onCancelDownload(dl.id) },
                                            modifier = Modifier.testTag("cancel_download_${dl.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Cancel download",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    } else if (canRetry && dl.sourceUrl.isNotBlank()) {
                                        IconButton(
                                            onClick = { onRetryDownload(dl) },
                                            modifier = Modifier.testTag("retry_download_${dl.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Refresh,
                                                contentDescription = "Retry download",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteDownload(dl.id) },
                                        modifier = Modifier.testTag("delete_download_${dl.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Remove download record",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (isDownloading) {
                                    Spacer(Modifier.height(4.dp))
                                    if (hasTotal) {
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 34.dp, end = 8.dp)
                                                .testTag("download_progress_${dl.id}")
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 34.dp, end = 8.dp)
                                                .testTag("download_progress_${dl.id}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (offlineSites.isEmpty()) {
                    Text(
                        "No saved pages yet. Tap the download icon in the address bar or use Settings to save pages for instant app-like offline opening. Sync runs only when you tap Sync.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                    LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                        items(offlineSites, key = { it.normalizedUrl }) { site ->
                            val syncText = if (site.lastSyncedAt > 0L) {
                                "Synced ${fmt.format(Date(site.lastSyncedAt))}"
                            } else {
                                "Tracked (${site.visitCount} visit)"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable { onOpenOfflineSite(site); onDismiss() }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(site.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val sizeLabel = if (site.sizeBytes >= 1024L * 1024L) {
                                        String.format(java.util.Locale.US, "%.1f MB", site.sizeBytes / (1024f * 1024f))
                                    } else {
                                        "${(site.sizeBytes / 1024L).coerceAtLeast(1L)} KB"
                                    }
                                    val pageLabel = if (site.pageCount > 1) "${site.pageCount} pages" else "1 page"
                                    val authBadge = if (site.isAuthenticatedSnapshot) " • Signed-in" else ""
                                    Text(
                                        text = "$pageLabel • $sizeLabel$authBadge • $syncText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (site.isAuthenticatedSnapshot) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onOpenOfflinePages(site); onDismiss() },
                                    modifier = Modifier.testTag("offline_site_pages_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.List,
                                        contentDescription = "Browse saved pages",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(onClick = { onPinToHomeScreen(site.title, site.normalizedUrl); onDismiss() }) {
                                    Icon(Icons.Outlined.AddToHomeScreen, contentDescription = "Add to home screen", modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { onDeleteOfflineSite(site) }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Remove offline site", modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    activeUrl: String?,
    accountState: AccountAuthUiState,
    preferences: BrowserPreferences,
    offlineSites: List<OfflineSiteEntity>,
    bundleProgress: OfflineBundleProgress,
    liveSessionCount: Int,
    hibernatedTabCount: Int,
    isLowRamDevice: Boolean,
    companionStatus: SheildlenzPolicyBridge.CompanionStatus,
    updateState: UpdateState,
    onSignInGoogle: () -> Unit,
    onSyncAccountNow: () -> Unit,
    onSignOutAccount: () -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSelectSpeedProfile: (SpeedProfile) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onToggleBottomAddressBar: (Boolean) -> Unit,
    onToggleDarkWebPages: (Boolean) -> Unit,
    onToggleLockIncognito: (Boolean) -> Unit,
    onClearBrowsingData: () -> Unit,
    onToggleBlockAutoplay: (Boolean) -> Unit,
    onToggleOpenSavedAsApp: (Boolean) -> Unit,
    onFreeMemoryNow: () -> Unit,
    onToggleDesktopDefault: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onToggleAutoCacheRepeat: (Boolean) -> Unit,
    onToggleOfflineFullBundle: (Boolean) -> Unit,
    onDownloadFullPage: (String) -> Unit,
    onCancelOfflineBundle: () -> Unit,
    onDownloadAllSpeedDials: () -> Unit,
    onSyncAllOffline: () -> Unit,
    onClearOfflineCache: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (ReleaseMetadata) -> Unit,
    onInstallReadyUpdate: (UpdateState.ReadyToInstall) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "SakeAura v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • GeckoView Engine",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                AccountSyncCard(
                    accountState = accountState,
                    onSignInClick = onSignInGoogle,
                    onSyncNowClick = onSyncAccountNow,
                    onSignOutClick = onSignOutAccount
                )
            }

            item {
                OfflinePageBundlerCard(
                    activeUrl = activeUrl,
                    preferences = preferences,
                    offlineSites = offlineSites,
                    bundleProgress = bundleProgress,
                    onToggleAutoCache = onToggleAutoCacheRepeat,
                    onToggleFullBundle = onToggleOfflineFullBundle,
                    onDownloadUrl = onDownloadFullPage,
                    onCancelDownload = onCancelOfflineBundle,
                    onDownloadAllSpeedDials = onDownloadAllSpeedDials,
                    onSyncAllOffline = onSyncAllOffline,
                    onClearCache = onClearOfflineCache
                )
            }

            item {
                PerformanceSettingsCard(
                    preferences = preferences,
                    liveSessionCount = liveSessionCount,
                    hibernatedTabCount = hibernatedTabCount,
                    isLowRamDevice = isLowRamDevice,
                    onSelectSpeedProfile = onSelectSpeedProfile,
                    onToggleBlockAutoplay = onToggleBlockAutoplay,
                    onToggleOpenSavedAsApp = onToggleOpenSavedAsApp,
                    onFreeMemoryNow = onFreeMemoryNow
                )
            }

            item {
                AppearanceAndPrivacyCard(
                    preferences = preferences,
                    onSelectThemeMode = onSelectThemeMode,
                    onToggleBottomAddressBar = onToggleBottomAddressBar,
                    onToggleDarkWebPages = onToggleDarkWebPages,
                    onToggleLockIncognito = onToggleLockIncognito,
                    onClearBrowsingData = onClearBrowsingData
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("SafeSearch Engine (Locked Active)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        SearchEngine.entries.forEach { engine ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { onSelectSearchEngine(engine) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.searchEngine == engine,
                                    onClick = { onSelectSearchEngine(engine) }
                                )
                                Text(engine.displayName, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Desktop Mode by Default", style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = preferences.desktopModeByDefault,
                                onCheckedChange = onToggleDesktopDefault
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Auto-check GitHub Updates", style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = preferences.autoCheckUpdates,
                                onCheckedChange = onToggleAutoCheckUpdates
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("GitHub Self-Updater (Ahsantcr/sakeAura)", style = MaterialTheme.typography.titleMedium)
                        }
                        when (updateState) {
                            is UpdateState.Idle -> {
                                FilledTonalButton(
                                    onClick = onCheckUpdates,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("check_updates_button")
                                ) {
                                    Text("Check for Updates")
                                }
                            }
                            is UpdateState.Checking -> {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text("Checking latest GitHub release...", style = MaterialTheme.typography.bodyMedium)
                            }
                            is UpdateState.UpToDate -> {
                                Text(
                                    "Up to date (v${updateState.currentVersionName} • build ${updateState.currentVersionCode})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                OutlinedButton(onClick = onCheckUpdates, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Check Again")
                                }
                            }
                            is UpdateState.UpdateAvailable -> {
                                Text(
                                    "New version available: ${updateState.release.tagName} (code ${updateState.release.versionCode})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Button(
                                    onClick = { onDownloadUpdate(updateState.release) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Download & Verify APK")
                                }
                            }
                            is UpdateState.Downloading -> {
                                Text("Downloading verified APK (${updateState.progressPercent}%)", style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(
                                    progress = { updateState.progressPercent / 100f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            is UpdateState.ReadyToInstall -> {
                                Text("SHA-256 & Certificate Verified", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                                Button(
                                    onClick = { onInstallReadyUpdate(updateState) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Install SakeAura ${updateState.release.tagName}")
                                }
                            }
                            is UpdateState.Installing -> {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text("Launching PackageInstaller...", style = MaterialTheme.typography.bodyMedium)
                            }
                            is UpdateState.Error -> {
                                Text(updateState.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                                OutlinedButton(onClick = onCheckUpdates, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Retry Check")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = if (companionStatus.isSignatureTrusted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Companion Policy Bridge", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = when {
                                    companionStatus.isSignatureTrusted ->
                                        "Trusted Sheildlenz companion active (${companionStatus.syncedDomainCount} synced rules)"
                                    companionStatus.isCompanionInstalled ->
                                        "Companion installed (signature mismatch — running standalone shield)"
                                    else ->
                                        "Standalone mode (${preferences.blockedThreatCount} threats intercepted)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private fun formatTransferBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", safe / (1024f * 1024f))
        safe >= 1024L -> "${safe / 1024L} KB"
        else -> "$safe B"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineBundlePagesSheet(
    site: OfflineSiteEntity,
    pages: List<SavedOfflinePage>,
    activeUrl: String?,
    onSelectPage: (SavedOfflinePage) -> Unit,
    onOpenLive: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = site.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val authNote = if (site.isAuthenticatedSnapshot) " • Signed-in" else ""
                    Text(
                        text = "${pages.size} saved page(s) • ${formatTransferBytes(site.sizeBytes)}$authNote",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (site.isAuthenticatedSnapshot) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = { onOpenLive(activeUrl?.takeIf { it.startsWith("http", ignoreCase = true) } ?: site.normalizedUrl) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("offline_bundle_open_live_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Open Live", maxLines = 1)
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))

            LazyColumn(
                modifier = Modifier.heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(pages, key = { it.relPath }) { page ->
                    val isCurrent = !activeUrl.isNullOrBlank() &&
                        activeUrl.substringBefore('#').trimEnd('/')
                            .equals(page.originalUrl.substringBefore('#').trimEnd('/'), ignoreCase = true)
                    Surface(
                        onClick = { onSelectPage(page) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("offline_bundle_page_item")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (page.relPath == "index.html") Icons.Outlined.Bookmark else Icons.AutoMirrored.Outlined.List,
                                contentDescription = null,
                                tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = page.displayLabel,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = page.originalUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isCurrent) {
                                Text(
                                    text = "Open",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiteInfoSheet(
    activeTab: BrowserTab,
    preferences: BrowserPreferences,
    onChangeTextZoom: (host: String, zoomPercent: Int) -> Unit,
    onCopyUrl: (String) -> Unit,
    onSaveAsPdf: () -> Unit,
    onOpenOfflinePages: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val host = remember(activeTab.url) {
        runCatching { Uri.parse(activeTab.url).host }.getOrNull()
            ?.lowercase(java.util.Locale.US)
            ?.removePrefix("www.")
            ?.takeIf { it.isNotBlank() }
            ?: "this-site"
    }
    val currentZoom = preferences.siteTextZoomMap[host] ?: 100
    val isOffline = activeTab.isFastCacheActive
    val isHttps = activeTab.isSecure || activeTab.url.startsWith("https://", ignoreCase = true)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        activeTab.isIncognito -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                        isHttps -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                        else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = when {
                            activeTab.isIncognito -> Icons.Rounded.PrivacyTip
                            isHttps -> Icons.Outlined.Lock
                            else -> Icons.Outlined.WarningAmber
                        },
                        contentDescription = null,
                        tint = when {
                            activeTab.isIncognito -> MaterialTheme.colorScheme.tertiary
                            isHttps -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = host,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("site_info_host_title")
                    )
                    Text(
                        text = when {
                            isOffline -> "Viewing saved offline copy • HTTPS origin"
                            activeTab.isIncognito -> "Incognito Shield session • Private cookies only"
                            isHttps -> "Connection is encrypted (HTTPS)"
                            else -> "Connection is not encrypted (HTTP)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isHttps || isOffline) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    )
                }
                IconButton(
                    onClick = { onCopyUrl(activeTab.url) },
                    modifier = Modifier.testTag("site_info_copy_url_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy URL",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("SakeAura Safety & Shield", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "SafeSearch locked on ${preferences.searchEngine.displayName} • Proxy, DoH & Adult Guard active",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${preferences.blockedTrackerCount}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text("Trackers blocked", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${preferences.blockedThreatCount}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("Threats blocked", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Page Text Zoom", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Saved for $host",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "$currentZoom%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("site_info_zoom_value")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onChangeTextZoom(host, (currentZoom - 10).coerceAtLeast(80)) },
                            enabled = currentZoom > 80,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("site_info_zoom_out_button")
                        ) {
                            Icon(Icons.Outlined.ZoomOut, contentDescription = "Decrease text zoom", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("-10%")
                        }
                        TextButton(
                            onClick = { onChangeTextZoom(host, 100) },
                            enabled = currentZoom != 100,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("site_info_zoom_reset_button")
                        ) {
                            Text("Reset")
                        }
                        OutlinedButton(
                            onClick = { onChangeTextZoom(host, (currentZoom + 10).coerceAtMost(150)) },
                            enabled = currentZoom < 150,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("site_info_zoom_in_button")
                        ) {
                            Icon(Icons.Outlined.ZoomIn, contentDescription = "Increase text zoom", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+10%")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        onSaveAsPdf()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("site_info_save_pdf_button")
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save PDF", maxLines = 1)
                }
                if (isOffline) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenOfflinePages()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("site_info_saved_pages_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.List, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pages", maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("site_info_all_settings_button")
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = "All settings", modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}



