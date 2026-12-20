package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GppBad
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.browser.PendingApkGateState
import com.example.data.BrowserPreferences
import com.example.data.OfflineSiteManager
import com.example.shield.AntiTamperGuard
import com.example.shield.DevicePolicyHelper
import com.example.shield.DeviceProtectionStatus
import com.example.shield.StrictDnsProvider
import kotlinx.coroutines.delay

enum class PinDialogMode {
    SETUP,
    VERIFY
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceProtectionSettingsCard(
    packageName: String,
    preferences: BrowserPreferences,
    protectionStatus: DeviceProtectionStatus,
    onSetupPin: () -> Unit,
    onChangePin: () -> Unit,
    onRemovePin: () -> Unit,
    onSetCooldownMinutes: (Int) -> Unit,
    onAddSafeApkDomain: (String) -> Unit,
    onRemoveSafeApkDomain: (String) -> Unit,
    onSelectDnsProvider: (StrictDnsProvider) -> Unit,
    onToggleDnsVpn: (enable: Boolean) -> Unit,
    onApplyStrictPolicies: () -> Unit,
    onActivateDeviceAdmin: () -> Unit,
    onCopyCommand: (String) -> Unit
) {
    var safeDomainInput by remember { mutableStateOf("") }
    var showAdbCommands by remember { mutableStateOf(false) }
    val safeSources = remember(preferences.safeApkAllowlistDomains) {
        preferences.safeApkAllowlistDomains.sorted()
    }
    val cooldownOptions = remember { listOf(0, 1, 5, 15) }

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
            ProtectionSectionHeader(
                icon = Icons.Outlined.AdminPanelSettings,
                title = "Device Protection & Anti-Tamper",
                subtitle = buildString {
                    append(if (preferences.isAntiTamperPinEnabled) "PIN Locked" else "No PIN")
                    append(" • ")
                    append(if (protectionStatus.isDnsVpnActive) "DNS VPN On" else "DNS VPN Off")
                }
            )

            // 1. Anti-Tamper PIN
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = if (preferences.isAntiTamperPinEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Anti-Tamper PIN",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (preferences.isAntiTamperPinEnabled) {
                                    "Required for Safe APK unlocks, domain rule changes & stopping DNS shield."
                                } else {
                                    "Set a 4–12 digit PIN (stored hashed) to lock accountability controls."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!preferences.isAntiTamperPinEnabled) {
                            Button(
                                onClick = onSetupPin,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("anti_tamper_setup_pin_button")
                            ) {
                                Text("Set Anti-Tamper PIN")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onChangePin,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("anti_tamper_change_pin_button")
                            ) {
                                Text("Change PIN")
                            }
                            OutlinedButton(
                                onClick = onRemovePin,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("anti_tamper_remove_pin_button")
                            ) {
                                Text("Remove PIN")
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            // 2. Safe APK Quarantine Gate
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Safe APK Quarantine Gate",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Standalone .apk downloads are scanned in private storage before install. Alternative browsers, VPNs, and mirror stores are always rejected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "Cooling-off timer before unlocking a verified APK",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    cooldownOptions.forEach { mins ->
                        FilterChip(
                            selected = preferences.apkCooldownMinutes == mins,
                            onClick = { onSetCooldownMinutes(mins) },
                            label = { Text(if (mins == 0) "Off" else "${mins}m") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("apk_cooldown_chip_$mins")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = safeDomainInput,
                        onValueChange = { safeDomainInput = it },
                        placeholder = { Text("github.com") },
                        label = { Text("Trusted APK source") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (safeDomainInput.isNotBlank()) {
                                    onAddSafeApkDomain(safeDomainInput)
                                    safeDomainInput = ""
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("safe_apk_domain_input")
                    )
                    FilledTonalButton(
                        onClick = {
                            if (safeDomainInput.isNotBlank()) {
                                onAddSafeApkDomain(safeDomainInput)
                                safeDomainInput = ""
                            }
                        },
                        enabled = safeDomainInput.isNotBlank(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("safe_apk_domain_add_button")
                    ) {
                        Text("Add")
                    }
                }

                if (safeSources.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        safeSources.forEach { domain ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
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
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onRemoveSafeApkDomain(domain) },
                                        modifier = Modifier.testTag("safe_apk_domain_remove_$domain")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Remove $domain from Safe APK sources",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            // 3. Device-Wide DNS Filter VPN
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Dns,
                        contentDescription = null,
                        tint = if (protectionStatus.isDnsVpnActive) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Device-Wide DNS Shield",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (protectionStatus.isDnsVpnActive) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Active • ${protectionStatus.blockedDnsCount} blocked",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "Filters DNS requests across all apps using a local on-device VPN tunnel (no remote proxy server).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StrictDnsProvider.entries.forEach { provider ->
                        val selected = preferences.strictDnsProvider == provider
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                            onClick = { onSelectDnsProvider(provider) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("dns_provider_${provider.name}")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = "${provider.displayName} (${provider.ipv4Primary})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = provider.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onToggleDnsVpn(!protectionStatus.isDnsVpnActive) },
                        colors = if (protectionStatus.isDnsVpnActive) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("toggle_dns_vpn_button")
                    ) {
                        Text(if (protectionStatus.isDnsVpnActive) "Stop DNS VPN" else "Enable DNS VPN")
                    }
                    OutlinedButton(
                        onClick = onApplyStrictPolicies,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("apply_private_dns_policy_button")
                    ) {
                        Text("Lock DNS")
                    }
                }

                val privateDnsLabel = when {
                    protectionStatus.isDeviceOwner && protectionStatus.isStrictPrivateDnsActive ->
                        "Private DNS locked by Device Owner (${protectionStatus.currentPrivateDnsHost})"
                    protectionStatus.canWriteSecureSettings && protectionStatus.isStrictPrivateDnsActive ->
                        "Private DNS auto-restore ready (${protectionStatus.currentPrivateDnsHost})"
                    protectionStatus.currentPrivateDnsHost.isNotBlank() ->
                        "Private DNS set to ${protectionStatus.currentPrivateDnsHost}"
                    else ->
                        "OS Private DNS lock requires Device Owner or WRITE_SECURE_SETTINGS via ADB."
                }
                Text(
                    text = privateDnsLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            // 4. Uninstall Resistance / Device Admin
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = if (protectionStatus.isDeviceOwner || protectionStatus.isDeviceAdminActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Uninstall Protection",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when {
                                protectionStatus.isDeviceOwner -> "Device Owner active — uninstall & Private DNS locked by Android OS."
                                protectionStatus.isDeviceAdminActive -> "Device Admin active — adds friction before uninstalling."
                                else -> "Off — activate Device Admin for casual uninstall resistance."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!protectionStatus.isDeviceAdminActive && !protectionStatus.isDeviceOwner) {
                    FilledTonalButton(
                        onClick = onActivateDeviceAdmin,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("activate_device_admin_button")
                    ) {
                        Text("Activate Device Admin")
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    onClick = { showAdbCommands = !showAdbCommands },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("toggle_adb_commands_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Optional OS-level ADB setup commands",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showAdbCommands) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (showAdbCommands) "Collapse ADB commands" else "Expand ADB commands"
                        )
                    }
                }

                AnimatedVisibility(visible = showAdbCommands) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdbCommandTile(
                            title = "Auto-restore Private DNS (WRITE_SECURE_SETTINGS)",
                            command = DevicePolicyHelper.buildSecureSettingsAdbCommand(packageName),
                            onCopy = onCopyCommand
                        )
                        AdbCommandTile(
                            title = "Full uninstall & DNS lock (Device Owner — requires no accounts during setup)",
                            command = DevicePolicyHelper.buildDeviceOwnerAdbCommand(packageName),
                            onCopy = onCopyCommand
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdbCommandTile(
    title: String,
    command: String,
    onCopy: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = command,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
            }
            IconButton(
                onClick = { onCopy(command) },
                modifier = Modifier.testTag("copy_adb_command_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy ADB command",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ProtectionSectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AntiTamperPinDialog(
    mode: PinDialogMode,
    reasonText: String,
    errorMessage: String?,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (mode == PinDialogMode.SETUP) "Set Anti-Tamper PIN" else "Enter Anti-Tamper PIN"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = reasonText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { updated ->
                        if (updated.length <= 12 && updated.all { it.isDigit() }) {
                            pinInput = updated
                        }
                    },
                    label = {
                        Text(if (mode == PinDialogMode.SETUP) "New PIN (4–12 digits)" else "PIN")
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (pinInput.length >= 4) onSubmit(pinInput)
                        }
                    ),
                    isError = !errorMessage.isNullOrBlank(),
                    supportingText = errorMessage?.let { msg -> { Text(msg) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("anti_tamper_pin_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(pinInput) },
                enabled = pinInput.length >= 4,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("anti_tamper_pin_confirm_button")
            ) {
                Text(if (mode == PinDialogMode.SETUP) "Save PIN" else "Unlock")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("anti_tamper_pin_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SafeApkGateDialog(
    state: PendingApkGateState,
    cooldownMinutes: Int,
    isPinEnabled: Boolean,
    onUnlockAndInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        is PendingApkGateState.Inspecting -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Inspecting APK in Quarantine") },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = state.fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Scanning manifest for browsers, VPNs, proxies, and app stores…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {}
            )
        }

        is PendingApkGateState.Rejected -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.GppBad,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = { Text("APK Rejected & Deleted") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = state.rejected.fileName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = state.rejected.reason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "The quarantined file was permanently removed before reaching Downloads.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("safe_apk_rejected_close_button")
                    ) {
                        Text("Close")
                    }
                }
            )
        }

        is PendingApkGateState.SafeReady -> {
            var nowMillis by remember(state.safe.filePath) { mutableLongStateOf(System.currentTimeMillis()) }
            val remainingMillis = AntiTamperGuard.remainingCooldownMillis(
                approvedAtMillis = state.detectedAtMillis,
                cooldownMinutes = cooldownMinutes,
                nowMillis = nowMillis
            )

            LaunchedEffect(state.safe.filePath, cooldownMinutes) {
                while (AntiTamperGuard.remainingCooldownMillis(
                        state.detectedAtMillis,
                        cooldownMinutes,
                        System.currentTimeMillis()
                    ) > 0L
                ) {
                    delay(1000L)
                    nowMillis = System.currentTimeMillis()
                }
                nowMillis = System.currentTimeMillis()
            }

            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("APK Passed Safety Scan") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${state.safe.appLabel} (v${state.safe.versionName})",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${state.safe.packageName} • ${OfflineSiteManager.formatBytes(state.safe.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "SHA-256: ${state.safe.sha256Short}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                state.safe.passedChecks.forEach { check ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = check,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                        if (remainingMillis > 0L) {
                            Text(
                                text = "Cooling-off timer active: ${AntiTamperGuard.formatCooldown(remainingMillis)} remaining.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onUnlockAndInstall,
                        enabled = remainingMillis == 0L,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("safe_apk_unlock_install_button")
                    ) {
                        val label = when {
                            remainingMillis > 0L -> "Wait ${AntiTamperGuard.formatCooldown(remainingMillis)}"
                            isPinEnabled -> "PIN & Install"
                            else -> "Install APK"
                        }
                        Text(label)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("safe_apk_delete_button")
                    ) {
                        Text("Delete")
                    }
                }
            )
        }
    }
}
