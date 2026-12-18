package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.example.shield.SearchEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sakeAuraPrefs by preferencesDataStore(name = "sakeaura_settings")

data class BrowserPreferences(
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val desktopModeByDefault: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val autoCacheRepeatVisits: Boolean = true,
    val offlineFullBundle: Boolean = true,
    val blockedThreatCount: Int = 0
)

class BrowserRepository(private val context: Context) {

    private val db: SakeAuraDatabase by lazy {
        Room.databaseBuilder(
            context.applicationContext,
            SakeAuraDatabase::class.java,
            "sakeaura.db"
        ).addMigrations(MIGRATION_1_2)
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
        val BLOCKED_COUNT = intPreferencesKey("blocked_threat_count")
    }

    val preferences: Flow<BrowserPreferences> = context.sakeAuraPrefs.data.map { prefs ->
        val engineName = prefs[Keys.SEARCH_ENGINE] ?: SearchEngine.GOOGLE.name
        val engine = runCatching { SearchEngine.valueOf(engineName) }.getOrDefault(SearchEngine.GOOGLE)
        BrowserPreferences(
            searchEngine = engine,
            desktopModeByDefault = prefs[Keys.DESKTOP_MODE] ?: false,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            autoCacheRepeatVisits = prefs[Keys.AUTO_CACHE_REPEAT] ?: true,
            offlineFullBundle = prefs[Keys.OFFLINE_FULL_BUNDLE] ?: true,
            blockedThreatCount = prefs[Keys.BLOCKED_COUNT] ?: 0
        )
    }

    val bookmarks: Flow<List<BookmarkEntity>> get() = dao.observeBookmarks()
    val history: Flow<List<HistoryEntity>> get() = dao.observeHistory()
    val downloads: Flow<List<DownloadEntity>> get() = dao.observeDownloads()
    val offlineSites: Flow<List<OfflineSiteEntity>> get() = dao.observeOfflineSites()

    suspend fun ensureDefaultSpeedDials() {
        if (dao.getBookmarkCount() == 0) {
            dao.insertBookmarks(
                listOf(
                    BookmarkEntity(title = "Google", url = "https://www.google.com/?safe=active", isSpeedDial = true),
                    BookmarkEntity(title = "Wikipedia", url = "https://www.wikipedia.org/", isSpeedDial = true),
                    BookmarkEntity(title = "GitHub", url = "https://github.com/Ahsantcr/sakeAura", isSpeedDial = true),
                    BookmarkEntity(title = "Docs", url = "https://docs.google.com/", isSpeedDial = true),
                    BookmarkEntity(title = "Khan Academy", url = "https://www.khanacademy.org/", isSpeedDial = true),
                    BookmarkEntity(title = "MDN Web", url = "https://developer.mozilla.org/", isSpeedDial = true)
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

    suspend fun incrementBlockedThreatCount() {
        context.sakeAuraPrefs.edit { prefs ->
            prefs[Keys.BLOCKED_COUNT] = (prefs[Keys.BLOCKED_COUNT] ?: 0) + 1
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
}
