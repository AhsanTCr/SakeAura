package com.example.data

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.example.R
import com.example.shield.SearchEngine
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class CloudBookmark(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val url: String = "",
    val speedDial: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudOfflineSite(
    @DocumentId val id: String = "",
    val userId: String = "",
    val normalizedUrl: String = "",
    val host: String = "",
    val title: String = "",
    val visitCount: Long = 1L,
    val pinnedOffline: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val sizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudPreferences(
    @DocumentId val id: String = "",
    val userId: String = "",
    val searchEngine: String = SearchEngine.GOOGLE.name,
    val desktopDefault: Boolean = false,
    val autoUpdates: Boolean = true,
    val autoCache: Boolean = true,
    val fullBundle: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class CloudSyncSummary(
    val syncedBookmarks: Int,
    val syncedOfflineSites: Int,
    val pulledBookmarks: List<CloudBookmark>,
    val pulledOfflineSites: List<CloudOfflineSite>,
    val pulledPreferences: CloudPreferences?
)

class CloudSyncRepository(context: Context) {

    private val databaseId = context.applicationContext.getString(R.string.firestore_database_id)
    private val db: FirebaseFirestore? = runCatching {
        FirebaseFirestore.getInstance(databaseId)
    }.getOrNull()
    private val auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull()

    private fun requireUserId(): String {
        val uid = auth?.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing cloud sync.")
        }
        return uid
    }

    private fun firestoreOrThrow(): FirebaseFirestore =
        db ?: throw IllegalStateException("Cloud sync database is unavailable.")

    suspend fun syncAll(
        localBookmarks: List<BookmarkEntity>,
        localOfflineSites: List<OfflineSiteEntity>,
        localPreferences: BrowserPreferences
    ): Result<CloudSyncSummary> {
        val uid = auth?.currentUser?.uid
        if (uid.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Sign in with Google to sync data across devices."))
        }
        val firestore = runCatching { firestoreOrThrow() }.getOrElse { return Result.failure(it) }
        val userDoc = firestore.collection("users").document(uid)

        return try {
            // 1. Push local bookmarks (deterministic doc IDs from URL hash)
            val validBookmarks = localBookmarks.filter { it.url.isNotBlank() && it.url.length <= 2048 }
            for (bookmark in validBookmarks.take(60)) {
                val docId = docIdForKey("bm_${bookmark.url}")
                val docRef = userDoc.collection("bookmarks").document(docId)
                val existing = docRef.get().await()
                val title = bookmark.title.ifBlank { bookmark.url }.take(200)
                if (existing.exists()) {
                    docRef.update(
                        mapOf(
                            "title" to title,
                            "url" to bookmark.url,
                            "speedDial" to bookmark.isSpeedDial,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    docRef.set(
                        mapOf(
                            "userId" to uid,
                            "title" to title,
                            "url" to bookmark.url,
                            "speedDial" to bookmark.isSpeedDial,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            // 2. Push pinned & repeat-visited offline site metadata
            val validSites = localOfflineSites.filter {
                it.normalizedUrl.isNotBlank() && it.normalizedUrl.length <= 2048 &&
                    (it.isPinnedOffline || it.visitCount >= 2)
            }
            for (site in validSites.take(60)) {
                val docId = docIdForKey("site_${site.normalizedUrl}")
                val docRef = userDoc.collection("offlineSites").document(docId)
                val existing = docRef.get().await()
                val safeTitle = site.title.ifBlank { site.host.ifBlank { site.normalizedUrl } }.take(200)
                val safeHost = site.host.take(255)
                val safeVisits = site.visitCount.coerceIn(0, 1_000_000)
                val safeSize = site.sizeBytes.coerceIn(0L, 50_000_000L)
                val safeSyncedMs = site.lastSyncedAt.coerceAtLeast(0L)
                if (existing.exists()) {
                    docRef.update(
                        mapOf(
                            "normalizedUrl" to site.normalizedUrl,
                            "host" to safeHost,
                            "title" to safeTitle,
                            "visitCount" to safeVisits,
                            "pinnedOffline" to site.isPinnedOffline,
                            "lastSyncedAtMs" to safeSyncedMs,
                            "sizeBytes" to safeSize,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    docRef.set(
                        mapOf(
                            "userId" to uid,
                            "normalizedUrl" to site.normalizedUrl,
                            "host" to safeHost,
                            "title" to safeTitle,
                            "visitCount" to safeVisits,
                            "pinnedOffline" to site.isPinnedOffline,
                            "lastSyncedAtMs" to safeSyncedMs,
                            "sizeBytes" to safeSize,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            // 3. Push preferences doc
            val prefRef = userDoc.collection("preferences").document("default")
            val existingPref = prefRef.get().await()
            val safeEngine = localPreferences.searchEngine.name
            if (existingPref.exists()) {
                prefRef.update(
                    mapOf(
                        "searchEngine" to safeEngine,
                        "desktopDefault" to localPreferences.desktopModeByDefault,
                        "autoUpdates" to localPreferences.autoCheckUpdates,
                        "autoCache" to localPreferences.autoCacheRepeatVisits,
                        "fullBundle" to localPreferences.offlineFullBundle,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                prefRef.set(
                    mapOf(
                        "userId" to uid,
                        "searchEngine" to safeEngine,
                        "desktopDefault" to localPreferences.desktopModeByDefault,
                        "autoUpdates" to localPreferences.autoCheckUpdates,
                        "autoCache" to localPreferences.autoCacheRepeatVisits,
                        "fullBundle" to localPreferences.offlineFullBundle,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // 4. Pull remote state so multi-device changes merge cleanly
            val pulledBookmarks = userDoc.collection("bookmarks").get().await()
                .toObjects(CloudBookmark::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val pulledSites = userDoc.collection("offlineSites").get().await()
                .toObjects(CloudOfflineSite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val pulledPref = prefRef.get().await()
                .toObject(CloudPreferences::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            Result.success(
                CloudSyncSummary(
                    syncedBookmarks = pulledBookmarks.size,
                    syncedOfflineSites = pulledSites.size,
                    pulledBookmarks = pulledBookmarks,
                    pulledOfflineSites = pulledSites,
                    pulledPreferences = pulledPref
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun deleteSyncedBookmarkByUrl(url: String): Result<Unit> {
        val path = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/bookmarks"
        return try {
            val uid = requireUserId()
            val docId = docIdForKey("bm_$url")
            firestoreOrThrow().collection("users").document(uid)
                .collection("bookmarks").document(docId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSyncedOfflineSite(normalizedUrl: String): Result<Unit> {
        val path = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/offlineSites"
        return try {
            val uid = requireUserId()
            val docId = docIdForKey("site_$normalizedUrl")
            firestoreOrThrow().collection("users").document(uid)
                .collection("offlineSites").document(docId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun docIdForKey(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(40)
    }
}
