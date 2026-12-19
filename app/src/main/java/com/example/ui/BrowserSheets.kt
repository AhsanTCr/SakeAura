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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccountCircle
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
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PrivacyTip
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
import com.example.data.BookmarkEntity
import com.example.data.BrowserPreferences
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.data.OfflineSiteEntity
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
    SETTINGS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabsBottomSheet(
    tabs: List<BrowserTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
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
            Text(
                text = "Incognito tabs enforce the exact same strict proxy, nudify, adult, gambling & SafeSearch shields.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(tabs, key = { it.id }) { tab ->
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
                                Text(
                                    text = tab.title.ifBlank { "Speed Dial" },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tab.url.ifBlank { if (tab.isIncognito) "Incognito Shield Home" else "Speed Dial Workspace" },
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
            Text(stringResource(R.string.bookmarks_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            if (bookmarks.isEmpty()) {
                Text("No saved bookmarks yet.", style = MaterialTheme.typography.bodyMedium)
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
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                    items(filteredHistory, key = { it.id }) { entry ->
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
    onDeleteDownload: (Long) -> Unit,
    onOpenPdfPicker: () -> Unit,
    onOpenOfflineSite: (OfflineSiteEntity) -> Unit,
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable(enabled = dl.status == "COMPLETED") { onOpenDownload(dl) }
                                    .padding(vertical = 8.dp),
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
                                    Text(dl.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val sizeKb = dl.downloadedBytes / 1024L
                                    Text(
                                        text = "${dl.status} • ${sizeKb} KB" + if (isPdf) " • Tap to view PDF" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteDownload(dl.id) }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Remove download record", modifier = Modifier.size(20.dp))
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
                                    Text(
                                        text = "${site.visitCount} visits • ${site.sizeBytes / 1024} KB • $syncText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
    companionStatus: SheildlenzPolicyBridge.CompanionStatus,
    updateState: UpdateState,
    onSignInGoogle: () -> Unit,
    onSyncAccountNow: () -> Unit,
    onSignOutAccount: () -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onToggleDesktopDefault: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onToggleAutoCacheRepeat: (Boolean) -> Unit,
    onToggleOfflineFullBundle: (Boolean) -> Unit,
    onDownloadFullPage: (String) -> Unit,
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
                    onDownloadAllSpeedDials = onDownloadAllSpeedDials,
                    onSyncAllOffline = onSyncAllOffline,
                    onClearCache = onClearOfflineCache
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
