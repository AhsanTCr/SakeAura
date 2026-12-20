package com.example.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val isSpeedDial: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val sourceUrl: String,
    val localPath: String,
    val mimeType: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: String, // "DOWNLOADING", "COMPLETED", "FAILED"
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "offline_sites")
data class OfflineSiteEntity(
    @PrimaryKey val normalizedUrl: String,
    val host: String,
    val title: String,
    val localHtmlPath: String,
    val visitCount: Int = 1,
    val isPinnedOffline: Boolean = false,
    val lastSyncedAt: Long = System.currentTimeMillis(),
    val sizeBytes: Long = 0L,
    val contentHash: String = "",
    val pageCount: Int = 1,
    val isAuthenticatedSnapshot: Boolean = false
)

@Dao
interface BrowserDao {
    @Query("SELECT * FROM bookmarks ORDER BY isSpeedDial DESC, createdAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT COUNT(*) FROM bookmarks")
    suspend fun getBookmarkCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmarks(bookmarks: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: Long)

    @Query("UPDATE bookmarks SET title = :title, url = :url WHERE id = :id")
    suspend fun updateBookmark(id: Long, title: String, url: String)

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun getBookmarkByUrl(url: String): BookmarkEntity?

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteBookmarkByUrl(url: String)

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 200")
    fun observeHistory(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteHistoryById(id: Long)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeDownloads(): Flow<List<DownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(download: DownloadEntity): Long

    @Query(
        "UPDATE downloads SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, status = :status, localPath = :localPath WHERE id = :id"
    )
    suspend fun updateDownloadProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        localPath: String
    )

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteDownloadById(id: Long)

    @Query("SELECT * FROM offline_sites ORDER BY isPinnedOffline DESC, visitCount DESC, lastSyncedAt DESC")
    fun observeOfflineSites(): Flow<List<OfflineSiteEntity>>

    @Query("SELECT * FROM offline_sites WHERE normalizedUrl = :normalizedUrl LIMIT 1")
    suspend fun getOfflineSite(normalizedUrl: String): OfflineSiteEntity?

    @Query("SELECT * FROM offline_sites WHERE isPinnedOffline = 1 OR visitCount >= 2 ORDER BY lastSyncedAt DESC")
    suspend fun getSyncableSites(): List<OfflineSiteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOfflineSite(site: OfflineSiteEntity)

    @Query("DELETE FROM offline_sites WHERE normalizedUrl = :normalizedUrl")
    suspend fun deleteOfflineSite(normalizedUrl: String)

    @Query("DELETE FROM offline_sites")
    suspend fun clearAllOfflineSites()
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS offline_sites (
                normalizedUrl TEXT NOT NULL PRIMARY KEY,
                host TEXT NOT NULL,
                title TEXT NOT NULL,
                localHtmlPath TEXT NOT NULL,
                visitCount INTEGER NOT NULL,
                isPinnedOffline INTEGER NOT NULL,
                lastSyncedAt INTEGER NOT NULL,
                sizeBytes INTEGER NOT NULL,
                contentHash TEXT NOT NULL
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE offline_sites ADD COLUMN pageCount INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE offline_sites ADD COLUMN isAuthenticatedSnapshot INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(
    entities = [BookmarkEntity::class, HistoryEntity::class, DownloadEntity::class, OfflineSiteEntity::class],
    version = 3,
    exportSchema = false
)
abstract class SakeAuraDatabase : RoomDatabase() {
    abstract fun browserDao(): BrowserDao
}
