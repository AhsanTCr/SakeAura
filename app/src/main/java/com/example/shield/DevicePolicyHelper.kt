package com.example.shield

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import androidx.core.content.ContextCompat

data class DeviceProtectionStatus(
    val isDeviceAdminActive: Boolean = false,
    val isDeviceOwner: Boolean = false,
    val canWriteSecureSettings: Boolean = false,
    val isStrictPrivateDnsActive: Boolean = false,
    val currentPrivateDnsHost: String = "",
    val isDnsVpnActive: Boolean = false,
    val blockedDnsCount: Int = 0
)

object DevicePolicyHelper {

    fun adminComponent(context: Context): ComponentName {
        return ComponentName(context.applicationContext, SakeAuraDeviceAdminReceiver::class.java)
    }

    fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return runCatching { dpm.isAdminActive(adminComponent(context)) }.getOrDefault(false)
    }

    fun isDeviceOwner(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return runCatching { dpm.isDeviceOwnerApp(context.packageName) }.getOrDefault(false)
    }

    fun canWriteSecureSettings(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun readCurrentPrivateDnsHost(context: Context): String {
        val mode = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        }.getOrNull().orEmpty()
        if (!mode.equals("hostname", ignoreCase = true)) return ""
        return runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        }.getOrNull().orEmpty()
    }

    fun readStatus(
        context: Context,
        expectedProvider: StrictDnsProvider
    ): DeviceProtectionStatus {
        val currentHost = readCurrentPrivateDnsHost(context)
        return DeviceProtectionStatus(
            isDeviceAdminActive = isDeviceAdminActive(context),
            isDeviceOwner = isDeviceOwner(context),
            canWriteSecureSettings = canWriteSecureSettings(context),
            isStrictPrivateDnsActive = currentHost.equals(expectedProvider.privateDnsHost, ignoreCase = true),
            currentPrivateDnsHost = currentHost,
            isDnsVpnActive = SakeAuraDnsVpnService.isRunning.value,
            blockedDnsCount = SakeAuraDnsVpnService.blockedQueriesCount.value
        )
    }

    fun buildActivateAdminIntent(context: Context): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent(context))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Helps prevent accidental or impulsive uninstall of SakeAura protection."
            )
        }
    }

    fun enforceStrictPoliciesIfPermitted(
        context: Context,
        provider: StrictDnsProvider,
        lockUnknownSources: Boolean = true
    ): String? {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return "Device policy service unavailable."
        val admin = adminComponent(context)

        if (isDeviceOwner(context)) {
            runCatching {
                dpm.setUninstallBlocked(admin, context.packageName, true)
                if (lockUnknownSources) {
                    dpm.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, provider.privateDnsHost)
                }
            }.onFailure { err ->
                return err.message ?: "Unable to apply Device Owner lock."
            }
            return "Device Owner lock applied: Private DNS & uninstall locked."
        }

        if (canWriteSecureSettings(context)) {
            return runCatching {
                Settings.Global.putString(context.contentResolver, "private_dns_mode", "hostname")
                Settings.Global.putString(context.contentResolver, "private_dns_specifier", provider.privateDnsHost)
                "Private DNS restored to ${provider.privateDnsHost}."
            }.getOrElse { err ->
                err.message ?: "Failed to update Private DNS setting."
            }
        }

        return null
    }

    fun releaseDeviceOwnerLocksIfOwner(context: Context) {
        if (!isDeviceOwner(context)) return
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager ?: return
        val admin = adminComponent(context)
        runCatching {
            dpm.setUninstallBlocked(admin, context.packageName, false)
            dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
        }
    }

    fun buildDeviceOwnerAdbCommand(packageName: String): String {
        return "adb shell dpm set-device-owner $packageName/com.example.shield.SakeAuraDeviceAdminReceiver"
    }

    fun buildSecureSettingsAdbCommand(packageName: String): String {
        return "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
    }
}
