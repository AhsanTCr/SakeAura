package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.auth.AccountAuthUiState
import com.example.browser.OfflineBundleProgress
import com.example.data.AppThemeMode
import com.example.data.BrowserPreferences
import com.example.data.OfflineSiteEntity
import com.example.data.OfflineSiteManager
import com.example.data.SpeedProfile
import com.example.data.StorageUsageBreakdown
import java.text.DateFormat
import java.util.Date

@Composable
private fun AtelierCardHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isSecondaryAccent: Boolean = false
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isSecondaryAccent) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.primaryContainer
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSecondaryAccent) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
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

@Composable
private fun AtelierSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(switchTag)
        )
    }
}

@Composable
fun AccountSyncCard(
    accountState: AccountAuthUiState,
    onSignInClick: () -> Unit,
    onSyncNowClick: () -> Unit,
    onSignOutClick: () -> Unit
) {
    val user = accountState.user
    val fmt = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (user != null) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (user != null) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (user != null) {
                        Text(
                            text = user.displayName.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user?.displayName ?: "Sign in to SakeAura",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            user != null && user.email.isNotBlank() -> user.email
                            else -> "Sync bookmarks, settings & offline site lists"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (user != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDone,
                            contentDescription = "Signed in and synced",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(7.dp).size(18.dp)
                        )
                    }
                }
            }

            if (user != null) {
                val syncDetail = buildString {
                    if (accountState.lastCloudSyncAt > 0L) {
                        append("Last synced ${fmt.format(Date(accountState.lastCloudSyncAt))}")
                    } else {
                        append("Cloud sync connected")
                    }
                    if (accountState.syncedBookmarksCount > 0 || accountState.syncedSitesCount > 0) {
                        append(" • ${accountState.syncedBookmarksCount} bookmarks, ${accountState.syncedSitesCount} sites")
                    }
                }
                Text(
                    text = accountState.statusMessage ?: syncDetail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                if (accountState.isSyncing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onSyncNowClick,
                        enabled = !accountState.isSyncing,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_sync_account_button")
                    ) {
                        Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sync Now")
                    }
                    OutlinedButton(
                        onClick = onSignOutClick,
                        enabled = !accountState.isSyncing,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_sign_out_button")
                    ) {
                        Text("Sign out")
                    }
                }
            } else {
                Button(
                    onClick = onSignInClick,
                    enabled = !accountState.isSigningIn,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_google_sign_in_button")
                ) {
                    if (accountState.isSigningIn) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Signing in…")
                    } else {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.sign_in_with_google))
                    }
                }
                accountState.statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun OfflinePageBundlerCard(
    activeUrl: String?,
    preferences: BrowserPreferences,
    offlineSites: List<OfflineSiteEntity>,
    storageBreakdown: StorageUsageBreakdown,
    bundleProgress: OfflineBundleProgress,
    onToggleAutoCache: (Boolean) -> Unit,
    onToggleFullBundle: (Boolean) -> Unit,
    onDownloadUrl: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onDownloadAllSpeedDials: () -> Unit,
    onSyncAllOffline: () -> Unit,
    onClearWebCache: () -> Unit,
    onClearCache: () -> Unit
) {
    var urlInput by remember(activeUrl) {
        mutableStateOf(activeUrl.orEmpty().takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty())
    }

    val savedCount = remember(offlineSites) {
        offlineSites.count { it.localHtmlPath.isNotBlank() && it.sizeBytes > 0L }
    }
    val offlineBytes = remember(storageBreakdown, offlineSites) {
        if (storageBreakdown.offlineBundlesBytes > 0L) storageBreakdown.offlineBundlesBytes
        else offlineSites.sumOf { it.sizeBytes }
    }
    val totalSizeLabel = OfflineSiteManager.formatBytes(offlineBytes)
    val webCacheLabel = OfflineSiteManager.formatBytes(storageBreakdown.webCacheBytes)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AtelierCardHeader(
                icon = Icons.Outlined.DownloadForOffline,
                title = "Offline Site Archiver",
                subtitle = "$savedCount site(s) saved • $totalSizeLabel cached",
                isSecondaryAccent = true
            )

            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                label = { Text("Website URL to download") },
                placeholder = { Text(stringResource(R.string.offline_bundle_url_hint)) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onDownloadUrl(urlInput) }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_offline_url_input")
            )

            Button(
                onClick = { onDownloadUrl(urlInput) },
                enabled = !bundleProgress.isRunning && urlInput.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_download_full_page_button")
            ) {
                Icon(Icons.Outlined.DownloadForOffline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (preferences.offlineFullBundle) "Save Site Offline (up to 15 pages)"
                    else "Save Site HTML (up to 15 pages)"
                )
            }

            if (!activeUrl.isNullOrBlank() && activeUrl.startsWith("http", ignoreCase = true) && activeUrl != urlInput) {
                OutlinedButton(
                    onClick = {
                        urlInput = activeUrl
                        onDownloadUrl(activeUrl)
                    },
                    enabled = !bundleProgress.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_save_current_page_button")
                ) {
                    Text("Save Current Open Page")
                }
            }

            if (bundleProgress.isRunning) {
                LinearProgressIndicator(
                    progress = { (bundleProgress.percent.coerceIn(5, 100)) / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
                val sizeText = if (bundleProgress.totalBytes > 0L) {
                    val mb = bundleProgress.totalBytes / (1024f * 1024f)
                    if (mb >= 1f) String.format(java.util.Locale.US, " • %.1f MB", mb)
                    else " • ${(bundleProgress.totalBytes / 1024L).coerceAtLeast(1L)} KB"
                } else {
                    ""
                }
                val metricsLine = if (bundleProgress.pagesTotal > 0) {
                    "Page ${bundleProgress.pagesDone}/${bundleProgress.pagesTotal} • ${bundleProgress.assetsDone} assets$sizeText"
                } else {
                    ""
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "${bundleProgress.stage} (${bundleProgress.percent}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (metricsLine.isNotEmpty()) {
                            Text(
                                text = metricsLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(
                        onClick = onCancelDownload,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_cancel_offline_bundle_button")
                    ) {
                        Text("Cancel", color = MaterialTheme.colorScheme.error)
                    }
                }
            } else if (!bundleProgress.lastResultMessage.isNullOrBlank()) {
                Text(
                    text = bundleProgress.lastResultMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (bundleProgress.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

            AtelierSwitchRow(
                title = "Include all images & styles",
                subtitle = "Bundles CSS, icons & images so pages open complete offline",
                checked = preferences.offlineFullBundle,
                onCheckedChange = onToggleFullBundle,
                switchTag = "settings_full_bundle_switch"
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            AtelierSwitchRow(
                title = "Auto-cache repeat visits",
                subtitle = "Syncs sites visited 2+ times for instant reopening",
                checked = preferences.autoCacheRepeatVisits,
                onCheckedChange = onToggleAutoCache,
                switchTag = "settings_auto_cache_switch"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onDownloadAllSpeedDials,
                    enabled = !bundleProgress.isRunning,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("settings_download_speed_dials_button")
                ) {
                    Text("Save Speed Dials", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onSyncAllOffline,
                    enabled = !bundleProgress.isRunning && savedCount > 0,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("settings_sync_all_offline_button")
                ) {
                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sync")
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_storage_breakdown_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offline Sites ($savedCount)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = totalSizeLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("settings_offline_storage_value")
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Web Cache",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = webCacheLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("settings_web_cache_value")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onClearWebCache,
                    enabled = !bundleProgress.isRunning,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("settings_clear_web_cache_button")
                ) {
                    Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Web Cache", maxLines = 1)
                }
                if (offlineSites.isNotEmpty()) {
                    TextButton(
                        onClick = onClearCache,
                        enabled = !bundleProgress.isRunning,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_clear_offline_cache_button")
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Offline", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun PerformanceSettingsCard(
    preferences: BrowserPreferences,
    liveSessionCount: Int,
    hibernatedTabCount: Int,
    isLowRamDevice: Boolean,
    onSelectSpeedProfile: (SpeedProfile) -> Unit,
    onToggleBlockAutoplay: (Boolean) -> Unit,
    onToggleOpenSavedAsApp: (Boolean) -> Unit,
    onFreeMemoryNow: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val ramTag = if (isLowRamDevice) " • Low-RAM tuned" else ""
            AtelierCardHeader(
                icon = Icons.Outlined.Speed,
                title = "Performance & Security",
                subtitle = "$liveSessionCount/2 active • $hibernatedTabCount paused$ramTag"
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Trackers blocked: ${preferences.blockedTrackerCount} • Threats blocked: ${preferences.blockedThreatCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("settings_tracker_count_text")
                )
            }

            SpeedProfile.entries.forEach { profile ->
                val selected = preferences.speedProfile == profile
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectSpeedProfile(profile) }
                        .testTag("speed_profile_${profile.name}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { onSelectSpeedProfile(profile) }
                        )
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(profile.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                text = profile.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            AtelierSwitchRow(
                title = "Block autoplay media",
                subtitle = "Stops background videos to save RAM & battery",
                checked = preferences.blockAutoplay,
                onCheckedChange = onToggleBlockAutoplay,
                switchTag = "settings_block_autoplay_switch"
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            AtelierSwitchRow(
                title = "Open saved sites as apps",
                subtitle = "Launches offline pages full-screen like native apps",
                checked = preferences.openSavedSitesAsApp,
                onCheckedChange = onToggleOpenSavedAsApp,
                switchTag = "settings_open_as_app_switch"
            )

            FilledTonalButton(
                onClick = onFreeMemoryNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_free_memory_button")
            ) {
                Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Free Memory Now")
            }
        }
    }
}

@Composable
fun AppearanceAndPrivacyCard(
    preferences: BrowserPreferences,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onToggleBottomAddressBar: (Boolean) -> Unit,
    onToggleDarkWebPages: (Boolean) -> Unit,
    onToggleLockIncognito: (Boolean) -> Unit,
    onClearBrowsingData: () -> Unit
) {
    var showConfirmClear by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AtelierCardHeader(
                icon = Icons.Outlined.Palette,
                title = "Appearance & Privacy",
                subtitle = "Choose theme & clear browsing traces"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = preferences.themeMode == mode,
                        onClick = { onSelectThemeMode(mode) },
                        label = {
                            Text(
                                text = mode.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("theme_mode_${mode.name}")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            AtelierSwitchRow(
                title = "Dock command bar at top",
                subtitle = "Keep search capsule above the page instead of inside the bottom deck",
                checked = preferences.bottomAddressBar,
                onCheckedChange = onToggleBottomAddressBar,
                switchTag = "settings_bottom_address_bar_switch"
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            AtelierSwitchRow(
                title = "Dark web pages",
                subtitle = "Softly darkens bright websites when Dark theme is active",
                checked = preferences.darkWebPages,
                onCheckedChange = onToggleDarkWebPages,
                switchTag = "settings_dark_web_pages_switch"
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            AtelierSwitchRow(
                title = "Lock Incognito tabs",
                subtitle = "Requires fingerprint, face, or device PIN when reopening",
                checked = preferences.lockIncognitoTabs,
                onCheckedChange = onToggleLockIncognito,
                switchTag = "settings_lock_incognito_switch"
            )

            OutlinedButton(
                onClick = { showConfirmClear = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_clear_browsing_data_button")
            ) {
                Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear Browsing Data")
            }
        }
    }

    if (showConfirmClear) {
        AlertDialog(
            onDismissRequest = { showConfirmClear = false },
            title = { Text("Clear browsing data?") },
            text = {
                Text(
                    "Removes browsing history, cached web files, cookies, and site storage. Your Speed Dial shortcuts and saved offline apps stay safe."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmClear = false
                        onClearBrowsingData()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_clear_browsing_data_button")
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmClear = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun DomainRulesSettingsCard(
    activeUrl: String?,
    preferences: BrowserPreferences,
    onAddBlocklistDomain: (String) -> Unit,
    onRemoveBlocklistDomain: (String) -> Unit,
    onAddAllowlistDomain: (String) -> Unit,
    onRemoveAllowlistDomain: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Blocklist, 1 = Allowlist
    var domainInput by remember { mutableStateOf("") }

    val activeHost = remember(activeUrl) {
        activeUrl?.let { raw ->
            runCatching { Uri.parse(raw).host }.getOrNull()
                ?.lowercase(java.util.Locale.US)
                ?.removePrefix("www.")
                ?.takeIf { it.isNotBlank() }
        }
    }
    val blocklistSorted = remember(preferences.customBlocklistDomains) {
        preferences.customBlocklistDomains.sorted()
    }
    val allowlistSorted = remember(preferences.customAllowlistDomains) {
        preferences.customAllowlistDomains.sorted()
    }
    val activeList = if (selectedTab == 0) blocklistSorted else allowlistSorted

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AtelierCardHeader(
                icon = Icons.Outlined.Rule,
                title = "Domain Rules",
                subtitle = "${blocklistSorted.size} blocked • ${allowlistSorted.size} allowed",
                isSecondaryAccent = true
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Blocklist (${blocklistSorted.size})", maxLines = 1) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("domain_rules_blocklist_tab")
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Allowlist (${allowlistSorted.size})", maxLines = 1) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("domain_rules_allowlist_tab")
                )
            }

            Text(
                text = if (selectedTab == 0) {
                    "Blocks matching domains and subdomains across regular & Incognito tabs."
                } else {
                    "Trusts domains that trigger false proxy warnings (core adult & DoH guards stay active)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    placeholder = { Text("example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (domainInput.isNotBlank()) {
                                if (selectedTab == 0) onAddBlocklistDomain(domainInput)
                                else onAddAllowlistDomain(domainInput)
                                domainInput = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("domain_rule_input")
                )
                Button(
                    onClick = {
                        if (domainInput.isNotBlank()) {
                            if (selectedTab == 0) onAddBlocklistDomain(domainInput)
                            else onAddAllowlistDomain(domainInput)
                            domainInput = ""
                        }
                    },
                    enabled = domainInput.isNotBlank(),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("domain_rule_add_button")
                ) {
                    Text(if (selectedTab == 0) "Block" else "Allow")
                }
            }

            if (activeHost != null) {
                val alreadyInCurrent = activeHost in activeList
                if (!alreadyInCurrent) {
                    FilledTonalButton(
                        onClick = {
                            if (selectedTab == 0) onAddBlocklistDomain(activeHost)
                            else onAddAllowlistDomain(activeHost)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("domain_rule_use_current_button")
                    ) {
                        Text(
                            text = if (selectedTab == 0) "Block current: $activeHost" else "Allow current: $activeHost",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (activeList.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (selectedTab == 0) "No custom blocked domains added." else "No custom allowed domains added.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeList.forEach { domain ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = domain,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        if (selectedTab == 0) onRemoveBlocklistDomain(domain)
                                        else onRemoveAllowlistDomain(domain)
                                    },
                                    modifier = Modifier.testTag("domain_rule_remove_$domain")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = "Remove $domain rule",
                                        modifier = Modifier.size(18.dp)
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
