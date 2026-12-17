package com.example.updater

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ReleaseMetadata(
    val tagName: String,
    val versionCode: Int,
    val versionName: String,
    val apkDownloadUrl: String,
    val expectedApkSha256: String?,
    val releaseNotes: String
)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpToDate(val currentVersionName: String, val currentVersionCode: Int) : UpdateState()
    data class UpdateAvailable(val release: ReleaseMetadata) : UpdateState()
    data class Downloading(val release: ReleaseMetadata, val progressPercent: Int) : UpdateState()
    data class ReadyToInstall(val release: ReleaseMetadata, val apkFile: File) : UpdateState()
    data class Installing(val release: ReleaseMetadata) : UpdateState()
    data class Error(val message: String) : UpdateState()
}

class ApkInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirmIntent?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(it)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                GitHubSelfUpdater.notifyInstallOutcome(success = true, message = "SakeAura updated successfully.")
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?: "Package installation failed (status $status)"
                GitHubSelfUpdater.notifyInstallOutcome(success = false, message = msg)
            }
        }
    }
}

object GitHubSelfUpdater {
    private const val REPO_OWNER = "Ahsantcr"
    private const val REPO_NAME = "sakeAura"
    private const val API_LATEST_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val WEB_LATEST_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    fun notifyInstallOutcome(success: Boolean, message: String) {
        if (success) {
            _state.value = UpdateState.UpToDate(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
        } else {
            _state.value = UpdateState.Error(message)
        }
    }

    suspend fun checkForUpdate(silentIfUpToDate: Boolean = false) = withContext(Dispatchers.IO) {
        if (!silentIfUpToDate) {
            _state.value = UpdateState.Checking
        }
        val release = runCatching { fetchLatestViaApi() }.getOrNull()
            ?: runCatching { fetchLatestViaHtmlFallback() }.getOrNull()

        if (release == null) {
            if (!silentIfUpToDate) {
                _state.value = UpdateState.Error("Unable to reach GitHub releases for $REPO_OWNER/$REPO_NAME.")
            }
            return@withContext
        }

        val currentCode = BuildConfig.VERSION_CODE
        if (release.versionCode > currentCode ||
            (release.versionCode == 0 && compareVersionNames(release.versionName, BuildConfig.VERSION_NAME) > 0)
        ) {
            _state.value = UpdateState.UpdateAvailable(release)
        } else {
            if (!silentIfUpToDate) {
                _state.value = UpdateState.UpToDate(BuildConfig.VERSION_NAME, currentCode)
            }
        }
    }

    private fun fetchLatestViaApi(): ReleaseMetadata? {
        val request = Request.Builder()
            .url(API_LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "SakeAura/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val bodyStr = resp.body?.string() ?: return null
            val json = JSONObject(bodyStr)
            val tag = json.optString("tag_name")
            val body = json.optString("body")
            val assets = json.optJSONArray("assets") ?: return null
            val apkAssets = mutableListOf<Pair<String, String>>()
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkAssets.add(name to asset.optString("browser_download_url"))
                }
            }
            val (selectedAbi, finalUrl) = selectBestApkForDevice(apkAssets) ?: return null
            return ReleaseMetadata(
                tagName = tag,
                versionCode = parseVersionCode(body, tag),
                versionName = parseVersionName(body, tag),
                apkDownloadUrl = finalUrl,
                expectedApkSha256 = parseSha256ForAbi(body, selectedAbi),
                releaseNotes = body
            )
        }
    }

    private fun fetchLatestViaHtmlFallback(): ReleaseMetadata? {
        val req = Request.Builder()
            .url(WEB_LATEST_URL)
            .header("User-Agent", "SakeAura/${BuildConfig.VERSION_NAME}")
            .build()
        val resolvedTag = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.request.url.pathSegments.lastOrNull()
        } ?: return null

        val expandedUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/expanded_assets/$resolvedTag"
        val assetsReq = Request.Builder()
            .url(expandedUrl)
            .header("User-Agent", "SakeAura/${BuildConfig.VERSION_NAME}")
            .build()
        val html = client.newCall(assetsReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string()
        } ?: return null

        val regex = Regex("""href="(/[^"]+/releases/download/[^"]+\.apk)"""")
        val candidates = regex.findAll(html)
            .map { path -> path.groupValues[1].substringAfterLast('/') to "https://github.com${path.groupValues[1]}" }
            .toList()
        val (_, selectedUrl) = selectBestApkForDevice(candidates) ?: return null
        return ReleaseMetadata(
            tagName = resolvedTag,
            versionCode = parseVersionCode("", resolvedTag),
            versionName = resolvedTag.removePrefix("v"),
            apkDownloadUrl = selectedUrl,
            expectedApkSha256 = null,
            releaseNotes = "Release $resolvedTag"
        )
    }

    suspend fun downloadAndVerifyUpdate(context: Context, release: ReleaseMetadata) =
        withContext(Dispatchers.IO) {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeTag = release.tagName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val partFile = File(updatesDir, "sakeaura_update_$safeTag.part")
            val finalFile = File(updatesDir, "sakeaura_update_$safeTag.apk")

            if (finalFile.exists() && verifyApkIntegrity(context, finalFile, release.expectedApkSha256).isSuccess) {
                _state.value = UpdateState.ReadyToInstall(release, finalFile)
                return@withContext
            }

            _state.value = UpdateState.Downloading(release, 0)

            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            val reqBuilder = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "SakeAura/${BuildConfig.VERSION_NAME}")
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }

            val downloadResult = runCatching {
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                    if (contentType.contains("text/html")) {
                        error("Blocked captive-portal or HTML response instead of APK binary.")
                    }
                    if (!resp.isSuccessful && resp.code != 206) {
                        error("Download failed with HTTP ${resp.code}")
                    }
                    val append = resp.code == 206 && existingBytes > 0L
                    val body = resp.body ?: error("Empty download body")
                    val totalLength = (if (append) existingBytes else 0L) + body.contentLength().coerceAtLeast(0L)

                    FileOutputStream(partFile, append).use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(16 * 1024)
                            var written = if (append) existingBytes else 0L
                            var lastReportedPct = -1
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                written += read
                                if (totalLength > 0L) {
                                    val pct = ((written * 100) / totalLength).toInt().coerceIn(0, 100)
                                    if (pct != lastReportedPct) {
                                        lastReportedPct = pct
                                        _state.value = UpdateState.Downloading(release, pct)
                                    }
                                }
                            }
                            out.flush()
                        }
                    }
                }
                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
            }

            if (downloadResult.isFailure) {
                _state.value = UpdateState.Error(
                    downloadResult.exceptionOrNull()?.message ?: "Update download failed."
                )
                return@withContext
            }

            val integrity = verifyApkIntegrity(context, finalFile, release.expectedApkSha256)
            if (integrity.isFailure) {
                finalFile.delete()
                _state.value = UpdateState.Error(
                    integrity.exceptionOrNull()?.message ?: "APK integrity verification failed."
                )
                return@withContext
            }

            _state.value = UpdateState.ReadyToInstall(release, finalFile)
        }

    fun verifyApkIntegrity(
        context: Context,
        apkFile: File,
        expectedSha256: String?
    ): Result<Unit> = runCatching {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            error("Downloaded APK file is missing or empty.")
        }

        // 1. Verify file SHA-256 against release metadata when present
        if (!expectedSha256.isNullOrBlank()) {
            val actualHash = computeFileSha256(apkFile)
            if (!actualHash.equals(expectedSha256.trim(), ignoreCase = true)) {
                error("APK SHA-256 checksum mismatch.")
            }
        }

        // 2. Verify packageName and signing certificate parity against currently installed SakeAura
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        } ?: error("Downloaded file is not a valid Android APK archive.")

        if (archiveInfo.packageName != context.packageName) {
            error("Package ID mismatch (${archiveInfo.packageName} != ${context.packageName}).")
        }

        val installedCerts = getAppSigningCertDigests(pm, context.packageName)
        val archiveCerts = extractCertDigests(archiveInfo)
        if (installedCerts.isNotEmpty() && archiveCerts.isNotEmpty() &&
            installedCerts.intersect(archiveCerts).isEmpty()
        ) {
            error("Signing certificate mismatch! Refusing conflicting update to prevent INSTALL_FAILED_UPDATE_INCOMPATIBLE.")
        }
    }

    fun installVerifiedApk(context: Context, release: ReleaseMetadata, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            _state.value = UpdateState.Error("Enable 'Install unknown apps' for SakeAura, then tap Install.")
            return
        }

        _state.value = UpdateState.Installing(release)

        val sessionInstall = runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("sakeaura_update", 0, apkFile.length()).use { out ->
                    apkFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    session.fsync(out)
                }
                val callbackIntent = Intent(context, ApkInstallResultReceiver::class.java)
                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, pendingFlags)
                session.commit(statusIntent.intentSender)
            }
        }

        if (sessionInstall.isFailure) {
            // Fallback to ACTION_VIEW + FileProvider on OEMs with custom PackageInstaller quirks
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(viewIntent)
            }.onFailure { err ->
                _state.value = UpdateState.Error(err.message ?: "Unable to launch package installer.")
            }
        }
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun getAppSigningCertDigests(pm: PackageManager, pkgName: String): Set<String> {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkgName, flags)
            }
        }.getOrNull() ?: return emptySet()
        return extractCertDigests(info)
    }

    private fun extractCertDigests(info: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()

        return sigs.map { sig ->
            val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
            digest.joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    internal fun parseVersionCode(body: String, tag: String): Int {
        val bodyMatch = Regex("""APK_VERSION_CODE\s*=\s*(\d+)""").find(body)
        if (bodyMatch != null) return bodyMatch.groupValues[1].toIntOrNull() ?: 0
        val tagDigits = Regex("""(\d+)""").findAll(tag).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        return tagDigits.lastOrNull() ?: 0
    }

    internal fun parseVersionName(body: String, tag: String): String {
        val bodyMatch = Regex("""APK_VERSION_NAME\s*=\s*([^\s\r\n]+)""").find(body)
        return bodyMatch?.groupValues?.get(1) ?: tag.removePrefix("v")
    }

    internal fun selectBestApkForDevice(assets: List<Pair<String, String>>): Pair<String?, String>? {
        if (assets.isEmpty()) return null
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        for (abi in abis) {
            val match = assets.firstOrNull { (name, _) -> name.contains(abi, ignoreCase = true) }
            if (match != null) return abi to match.second
        }
        val universal = assets.firstOrNull { (name, _) -> name.contains("universal", ignoreCase = true) }
            ?: assets.first()
        return null to universal.second
    }

    internal fun parseSha256ForAbi(body: String, abi: String?): String? {
        if (abi.equals("arm64-v8a", ignoreCase = true)) {
            Regex("""APK_SHA256_ARM64\s*=\s*([a-fA-F0-9]{64})""").find(body)
                ?.groupValues?.get(1)?.let { return it }
        } else if (abi.equals("armeabi-v7a", ignoreCase = true)) {
            Regex("""APK_SHA256_ARMV7\s*=\s*([a-fA-F0-9]{64})""").find(body)
                ?.groupValues?.get(1)?.let { return it }
        }
        return parseSha256(body)
    }

    internal fun parseSha256(body: String): String? {
        val match = Regex("""APK_SHA256\s*=\s*([a-fA-F0-9]{64})""").find(body)
        return match?.groupValues?.get(1)
    }

    internal fun compareVersionNames(a: String, b: String): Int {
        val partsA = a.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val partsB = b.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val max = maxOf(partsA.size, partsB.size)
        for (i in 0 until max) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
