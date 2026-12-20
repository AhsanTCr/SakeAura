package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import android.net.Uri
import com.example.shield.DnsBlockedLogBuffer
import com.example.shield.DnsBlockedLogEntry
import com.example.shield.DnsBootPrefs
import com.example.shield.ProxyAndSafetyDetector
import com.example.shield.SearchEngine
import com.example.shield.StrictDnsProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private val Context.sakeAuraPrefs by preferencesDataStore(name = "sakeaura_settings")
private const val PERF_BOOT_PREFS = "sakeaura_perf_boot"
private const val KEY_BOOT_SPEED_PROFILE = "speed_profile"
private const val KEY_BOOT_THEME_MODE = "theme_mode"
private const val KEY_BOOT_BOTTOM_BAR = "bottom_address_bar"
private const val KEY_BOOT_DARK_WEB = "dark_web_pages"
private const val KEY_BOOT_LOCK_INCOGNITO = "lock_incognito_tabs"

enum class SpeedProfile(val displayName: String, val subtitle: String) {
    BALANCED(
        displayName = "Balanced",
        subtitle = "Blocks trackers, beacons & autoplay. Keeps fonts and images."
    ),
    ULTRA_LITE(
        displayName = "Ultra-Lite",
        subtitle = "Also pauses web fonts & lowers cache size for low-RAM phones."
    ),
    FULL(
        displayName = "Full Quality",
        subtitle = "All fonts, media & autoplay allowed. Safety shields stay locked."
    )
}

enum class AppThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ReaderTheme(val displayName: String) {
    AUTO("Match"),
    SEPIA("Sepia"),
    DARK("Dark")
}

fun readBootSpeedProfile(context: Context): SpeedProfile {
    val sp = context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
    val raw = sp.getString(KEY_BOOT_SPEED_PROFILE, SpeedProfile.BALANCED.name)
    return runCatching { SpeedProfile.valueOf(raw ?: SpeedProfile.BALANCED.name) }
        .getOrDefault(SpeedProfile.BALANCED)
}

fun readBootThemeMode(context: Context): AppThemeMode {
    val sp = context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
    val raw = sp.getString(KEY_BOOT_THEME_MODE, AppThemeMode.SYSTEM.name)
    return runCatching { AppThemeMode.valueOf(raw ?: AppThemeMode.SYSTEM.name) }
        .getOrDefault(AppThemeMode.SYSTEM)
}

fun readBootBottomAddressBar(context: Context): Boolean {
    val sp = context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
    return sp.getBoolean(KEY_BOOT_BOTTOM_BAR, false)
}

fun readBootDarkWebPages(context: Context): Boolean {
    val sp = context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
    return sp.getBoolean(KEY_BOOT_DARK_WEB, false)
}

fun readBootLockIncognito(context: Context): Boolean {
    val sp = context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
    return sp.getBoolean(KEY_BOOT_LOCK_INCOGNITO, false)
}

data class SignedInSiteRecord(
    val host: String,
    val url: String,
    val title: String,
    val lastDetectedAt: Long
)

enum class ApkScanOutcome(val displayLabel: String) {
    SAFE_PASSED("Passed"),
    RELEASED_INSTALL("Released"),
    REJECTED_DELETED("Rejected")
}

data class ApkScanLogEntry(
    val fileName: String,
    val packageName: String,
    val appLabel: String,
    val outcome: ApkScanOutcome,
    val reason: String,
    val sha256Short: String,
    val timestampMillis: Long
)

data class BrowserPreferences(
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val desktopModeByDefault: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val autoCacheRepeatVisits: Boolean = false,
    val offlineFullBundle: Boolean = true,
    val speedProfile: SpeedProfile = SpeedProfile.BALANCED,
    val blockAutoplay: Boolean = true,
    val openSavedSitesAsApp: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val bottomAddressBar: Boolean = false,
    val darkWebPages: Boolean = false,
    val lockIncognitoTabs: Boolean = false,
    val siteTextZoomMap: Map<String, Int> = emptyMap(),
    val sitePermissions: Map<String, Boolean> = emptyMap(),
    val customAllowlistDomains: Set<String> = emptySet(),
    val customBlocklistDomains: Set<String> = emptySet(),
    val signedInSites: List<SignedInSiteRecord> = emptyList(),
    val readerFontScale: Float = 1.0f,
    val readerTheme: ReaderTheme = ReaderTheme.AUTO,
    val antiTamperPinHash: String = "",
    val failedPinAttempts: Int = 0,
    val pinLockedUntilMillis: Long = 0L,
    val safeApkAllowlistDomains: Set<String> = emptySet(),
    val apkCooldownMinutes: Int = 5,
    val strictDnsProvider: StrictDnsProvider = StrictDnsProvider.CLEANBROWSING_ADULT,
    val dnsVpnAutoStartEnabled: Boolean = false,
    val privateDnsAutoRestoreEnabled: Boolean = true,
    val dnsBlockedLogs: List<DnsBlockedLogEntry> = emptyList(),
    val apkScanLogs: List<ApkScanLogEntry> = emptyList(),
    val blockedThreatCount: Int = 0,
    val blockedTrackerCount: Int = 0
) {
    val isAntiTamperPinEnabled: Boolean get() = antiTamperPinHash.isNotBlank()
}

class BrowserRepository(private val context: Context) {

    private val db: SakeAuraDatabase by lazy {
        Room.databaseBuilder(
            context.applicationContext,
            SakeAuraDatabase::class.java,
            "sakeaura.db"
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .fallbackToDestructiveMigration(false)
            .build()
    }

    private val dao: BrowserDao by lazy { db.browserDao() }

    private object Keys {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val DESKTOP_MODE = booleanPreferencesKey("desktop_mode")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val AUTO_CACHE_REPEAT = booleanPreferencesKey("auto_cache_repeat_visits")
        val OFFLINE_FULL_BUNDLE = booleanPreferencesKey("offline_full_bundle")
        val SPEED_PROFILE = stringPreferencesKey("speed_profile")
        val BLOCK_AUTOPLAY = booleanPreferencesKey("block_autoplay")
        val OPEN_SAVED_AS_APP = booleanPreferencesKey("open_saved_sites_as_app")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BOTTOM_ADDRESS_BAR = booleanPreferencesKey("bottom_address_bar")
        val DARK_WEB_PAGES = booleanPreferencesKey("dark_web_pages")
        val LOCK_INCOGNITO_TABS = booleanPreferencesKey("lock_incognito_tabs")
        val SITE_TEXT_ZOOM_JSON = stringPreferencesKey("site_text_zoom_json")
        val SITE_PERMISSIONS_JSON = stringPreferencesKey("site_permissions_json")
        val CUSTOM_ALLOWLIST_JSON = stringPreferencesKey("custom_allowlist_json")
        val CUSTOM_BLOCKLIST_JSON = stringPreferencesKey("custom_blocklist_json")
        val SIGNED_IN_SITES_JSON = stringPreferencesKey("signed_in_sites_json")
        val READER_FONT_SCALE = floatPreferencesKey("reader_font_scale")
        val READER_THEME = stringPreferencesKey("reader_theme")
        val ANTI_TAMPER_PIN_HASH = stringPreferencesKey("anti_tamper_pin_hash")
        val FAILED_PIN_ATTEMPTS = intPreferencesKey("failed_pin_attempts")
        val PIN_LOCKED_UNTIL = stringPreferencesKey("pin_locked_until_millis")
        val SAFE_APK_ALLOWLIST_JSON = stringPreferencesKey("safe_apk_allowlist_json")
        val APK_COOLDOWN_MINUTES = intPreferencesKey("apk_cooldown_minutes")
        val STRICT_DNS_PROVIDER = stringPreferencesKey("strict_dns_provider")
        val DNS_VPN_AUTO_START = booleanPreferencesKey("dns_vpn_auto_start")
        val PRIVATE_DNS_AUTO_RESTORE = booleanPreferencesKey("private_dns_auto_restore")
        val DNS_BLOCKED_LOGS_JSON = stringPreferencesKey("dns_blocked_logs_json")
        val APK_SCAN_LOGS_JSON = stringPreferencesKey("apk_scan_logs_json")
        val BLOCKED_COUNT = intPreferencesKey("blocked_threat_count")
        val BLOCKED_TRACKER_COUNT = intPreferencesKey("blocked_tracker_count")
    }

    private fun parseSiteZoomMap(raw: String?): Map<String, Int> =
        Companion.parseSiteZoomMap(raw)

    val preferences: Flow<BrowserPreferences> = context.sakeAuraPrefs.data.map { prefs ->
        val engineName = prefs[Keys.SEARCH_ENGINE] ?: SearchEngine.GOOGLE.name
        val engine = runCatching { SearchEngine.valueOf(engineName) }.getOrDefault(SearchEngine.GOOGLE)
        val profileName = prefs[Keys.SPEED_PROFILE] ?: SpeedProfile.BALANCED.name
        val profile = runCatching { SpeedProfile.valueOf(profileName) }.getOrDefault(SpeedProfile.BALANCED)
        val themeName = prefs[Keys.THEME_MODE] ?: AppThemeMode.SYSTEM.name
        val themeMode = runCatching { AppThemeMode.valueOf(themeName) }.getOrDefault(AppThemeMode.SYSTEM)
        val readerThemeName = prefs[Keys.READER_THEME] ?: ReaderTheme.AUTO.name
        val readerTheme = runCatching { ReaderTheme.valueOf(readerThemeName) }.getOrDefault(ReaderTheme.AUTO)
        val readerFontScale = (prefs[Keys.READER_FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.6f)
        val siteZoomMap = parseSiteZoomMap(prefs[Keys.SITE_TEXT_ZOOM_JSON])
        val sitePermissions = parseSitePermissionsJson(prefs[Keys.SITE_PERMISSIONS_JSON])
        val allowlist = parseDomainRulesJson(prefs[Keys.CUSTOM_ALLOWLIST_JSON])
        val blocklist = parseDomainRulesJson(prefs[Keys.CUSTOM_BLOCKLIST_JSON])
        val signedInSites = parseSignedInSitesJson(prefs[Keys.SIGNED_IN_SITES_JSON])
        val safeApkAllowlist = parseDomainRulesJson(prefs[Keys.SAFE_APK_ALLOWLIST_JSON])
        val apkCooldownMinutes = (prefs[Keys.APK_COOLDOWN_MINUTES] ?: 5).coerceIn(0, 60)
        val dnsProviderName = prefs[Keys.STRICT_DNS_PROVIDER] ?: StrictDnsProvider.CLEANBROWSING_ADULT.name
        val dnsProvider = runCatching { StrictDnsProvider.valueOf(dnsProviderName) }
            .getOrDefault(StrictDnsProvider.CLEANBROWSING_ADULT)
        val lockedUntilMillis = prefs[Keys.PIN_LOCKED_UNTIL]?.toLongOrNull() ?: 0L
        val dnsBlockedLogs = parseDnsBlockedLogsJson(prefs[Keys.DNS_BLOCKED_LOGS_JSON])
        val apkScanLogs = parseApkScanLogsJson(prefs[Keys.APK_SCAN_LOGS_JSON])
        BrowserPreferences(
            searchEngine = engine,
            desktopModeByDefault = prefs[Keys.DESKTOP_MODE] ?: false,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            autoCacheRepeatVisits = prefs[Keys.AUTO_CACHE_REPEAT] ?: false,
            offlineFullBundle = prefs[Keys.OFFLINE_FULL_BUNDLE] ?: true,
            speedProfile = profile,
            blockAutoplay = prefs[Keys.BLOCK_AUTOPLAY] ?: true,
            openSavedSitesAsApp = prefs[Keys.OPEN_SAVED_AS_APP] ?: true,
            themeMode = themeMode,
            bottomAddressBar = prefs[Keys.BOTTOM_ADDRESS_BAR] ?: false,
            darkWebPages = prefs[Keys.DARK_WEB_PAGES] ?: false,
            lockIncognitoTabs = prefs[Keys.LOCK_INCOGNITO_TABS] ?: false,
            siteTextZoomMap = siteZoomMap,
            sitePermissions = sitePermissions,
            customAllowlistDomains = allowlist,
            customBlocklistDomains = blocklist,
            signedInSites = signedInSites,
            readerFontScale = readerFontScale,
            readerTheme = readerTheme,
            antiTamperPinHash = prefs[Keys.ANTI_TAMPER_PIN_HASH].orEmpty(),
            failedPinAttempts = (prefs[Keys.FAILED_PIN_ATTEMPTS] ?: 0).coerceAtLeast(0),
            pinLockedUntilMillis = lockedUntilMillis,
            safeApkAllowlistDomains = safeApkAllowlist,
            apkCooldownMinutes = apkCooldownMinutes,
            strictDnsProvider = dnsProvider,
            dnsVpnAutoStartEnabled = prefs[Keys.DNS_VPN_AUTO_START] ?: false,
            privateDnsAutoRestoreEnabled = prefs[Keys.PRIVATE_DNS_AUTO_RESTORE] ?: true,
            dnsBlockedLogs = dnsBlockedLogs,
            apkScanLogs = apkScanLogs,
            blockedThreatCount = prefs[Keys.BLOCKED_COUNT] ?: 0,
            blockedTrackerCount = prefs[Keys.BLOCKED_TRACKER_COUNT] ?: 0
        )
    }

    val bookmarks: Flow<List<BookmarkEntity>> get() = dao.observeBookmarks()
    val history: Flow<List<HistoryEntity>> get() = dao.observeHistory()
    val downloads: Flow<List<DownloadEntity>> get() = dao.observeDownloads()
    val offlineSites: Flow<List<OfflineSiteEntity>> get() = dao.observeOfflineSites()

    suspend fun ensureDefaultSpeedDials() {
        // Intentionally empty: Speed Dial stays clean until the user adds their own shortcuts.
    }

    suspend fun addSpeedDialShortcut(title: String, url: String) {
        if (url.isBlank()) return
        val existing = dao.getBookmarkByUrl(url)
        if (existing == null) {
            dao.insertBookmark(
                BookmarkEntity(
                    title = title.ifBlank { url }.take(80),
                    url = url,
                    isSpeedDial = true
                )
            )
        }
    }

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.sakeAuraPrefs.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setDesktopModeByDefault(enabled: Boolean) {
        context.sakeAuraPrefs.edit { it[Keys.DESKTOP_MODE] = enabled }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.sakeAuraPrefs.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setAutoCacheRepeatVisits(enabled: Boolean) {
        context.sakeAuraPrefs.edit { it[Keys.AUTO_CACHE_REPEAT] = enabled }
    }

    suspend fun setOfflineFullBundle(enabled: Boolean) {
        context.sakeAuraPrefs.edit { it[Keys.OFFLINE_FULL_BUNDLE] = enabled }
    }

    suspend fun setSpeedProfile(profile: SpeedProfile) {
        context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BOOT_SPEED_PROFILE, profile.name)
            .apply()
        val autoBlockAutoplay = profile != SpeedProfile.FULL
        context.sakeAuraPrefs.edit {
            it[Keys.SPEED_PROFILE] = profile.name
            it[Keys.BLOCK_AUTOPLAY] = autoBlockAutoplay
        }
    }

    suspend fun setBlockAutoplay(enabled: Boolean) {
        context.sakeAuraPrefs.edit { it[Keys.BLOCK_AUTOPLAY] = enabled }
    }

    suspend fun setOpenSavedSitesAsApp(enabled: Boolean) {
        context.sakeAuraPrefs.edit { it[Keys.OPEN_SAVED_AS_APP] = enabled }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BOOT_THEME_MODE, mode.name)
            .apply()
        context.sakeAuraPrefs.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setBottomAddressBar(enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BOOT_BOTTOM_BAR, enabled)
            .apply()
        context.sakeAuraPrefs.edit { it[Keys.BOTTOM_ADDRESS_BAR] = enabled }
    }

    suspend fun setDarkWebPages(enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BOOT_DARK_WEB, enabled)
            .apply()
        context.sakeAuraPrefs.edit { it[Keys.DARK_WEB_PAGES] = enabled }
    }

    suspend fun setLockIncognitoTabs(enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PERF_BOOT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BOOT_LOCK_INCOGNITO, enabled)
            .apply()
        context.sakeAuraPrefs.edit { it[Keys.LOCK_INCOGNITO_TABS] = enabled }
    }

    suspend fun setSiteTextZoom(host: String, zoomPercent: Int) {
        val cleanHost = normalizeZoomHost(host)
        if (cleanHost.isBlank()) return
        context.sakeAuraPrefs.edit { prefs ->
            val current = Companion.parseSiteZoomMap(prefs[Keys.SITE_TEXT_ZOOM_JSON])
            val updated = updateSiteZoomEntry(current, cleanHost, zoomPercent)
            prefs[Keys.SITE_TEXT_ZOOM_JSON] = serializeSiteZoomMap(updated)
        }
    }

    suspend fun setSitePermission(host: String, permKey: String, allow: Boolean) {
        val entryKey = sitePermissionEntryKey(host, permKey) ?: return
        context.sakeAuraPrefs.edit { prefs ->
            val current = parseSitePermissionsJson(prefs[Keys.SITE_PERMISSIONS_JSON])
            val updated = updateSitePermissionEntry(current, entryKey, allow)
            prefs[Keys.SITE_PERMISSIONS_JSON] = serializeSitePermissionsJson(updated)
        }
    }

    suspend fun removeSitePermission(host: String, permKey: String) {
        val entryKey = sitePermissionEntryKey(host, permKey) ?: return
        context.sakeAuraPrefs.edit { prefs ->
            val current = parseSitePermissionsJson(prefs[Keys.SITE_PERMISSIONS_JSON]).toMutableMap()
            current.remove(entryKey)
            prefs[Keys.SITE_PERMISSIONS_JSON] = serializeSitePermissionsJson(current)
        }
    }

    suspend fun clearAllSitePermissions() {
        context.sakeAuraPrefs.edit { prefs ->
            prefs.remove(Keys.SITE_PERMISSIONS_JSON)
        }
    }

    suspend fun addCustomBlocklistDomain(raw: String): String? {
        val normalized = ProxyAndSafetyDetector.normalizeDomainRule(raw) ?: return null
        context.sakeAuraPrefs.edit { prefs ->
            val currentBlock = parseDomainRulesJson(prefs[Keys.CUSTOM_BLOCKLIST_JSON]).toMutableSet()
            val currentAllow = parseDomainRulesJson(prefs[Keys.CUSTOM_ALLOWLIST_JSON]).toMutableSet()
            currentBlock.add(normalized)
            currentAllow.remove(normalized)
            prefs[Keys.CUSTOM_BLOCKLIST_JSON] = serializeDomainRulesJson(currentBlock)
            prefs[Keys.CUSTOM_ALLOWLIST_JSON] = serializeDomainRulesJson(currentAllow)
        }
        return normalized
    }

    suspend fun removeCustomBlocklistDomain(domain: String) {
        val normalized = ProxyAndSafetyDetector.normalizeDomainRule(domain) ?: domain.trim().lowercase(Locale.US)
        context.sakeAuraPrefs.edit { prefs ->
            val updated = parseDomainRulesJson(prefs[Keys.CUSTOM_BLOCKLIST_JSON]).toMutableSet().apply {
                remove(normalized)
            }
            prefs[Keys.CUSTOM_BLOCKLIST_JSON] = serializeDomainRulesJson(updated)
        }
    }

    suspend fun addCustomAllowlistDomain(raw: String): String? {
        val normalized = ProxyAndSafetyDetector.normalizeDomainRule(raw) ?: return null
        context.sakeAuraPrefs.edit { prefs ->
            val currentAllow = parseDomainRulesJson(prefs[Keys.CUSTOM_ALLOWLIST_JSON]).toMutableSet()
            val currentBlock = parseDomainRulesJson(prefs[Keys.CUSTOM_BLOCKLIST_JSON]).toMutableSet()
            currentAllow.add(normalized)
            currentBlock.remove(normalized)
            prefs[Keys.CUSTOM_ALLOWLIST_JSON] = serializeDomainRulesJson(currentAllow)
            prefs[Keys.CUSTOM_BLOCKLIST_JSON] = serializeDomainRulesJson(currentBlock)
        }
        return normalized
    }

    suspend fun removeCustomAllowlistDomain(domain: String) {
        val normalized = ProxyAndSafetyDetector.normalizeDomainRule(domain) ?: domain.trim().lowercase(Locale.US)
        context.sakeAuraPrefs.edit { prefs ->
            val updated = parseDomainRulesJson(prefs[Keys.CUSTOM_ALLOWLIST_JSON]).toMutableSet().apply {
                remove(normalized)
            }
            prefs[Keys.CUSTOM_ALLOWLIST_JSON] = serializeDomainRulesJson(updated)
        }
    }

    suspend fun recordSignedInSite(url: String, title: String) {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return
        context.sakeAuraPrefs.edit { prefs ->
            val current = parseSignedInSitesJson(prefs[Keys.SIGNED_IN_SITES_JSON])
            val updated = upsertSignedInSite(current, url, title)
            prefs[Keys.SIGNED_IN_SITES_JSON] = serializeSignedInSitesJson(updated)
        }
    }

    suspend fun removeSignedInSite(host: String) {
        val clean = normalizeZoomHost(host)
        if (clean.isBlank()) return
        context.sakeAuraPrefs.edit { prefs ->
            val current = parseSignedInSitesJson(prefs[Keys.SIGNED_IN_SITES_JSON])
            val updated = current.filterNot { it.host == clean }
            prefs[Keys.SIGNED_IN_SITES_JSON] = serializeSignedInSitesJson(updated)
        }
    }

    suspend fun setReaderFontScale(scale: Float) {
        val clamped = scale.coerceIn(0.85f, 1.6f)
        context.sakeAuraPrefs.edit { it[Keys.READER_FONT_SCALE] = clamped }
    }

    suspend fun setReaderTheme(theme: ReaderTheme) {
        context.sakeAuraPrefs.edit { it[Keys.READER_THEME] = theme.name }
    }

    suspend fun setAntiTamperPinHash(hash: String) {
        context.sakeAuraPrefs.edit { prefs ->
            prefs[Keys.ANTI_TAMPER_PIN_HASH] = hash
            prefs[Keys.FAILED_PIN_ATTEMPTS] = 0
            prefs[Keys.PIN_LOCKED_UNTIL] = "0"
        }
    }

    suspend fun recordPinLockoutState(failedAttempts: Int, lockedUntilMillis: Long) {
        context.sakeAuraPrefs.edit { prefs ->
            prefs[Keys.FAILED_PIN_ATTEMPTS] = failedAttempts.coerceAtLeast(0)
            prefs[Keys.PIN_LOCKED_UNTIL] = lockedUntilMillis.coerceAtLeast(0L).toString()
        }
    }

    suspend fun addSafeApkAllowlistDomain(raw: String): String? {
        val normalized = ProxyAndSafetyDetector.normalizeDomainRule(raw) ?: return null
        context.sakeAuraPrefs.edit { prefs ->
            val current = parseDomainRulesJson(prefs[Keys.SAFE_APK_ALLOWLIST_JSON]).toMutableSet()
            current.add(normalized)
            prefs[Keys.SAFE_APK_ALLOWLIST_JSON] = serializeDomainRulesJson(current)
        }
        return normalized
    }

    suspend fun removeSafeApkAllowlistDomain(domain: String) {
        val normalized = ProxyAndSafetyDetector.normalizeDomainRule(domain) ?: domain.trim().lowercase(Locale.US)
        context.sakeAuraPrefs.edit { prefs ->
            val updated = parseDomainRulesJson(prefs[Keys.SAFE_APK_ALLOWLIST_JSON]).toMutableSet().apply {
                remove(normalized)
            }
            prefs[Keys.SAFE_APK_ALLOWLIST_JSON] = serializeDomainRulesJson(updated)
        }
    }

    suspend fun setApkCooldownMinutes(minutes: Int) {
        context.sakeAuraPrefs.edit { it[Keys.APK_COOLDOWN_MINUTES] = minutes.coerceIn(0, 60) }
    }

    suspend fun setStrictDnsProvider(provider: StrictDnsProvider) {
        DnsBootPrefs.saveProvider(context, provider)
        context.sakeAuraPrefs.edit { it[Keys.STRICT_DNS_PROVIDER] = provider.name }
    }

    suspend fun setDnsVpnAutoStartEnabled(enabled: Boolean) {
        DnsBootPrefs.setAutoStart(context, enabled)
        context.sakeAuraPrefs.edit { it[Keys.DNS_VPN_AUTO_START] = enabled }
    }

    suspend fun setPrivateDnsAutoRestoreEnabled(enabled: Boolean) {
        DnsBootPrefs.setPrivateDnsAutoRestore(context, enabled)
        context.sakeAuraPrefs.edit { it[Keys.PRIVATE_DNS_AUTO_RESTORE] = enabled }
    }

    suspend fun saveDnsBlockedLogs(entries: List<DnsBlockedLogEntry>) {
        context.sakeAuraPrefs.edit {
            it[Keys.DNS_BLOCKED_LOGS_JSON] = serializeDnsBlockedLogsJson(entries)
        }
    }

    suspend fun clearDnsBlockedLogs() {
        context.sakeAuraPrefs.edit { it[Keys.DNS_BLOCKED_LOGS_JSON] = "[]" }
    }

    suspend fun appendApkScanLog(entry: ApkScanLogEntry) {
        context.sakeAuraPrefs.edit { prefs ->
            val current = parseApkScanLogsJson(prefs[Keys.APK_SCAN_LOGS_JSON])
            val updated = (listOf(entry) + current).take(MAX_APK_SCAN_LOGS)
            prefs[Keys.APK_SCAN_LOGS_JSON] = serializeApkScanLogsJson(updated)
        }
    }

    suspend fun clearApkScanLogs() {
        context.sakeAuraPrefs.edit { it[Keys.APK_SCAN_LOGS_JSON] = "[]" }
    }

    suspend fun updateBookmark(id: Long, title: String, url: String) {
        if (url.isBlank()) return
        dao.updateBookmark(id, title.ifBlank { url }.take(80), url)
    }

    suspend fun incrementBlockedThreatCount() {
        context.sakeAuraPrefs.edit { prefs ->
            prefs[Keys.BLOCKED_COUNT] = (prefs[Keys.BLOCKED_COUNT] ?: 0) + 1
        }
    }

    suspend fun incrementBlockedTrackerCount(delta: Int) {
        if (delta <= 0) return
        context.sakeAuraPrefs.edit { prefs ->
            prefs[Keys.BLOCKED_TRACKER_COUNT] = (prefs[Keys.BLOCKED_TRACKER_COUNT] ?: 0) + delta
        }
    }

    suspend fun toggleBookmark(title: String, url: String, currentlyBookmarked: Boolean) {
        if (currentlyBookmarked) {
            dao.deleteBookmarkByUrl(url)
        } else {
            dao.insertBookmark(BookmarkEntity(title = title.ifBlank { url }, url = url, isSpeedDial = true))
        }
    }

    suspend fun deleteBookmark(id: Long) = dao.deleteBookmarkById(id)

    suspend fun addHistory(title: String, url: String) {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("sakeaura:") || url.startsWith("file:")) return
        dao.insertHistory(HistoryEntity(title = title.ifBlank { url }, url = url))
    }

    suspend fun deleteHistoryItem(id: Long) = dao.deleteHistoryById(id)

    suspend fun clearHistory() = dao.clearHistory()

    suspend fun createDownloadRecord(
        fileName: String,
        sourceUrl: String,
        localPath: String,
        mimeType: String,
        totalBytes: Long
    ): Long = dao.insertDownload(
        DownloadEntity(
            fileName = fileName,
            sourceUrl = sourceUrl,
            localPath = localPath,
            mimeType = mimeType,
            totalBytes = totalBytes,
            downloadedBytes = 0L,
            status = "DOWNLOADING"
        )
    )

    suspend fun updateDownload(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        localPath: String
    ) = dao.updateDownloadProgress(id, downloadedBytes, totalBytes, status, localPath)

    suspend fun deleteDownload(id: Long) = dao.deleteDownloadById(id)

    suspend fun getOfflineSite(normalizedUrl: String): OfflineSiteEntity? =
        dao.getOfflineSite(normalizedUrl)

    suspend fun getSyncableSites(): List<OfflineSiteEntity> = dao.getSyncableSites()

    suspend fun upsertOfflineSite(site: OfflineSiteEntity) = dao.upsertOfflineSite(site)

    suspend fun deleteOfflineSite(normalizedUrl: String) = dao.deleteOfflineSite(normalizedUrl)

    suspend fun clearAllOfflineSites() = dao.clearAllOfflineSites()

    suspend fun insertBookmarkIfMissing(title: String, url: String, isSpeedDial: Boolean) {
        if (url.isBlank()) return
        val existing = dao.getBookmarkByUrl(url)
        if (existing == null) {
            dao.insertBookmark(BookmarkEntity(title = title.ifBlank { url }, url = url, isSpeedDial = isSpeedDial))
        }
    }

    companion object {
        fun normalizeZoomHost(rawHost: String): String =
            rawHost.trim().lowercase(Locale.US).removePrefix("www.")

        fun clampZoomPercent(zoomPercent: Int): Int = zoomPercent.coerceIn(80, 150)

        fun parseSiteZoomMap(raw: String?): Map<String, Int> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val json = JSONObject(raw)
                buildMap {
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val host = normalizeZoomHost(keys.next())
                        val zoom = clampZoomPercent(json.optInt(host, 100))
                        if (host.isNotBlank() && zoom != 100) {
                            put(host, zoom)
                        }
                    }
                }
            }.getOrDefault(emptyMap())
        }

        fun updateSiteZoomEntry(
            existing: Map<String, Int>,
            rawHost: String,
            zoomPercent: Int
        ): Map<String, Int> {
            val cleanHost = normalizeZoomHost(rawHost)
            if (cleanHost.isBlank()) return existing
            val clamped = clampZoomPercent(zoomPercent)
            val next = existing.toMutableMap()
            if (clamped == 100) {
                next.remove(cleanHost)
            } else {
                if (next.size >= 60 && !next.containsKey(cleanHost)) {
                    next.keys.firstOrNull()?.let { next.remove(it) }
                }
                next[cleanHost] = clamped
            }
            return next
        }

        fun serializeSiteZoomMap(map: Map<String, Int>): String {
            val json = JSONObject()
            map.forEach { (k, v) -> json.put(k, clampZoomPercent(v)) }
            return json.toString()
        }

        fun parseDomainRulesJson(raw: String?): Set<String> {
            if (raw.isNullOrBlank()) return emptySet()
            return runCatching {
                val arr = JSONArray(raw)
                buildSet {
                    for (i in 0 until arr.length()) {
                        val norm = ProxyAndSafetyDetector.normalizeDomainRule(arr.optString(i, ""))
                        if (norm != null) add(norm)
                    }
                }
            }.getOrDefault(emptySet())
        }

        fun serializeDomainRulesJson(domains: Set<String>): String {
            val arr = JSONArray()
            domains.mapNotNull { ProxyAndSafetyDetector.normalizeDomainRule(it) }
                .distinct()
                .sorted()
                .take(100)
                .forEach { arr.put(it) }
            return arr.toString()
        }

        fun parseSignedInSitesJson(raw: String?): List<SignedInSiteRecord> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val host = normalizeZoomHost(obj.optString("host", ""))
                        val url = obj.optString("url", "").trim()
                        val title = obj.optString("title", "").trim().ifBlank { host }
                        val detectedAt = obj.optLong("lastDetectedAt", 0L)
                        if (host.isNotBlank() && (url.startsWith("http://", true) || url.startsWith("https://", true))) {
                            add(SignedInSiteRecord(host = host, url = url, title = title, lastDetectedAt = detectedAt))
                        }
                    }
                }.sortedByDescending { it.lastDetectedAt }
            }.getOrDefault(emptyList())
        }

        fun serializeSignedInSitesJson(sites: List<SignedInSiteRecord>): String {
            val arr = JSONArray()
            sites.take(25).forEach { site ->
                arr.put(
                    JSONObject().apply {
                        put("host", site.host)
                        put("url", site.url)
                        put("title", site.title)
                        put("lastDetectedAt", site.lastDetectedAt)
                    }
                )
            }
            return arr.toString()
        }

        fun upsertSignedInSite(
            existing: List<SignedInSiteRecord>,
            url: String,
            title: String,
            nowMillis: Long = System.currentTimeMillis()
        ): List<SignedInSiteRecord> {
            val parsedHost = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
            val cleanHost = normalizeZoomHost(parsedHost)
            if (cleanHost.isBlank()) return existing
            val cleanTitle = title.trim().ifBlank { cleanHost }.take(80)
            val record = SignedInSiteRecord(
                host = cleanHost,
                url = url.trim(),
                title = cleanTitle,
                lastDetectedAt = nowMillis
            )
            return (listOf(record) + existing.filterNot { it.host == cleanHost }).take(25)
        }

        const val PERM_GEOLOCATION = "geolocation"
        const val PERM_NOTIFICATIONS = "notifications"
        const val PERM_PROTECTED_MEDIA = "protected_media"

        fun normalizePermissionKey(permKey: String): String =
            permKey.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9_]+"), "")

        fun sitePermissionEntryKey(host: String, permKey: String): String? {
            val cleanHost = normalizeZoomHost(host)
            val cleanPerm = normalizePermissionKey(permKey)
            if (cleanHost.isBlank() || cleanPerm.isBlank()) return null
            return "$cleanHost|$cleanPerm"
        }

        fun permissionDisplayLabel(permKey: String): String = when (normalizePermissionKey(permKey)) {
            PERM_GEOLOCATION -> "Location"
            PERM_NOTIFICATIONS -> "Notifications"
            PERM_PROTECTED_MEDIA -> "Protected Media Playback"
            "xr" -> "XR / VR Device"
            else -> "Site Permission"
        }

        fun parseSitePermissionsJson(raw: String?): Map<String, Boolean> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val json = JSONObject(raw)
                buildMap {
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val rawKey = keys.next()
                        val parts = rawKey.split('|', limit = 2)
                        if (parts.size == 2) {
                            val canonical = sitePermissionEntryKey(parts[0], parts[1])
                            if (canonical != null) {
                                put(canonical, json.optBoolean(rawKey, false))
                            }
                        }
                    }
                }
            }.getOrDefault(emptyMap())
        }

        fun updateSitePermissionEntry(
            existing: Map<String, Boolean>,
            entryKey: String,
            allow: Boolean
        ): Map<String, Boolean> {
            val next = existing.toMutableMap()
            if (next.size >= 120 && !next.containsKey(entryKey)) {
                next.keys.firstOrNull()?.let { next.remove(it) }
            }
            next[entryKey] = allow
            return next
        }

        fun serializeSitePermissionsJson(map: Map<String, Boolean>): String {
            val json = JSONObject()
            map.entries.take(120).forEach { (k, v) -> json.put(k, v) }
            return json.toString()
        }

        fun extractPermissionsForHost(map: Map<String, Boolean>, host: String): List<Pair<String, Boolean>> {
            val cleanHost = normalizeZoomHost(host)
            if (cleanHost.isBlank()) return emptyList()
            val prefix = "$cleanHost|"
            return map.entries
                .filter { it.key.startsWith(prefix) }
                .map { it.key.removePrefix(prefix) to it.value }
                .sortedBy { permissionDisplayLabel(it.first) }
        }

        const val MAX_APK_SCAN_LOGS = 40

        fun parseDnsBlockedLogsJson(raw: String?): List<DnsBlockedLogEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val domain = obj.optString("domain", "").trim()
                        if (domain.isNotBlank()) {
                            add(
                                DnsBlockedLogEntry(
                                    domain = domain,
                                    categoryLabel = obj.optString("category", "Blocked").ifBlank { "Blocked" },
                                    timestampMillis = obj.optLong("ts", 0L)
                                )
                            )
                        }
                    }
                }.sortedByDescending { it.timestampMillis }.take(DnsBlockedLogBuffer.MAX_ENTRIES)
            }.getOrDefault(emptyList())
        }

        fun serializeDnsBlockedLogsJson(entries: List<DnsBlockedLogEntry>): String {
            val arr = JSONArray()
            entries.take(DnsBlockedLogBuffer.MAX_ENTRIES).forEach { entry ->
                arr.put(
                    JSONObject().apply {
                        put("domain", entry.domain)
                        put("category", entry.categoryLabel)
                        put("ts", entry.timestampMillis)
                    }
                )
            }
            return arr.toString()
        }

        fun parseApkScanLogsJson(raw: String?): List<ApkScanLogEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val fileName = obj.optString("fileName", "").trim()
                        if (fileName.isNotBlank()) {
                            val outcomeName = obj.optString("outcome", ApkScanOutcome.REJECTED_DELETED.name)
                            val outcome = runCatching { ApkScanOutcome.valueOf(outcomeName) }
                                .getOrDefault(ApkScanOutcome.REJECTED_DELETED)
                            add(
                                ApkScanLogEntry(
                                    fileName = fileName,
                                    packageName = obj.optString("packageName", ""),
                                    appLabel = obj.optString("appLabel", ""),
                                    outcome = outcome,
                                    reason = obj.optString("reason", ""),
                                    sha256Short = obj.optString("sha256Short", ""),
                                    timestampMillis = obj.optLong("ts", 0L)
                                )
                            )
                        }
                    }
                }.sortedByDescending { it.timestampMillis }.take(MAX_APK_SCAN_LOGS)
            }.getOrDefault(emptyList())
        }

        fun serializeApkScanLogsJson(entries: List<ApkScanLogEntry>): String {
            val arr = JSONArray()
            entries.take(MAX_APK_SCAN_LOGS).forEach { entry ->
                arr.put(
                    JSONObject().apply {
                        put("fileName", entry.fileName)
                        put("packageName", entry.packageName)
                        put("appLabel", entry.appLabel)
                        put("outcome", entry.outcome.name)
                        put("reason", entry.reason)
                        put("sha256Short", entry.sha256Short)
                        put("ts", entry.timestampMillis)
                    }
                )
            }
            return arr.toString()
        }
    }
}
