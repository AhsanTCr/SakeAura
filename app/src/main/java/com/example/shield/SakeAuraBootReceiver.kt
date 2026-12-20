package com.example.shield

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService

class SakeAuraBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val appContext = context.applicationContext
        val provider = DnsBootPrefs.readProvider(appContext)
        DnsBootPrefs.loadCustomRulesIntoDetector(appContext)

        // Silently restore OS Private DNS and keep periodic watchdog scheduled if permitted.
        val autoRestore = DnsBootPrefs.isPrivateDnsAutoRestoreEnabled(appContext)
        PrivateDnsWatchdog.syncPeriodicWatchdogJob(appContext, autoRestore)
        if (autoRestore) {
            PrivateDnsWatchdog.checkAndRestoreIfNeeded(appContext)
        } else if (DevicePolicyHelper.isDeviceOwner(appContext)) {
            DevicePolicyHelper.enforceStrictPoliciesIfPermitted(appContext, provider)
        }

        // Auto-restart local DNS shield VPN if previously enabled and consent is still active.
        if (DnsBootPrefs.isAutoStartEnabled(appContext) && VpnService.prepare(appContext) == null) {
            runCatching {
                SakeAuraDnsVpnService.start(appContext, provider)
            }
        }
    }
}
