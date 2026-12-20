package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.example.shield.SearchEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
    val readerFontScale: Float = 1.0f,
    val readerTheme: ReaderTheme = ReaderTheme.AUTO,
    val blockedThreatCount: Int = 0,
    val blockedTrackerCount: Int = 0
)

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
        val READER_FONT_SCALE = floatPreferencesKey("reader_font_scale")
        val READER_THEME = stringPreferencesKey("reader_theme")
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
            readerFontScale = readerFontScale,
            readerTheme = readerTheme,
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

    suspend fun setReaderFontScale(scale: Float) {
        val clamped = scale.coerceIn(0.85f, 1.6f)
        context.sakeAuraPrefs.edit { it[Keys.READER_FONT_SCALE] = clamped }
    }

    suspend fun setReaderTheme(theme: ReaderTheme) {
        context.sakeAuraPrefs.edit { it[Keys.READER_THEME] = theme.name }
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
    }
}
