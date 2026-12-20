package com.example.shield

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PrivateDnsRestoreStats(
    val restoreCount: Int = 0,
    val lastRestoredAtMillis: Long = 0L
)

object PrivateDnsWatchdog {
    private const val JOB_ID = 4108
    private const val PERIODIC_INTERVAL_MS = 15 * 60_000L // Android minimum JobScheduler period

    @Volatile
    private var activeObserver: ContentObserver? = null

    @Volatile
    private var isRestoring: Boolean = false

    private val _restoreStats = MutableStateFlow(PrivateDnsRestoreStats())
    val restoreStats: StateFlow<PrivateDnsRestoreStats> = _restoreStats.asStateFlow()

    /**
     * Pure helper returning true when Android's global Private DNS setting has drifted away
     * from the expected strict hostname while auto-restore is enabled.
     */
    fun shouldRestorePrivateDns(
        mode: String?,
        specifier: String?,
        expectedHost: String,
        autoRestoreEnabled: Boolean
    ): Boolean {
        if (!autoRestoreEnabled) return false
        val cleanExpected = expectedHost.trim().lowercase()
        if (cleanExpected.isBlank()) return false
        val cleanMode = mode.orEmpty().trim().lowercase()
        val cleanSpec = specifier.orEmpty().trim().lowercase()
        return cleanMode != "hostname" || cleanSpec != cleanExpected
    }

    fun loadStats(context: Context): PrivateDnsRestoreStats {
        val stats = DnsBootPrefs.readAutoRestoreStats(context)
        _restoreStats.value = stats
        return stats
    }

    /**
     * Checks global Private DNS settings and silently restores them if permitted by
     * Device Owner or WRITE_SECURE_SETTINGS. Returns true if a drift was repaired.
     */
    fun checkAndRestoreIfNeeded(context: Context): Boolean {
        if (isRestoring) return false
        val appContext = context.applicationContext
        val autoEnabled = DnsBootPrefs.isPrivateDnsAutoRestoreEnabled(appContext)
        val provider = DnsBootPrefs.readProvider(appContext)
        if (!autoEnabled) return false

        val canRestore = DevicePolicyHelper.isDeviceOwner(appContext) ||
            DevicePolicyHelper.canWriteSecureSettings(appContext)
        if (!canRestore) return false

        val mode = runCatching {
            Settings.Global.getString(appContext.contentResolver, "private_dns_mode")
        }.getOrNull()
        val spec = runCatching {
            Settings.Global.getString(appContext.contentResolver, "private_dns_specifier")
        }.getOrNull()

        if (!shouldRestorePrivateDns(mode, spec, provider.privateDnsHost, autoEnabled)) {
            return false
        }

        isRestoring = true
        return try {
            val result = DevicePolicyHelper.enforceStrictPoliciesIfPermitted(
                context = appContext,
                provider = provider
            )
            val afterMode = runCatching {
                Settings.Global.getString(appContext.contentResolver, "private_dns_mode")
            }.getOrNull()
            val afterSpec = runCatching {
                Settings.Global.getString(appContext.contentResolver, "private_dns_specifier")
            }.getOrNull()
            val repaired = result != null && !shouldRestorePrivateDns(
                afterMode,
                afterSpec,
                provider.privateDnsHost,
                autoRestoreEnabled = true
            )
            if (repaired) {
                val updated = DnsBootPrefs.recordAutoRestoreEvent(appContext, System.currentTimeMillis())
                _restoreStats.value = updated
            }
            repaired
        } finally {
            isRestoring = false
        }
    }

    fun registerSettingsObserver(context: Context) {
        if (activeObserver != null) return
        val appContext = context.applicationContext
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                super.onChange(selfChange)
                checkAndRestoreIfNeeded(appContext)
            }
        }
        runCatching {
            val resolver = appContext.contentResolver
            Settings.Global.getUriFor("private_dns_mode")?.let {
                resolver.registerContentObserver(it, false, observer)
            }
            Settings.Global.getUriFor("private_dns_specifier")?.let {
                resolver.registerContentObserver(it, false, observer)
            }
            activeObserver = observer
        }
    }

    fun unregisterSettingsObserver(context: Context) {
        val observer = activeObserver ?: return
        activeObserver = null
        runCatching {
            context.applicationContext.contentResolver.unregisterContentObserver(observer)
        }
    }

    fun syncPeriodicWatchdogJob(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
            ?: return
        val canRestore = DevicePolicyHelper.isDeviceOwner(appContext) ||
            DevicePolicyHelper.canWriteSecureSettings(appContext)
        if (!enabled || !canRestore) {
            runCatching { scheduler.cancel(JOB_ID) }
            return
        }
        val alreadyScheduled = scheduler.allPendingJobs.any { it.id == JOB_ID }
        if (alreadyScheduled) return

        val component = ComponentName(appContext, PrivateDnsWatchdogJobService::class.java)
        val info = JobInfo.Builder(JOB_ID, component)
            .setPeriodic(PERIODIC_INTERVAL_MS)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(info) }
    }
}

class PrivateDnsWatchdogJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        PrivateDnsWatchdog.checkAndRestoreIfNeeded(applicationContext)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        return false
    }
}
