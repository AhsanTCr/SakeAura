package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.content.ContentValues
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.shield.ApkInspectionResult
import com.example.shield.ApkSafetyInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

object SafeApkQuarantineManager {

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun downloadAndInspectApk(
        context: Context,
        url: String,
        displayName: String,
        initialStream: InputStream? = null,
        pageReferer: String? = null
    ): ApkInspectionResult = withContext(Dispatchers.IO) {
        val safeName = displayName
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "${it.removeSuffix(".bin")}.apk" }
            .take(80)
        val quarantineDir = ApkSafetyInspector.getQuarantineDir(context)
        val tempFile = File(quarantineDir, "inspect_${System.currentTimeMillis()}_$safeName")

        val downloadResult = runCatching {
            if (initialStream != null) {
                FileOutputStream(tempFile).use { out ->
                    initialStream.use { input ->
                        input.copyTo(out)
                    }
                }
            } else {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile; rv:143.0) Gecko/143.0 Firefox/143.0")
                    .header("Accept", "*/*")
                if (!pageReferer.isNullOrBlank() && pageReferer.startsWith("http", ignoreCase = true)) {
                    reqBuilder.header("Referer", pageReferer)
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val body = resp.body ?: error("Empty response body")
                    FileOutputStream(tempFile).use { out ->
                        body.byteStream().use { input ->
                            input.copyTo(out)
                        }
                    }
                }
            }
        }

        if (downloadResult.isFailure) {
            ApkSafetyInspector.safeDelete(tempFile)
            return@withContext ApkInspectionResult.Rejected(
                fileName = safeName,
                sourceUrl = url,
                reason = downloadResult.exceptionOrNull()?.message ?: "Failed to download APK for inspection."
            )
        }

        ApkSafetyInspector.inspectApkFile(
            context = context,
            apkFile = tempFile,
            displayName = safeName,
            sourceUrl = url
        )
    }

    suspend fun releaseVerifiedApkToDownloadsAndPrompt(
        context: Context,
        safeApk: ApkInspectionResult.Safe
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(safeApk.filePath)
            if (!source.exists()) error("Quarantined APK no longer exists.")

            val savedLocation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeApk.fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SakeAura")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(source).use { it.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                    uri
                } else null
            } else null

            val installUri: Uri = savedLocation ?: FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                source
            )

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(installUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (installIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(installIntent)
            }
            if (savedLocation != null) {
                ApkSafetyInspector.safeDelete(source)
            }
            safeApk.fileName
        }
    }
}
