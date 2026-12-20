package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.data.SpeedProfile
import java.text.DateFormat
import java.util.Date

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
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (user != null) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.10f)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (user != null) MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (user != null) {
                        Text(
                            text = user.displayName.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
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
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (user != null) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDone,
                        contentDescription = "Signed in and synced",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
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
    bundleProgress: OfflineBundleProgress,
    onToggleAutoCache: (Boolean) -> Unit,
    onToggleFullBundle: (Boolean) -> Unit,
    onDownloadUrl: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onDownloadAllSpeedDials: () -> Unit,
    onSyncAllOffline: () -> Unit,
    onClearCache: () -> Unit
) {
    var urlInput by remember(activeUrl) {
        mutableStateOf(activeUrl.orEmpty().takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty())
    }

    val savedCount = remember(offlineSites) {
        offlineSites.count { it.localHtmlPath.isNotBlank() && it.sizeBytes > 0L }
    }
    val totalSizeLabel = remember(offlineSites) {
        val totalBytes = offlineSites.sumOf { it.sizeBytes }
        if (totalBytes >= 1024L * 1024L) {
            String.format(java.util.Locale.US, "%.1f MB", totalBytes / (1024f * 1024f))
        } else {
            "${totalBytes / 1024L} KB"
        }
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.DownloadForOffline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Offline Page & Full Bundle Downloader", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "$savedCount site(s) saved • $totalSizeLabel cached for instant opening",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                singleLine = true,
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Include all images & styles", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Bundles CSS, icons & images so pages open complete offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.offlineFullBundle,
                    onCheckedChange = onToggleFullBundle,
                    modifier = Modifier.testTag("settings_full_bundle_switch")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Auto-cache repeat visits", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Syncs sites visited 2+ times for instant reopening",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.autoCacheRepeatVisits,
                    onCheckedChange = onToggleAutoCache,
                    modifier = Modifier.testTag("settings_auto_cache_switch")
                )
            }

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

            if (offlineSites.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onClearCache,
                        enabled = !bundleProgress.isRunning,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_clear_offline_cache_button")
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Offline Cache")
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
        shape = RoundedCornerShape(18.dp),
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
                    imageVector = Icons.Outlined.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Performance & Stability", style = MaterialTheme.typography.titleMedium)
                    val ramTag = if (isLowRamDevice) " • Low-RAM tuned" else ""
                    Text(
                        text = "$liveSessionCount/2 active • $hibernatedTabCount paused$ramTag",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Trackers blocked: ${preferences.blockedTrackerCount} • Threats blocked: ${preferences.blockedThreatCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.testTag("settings_tracker_count_text")
            )

            SpeedProfile.entries.forEach { profile ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectSpeedProfile(profile) }
                        .padding(vertical = 4.dp)
                        .testTag("speed_profile_${profile.name}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = preferences.speedProfile == profile,
                        onClick = { onSelectSpeedProfile(profile) }
                    )
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(profile.displayName, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = profile.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Block autoplay media", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Stops background videos to save RAM & battery",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.blockAutoplay,
                    onCheckedChange = onToggleBlockAutoplay,
                    modifier = Modifier.testTag("settings_block_autoplay_switch")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Open saved sites as apps", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Launches offline pages full-screen like native apps",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.openSavedSitesAsApp,
                    onCheckedChange = onToggleOpenSavedAsApp,
                    modifier = Modifier.testTag("settings_open_as_app_switch")
                )
            }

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
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Appearance & Privacy", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Choose theme & clear browsing traces",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Bottom address bar", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Places search bar near your thumb for one-handed use",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.bottomAddressBar,
                    onCheckedChange = onToggleBottomAddressBar,
                    modifier = Modifier.testTag("settings_bottom_address_bar_switch")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Dark web pages", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Softly darkens bright websites when Dark theme is active",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.darkWebPages,
                    onCheckedChange = onToggleDarkWebPages,
                    modifier = Modifier.testTag("settings_dark_web_pages_switch")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Lock Incognito tabs", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Requires fingerprint, face, or device PIN when reopening",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.lockIncognitoTabs,
                    onCheckedChange = onToggleLockIncognito,
                    modifier = Modifier.testTag("settings_lock_incognito_switch")
                )
            }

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

