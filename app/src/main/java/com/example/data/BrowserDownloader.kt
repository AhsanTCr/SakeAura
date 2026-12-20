package com.example.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.engine.AuthedBytesFetchResult
import com.example.shield.ProxyAndSafetyDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.mozilla.geckoview.WebResponse
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class BrowserDownloader(
    private val context: Context,
    private val repository: BrowserRepository,
    private val scope: CoroutineScope,
    private val authedFetcher: (suspend (String) -> AuthedBytesFetchResult?)? = null
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val activeCalls = ConcurrentHashMap<Long, Call>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<Long>()

    fun cancelDownload(id: Long) {
        cancelledIds.add(id)
        activeCalls.remove(id)?.cancel()
        activeJobs.remove(id)?.cancel()
        scope.launch(Dispatchers.IO) {
            repository.updateDownload(id, 0L, -1L, "CANCELLED", "")
        }
    }

    fun retryDownload(
        download: DownloadEntity,
        extraBlockedDomains: Set<String> = emptySet(),
        onBlocked: () -> Unit = {},
        onStarted: (String) -> Unit,
        onCompleted: (fileName: String, success: Boolean, errorMsg: String?) -> Unit = { _, _, _ -> }
    ) {
        val url = download.sourceUrl.trim()
        if (url.isBlank()) {
            onCompleted(download.fileName, false, "Source URL unavailable.")
            return
        }
        val mime = download.mimeType.ifBlank { inferMimeFromUrl(url) }
        val fileName = download.fileName.ifBlank { deriveFileName(url, "", mime) }
        if (ProxyAndSafetyDetector.isBlockedInstallerDownload(url, fileName, mime)) {
            onBlocked()
            onCompleted("Blocked", false, BLOCKED_INSTALLER_MESSAGE)
            return
        }
        if (!url.startsWith("data:", ignoreCase = true) &&
            ProxyAndSafetyDetector.evaluateUrl(url, extraBlockedDomains).isBlocked
        ) {
            onBlocked()
            onCompleted("Blocked", false, "Unsafe download blocked by SakeAura shield.")
            return
        }

        onStarted(fileName)

        scope.launch(Dispatchers.IO) {
            repository.deleteDownload(download.id)
            executeDownload(
                url = url,
                fileName = fileName,
                contentType = mime,
                contentLength = -1L,
                pageReferer = null,
                initialStream = null,
                onBlocked = onBlocked,
                onCompleted = onCompleted
            )
        }
    }

    fun enqueueExternalResponse(
        response: WebResponse,
        pageReferer: String? = null,
        extraBlockedDomains: Set<String> = emptySet(),
        onBlocked: () -> Unit = {},
        onStarted: (String) -> Unit,
        onCompleted: (fileName: String, success: Boolean, errorMsg: String?) -> Unit = { _, _, _ -> }
    ) {
        val url = response.uri
        val contentType = response.headers["content-type"]
            ?: response.headers["Content-Type"]
            ?: inferMimeFromUrl(url)
        val disposition = response.headers["content-disposition"]
            ?: response.headers["Content-Disposition"]
            ?: ""
        val fileName = deriveFileName(url, disposition, contentType)

        if (ProxyAndSafetyDetector.isBlockedInstallerDownload(url, fileName, contentType)) {
            onBlocked()
            onCompleted("Blocked", false, BLOCKED_INSTALLER_MESSAGE)
            return
        }
        if (!url.startsWith("data:", ignoreCase = true) &&
            ProxyAndSafetyDetector.evaluateUrl(url, extraBlockedDomains).isBlocked
        ) {
            onBlocked()
            onCompleted("Blocked", false, "Unsafe download blocked by SakeAura shield.")
            return
        }

        val contentLength = (response.headers["content-length"] ?: response.headers["Content-Length"])
            ?.toLongOrNull() ?: -1L

        onStarted(fileName)

        scope.launch(Dispatchers.IO) {
            executeDownload(
                url = url,
                fileName = fileName,
                contentType = contentType,
                contentLength = contentLength,
                pageReferer = pageReferer,
                initialStream = response.body,
                onBlocked = onBlocked,
                onCompleted = onCompleted
            )
        }
    }

    fun downloadUrl(
        url: String,
        mimeTypeHint: String? = null,
        pageReferer: String? = null,
        extraBlockedDomains: Set<String> = emptySet(),
        onBlocked: () -> Unit = {},
        onStarted: (String) -> Unit,
        onCompleted: (fileName: String, success: Boolean, errorMsg: String?) -> Unit = { _, _, _ -> }
    ) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        val mimeType = mimeTypeHint?.takeIf { it.isNotBlank() } ?: inferMimeFromUrl(trimmed)
        val fileName = deriveFileName(trimmed, "", mimeType)

        if (ProxyAndSafetyDetector.isBlockedInstallerDownload(trimmed, fileName, mimeType)) {
            onBlocked()
            onCompleted("Blocked", false, BLOCKED_INSTALLER_MESSAGE)
            return
        }
        if (!trimmed.startsWith("data:", ignoreCase = true) &&
            ProxyAndSafetyDetector.evaluateUrl(trimmed, extraBlockedDomains).isBlocked
        ) {
            onBlocked()
            onCompleted("Blocked", false, "Unsafe download blocked by SakeAura shield.")
            return
        }

        onStarted(fileName)

        scope.launch(Dispatchers.IO) {
            executeDownload(
                url = trimmed,
                fileName = fileName,
                contentType = mimeType,
                contentLength = -1L,
                pageReferer = pageReferer,
                initialStream = null,
                onBlocked = onBlocked,
                onCompleted = onCompleted
            )
        }
    }

    fun saveGeneratedPdfStream(
        titleHint: String,
        sourceUrl: String,
        pdfStream: InputStream,
        onStarted: (String) -> Unit,
        onCompleted: (fileName: String, success: Boolean, errorMsg: String?) -> Unit = { _, _, _ -> }
    ) {
        val baseTitle = sanitizeFileName(
            titleHint.trim().ifBlank {
                runCatching { Uri.parse(sourceUrl).host }.getOrNull().orEmpty().ifBlank { "SakeAura_Page" }
            }
        ).removeSuffix(".pdf")
        val fileName = "${baseTitle.take(64)}_${System.currentTimeMillis() % 100000}.pdf"
        onStarted(fileName)

        scope.launch(Dispatchers.IO) {
            executeDownload(
                url = sourceUrl.ifBlank { "about:blank" },
                fileName = fileName,
                contentType = "application/pdf",
                contentLength = -1L,
                pageReferer = null,
                initialStream = pdfStream,
                onCompleted = onCompleted
            )
        }
    }

    private suspend fun executeDownload(
        url: String,
        fileName: String,
        contentType: String,
        contentLength: Long,
        pageReferer: String?,
        initialStream: InputStream?,
        onBlocked: () -> Unit = {},
        onCompleted: (String, Boolean, String?) -> Unit
    ) {
        val target = createDownloadTarget(fileName, contentType)
        val recordId = repository.createDownloadRecord(
            fileName = target.displayName,
            sourceUrl = url.take(512),
            localPath = target.recordPath,
            mimeType = contentType,
            totalBytes = contentLength
        )
        coroutineContext[Job]?.let { job -> activeJobs[recordId] = job }

        var succeeded = false
        var cancelled = false
        var errorMsg: String? = null

        try {
            if (url.startsWith("data:", ignoreCase = true)) {
                val dataResult = runCatching {
                    val bytes = decodeDataUri(url) ?: error("Invalid data URI")
                    copyStreamToTarget(
                        input = ByteArrayInputStream(bytes),
                        target = target,
                        recordId = recordId,
                        totalBytes = bytes.size.toLong(),
                        mimeType = contentType
                    )
                }
                if (dataResult.exceptionOrNull() is CancellationException) throw dataResult.exceptionOrNull()!!
                succeeded = dataResult.isSuccess
                errorMsg = dataResult.exceptionOrNull()?.message
            } else {
                if (initialStream != null) {
                    val streamResult = runCatching {
                        val written = copyStreamToTarget(
                            input = initialStream,
                            target = target,
                            recordId = recordId,
                            totalBytes = contentLength,
                            mimeType = contentType
                        )
                        if (written <= 0L) error("Empty response stream")
                    }
                    if (streamResult.exceptionOrNull() is CancellationException) throw streamResult.exceptionOrNull()!!
                    succeeded = streamResult.isSuccess
                    errorMsg = streamResult.exceptionOrNull()?.message
                }

                if (!succeeded && !cancelledIds.contains(recordId) &&
                    (url.startsWith("http://", true) ||
                        url.startsWith("https://", true) ||
                        url.startsWith("blob:http", true))
                ) {
                    var blockedByAuth = false
                    val fetcher = authedFetcher
                    if (fetcher != null) {
                        val authed = runCatching { fetcher.invoke(url) }.getOrNull()
                        if (authed != null) {
                            if (authed.ok && authed.bytes.isNotEmpty()) {
                                val resolvedMime = authed.contentType
                                    .substringBefore(';')
                                    .trim()
                                    .ifBlank { contentType }
                                if (ProxyAndSafetyDetector.isBlockedInstallerDownload(url, fileName, resolvedMime)) {
                                    onBlocked()
                                    errorMsg = BLOCKED_INSTALLER_MESSAGE
                                    blockedByAuth = true
                                } else {
                                    val authedResult = runCatching {
                                        copyStreamToTarget(
                                            input = ByteArrayInputStream(authed.bytes),
                                            target = target,
                                            recordId = recordId,
                                            totalBytes = authed.bytes.size.toLong(),
                                            mimeType = resolvedMime
                                        )
                                    }
                                    if (authedResult.exceptionOrNull() is CancellationException) {
                                        throw authedResult.exceptionOrNull()!!
                                    }
                                    succeeded = authedResult.isSuccess
                                    if (!succeeded) {
                                        errorMsg = authedResult.exceptionOrNull()?.message ?: errorMsg
                                    }
                                }
                            } else if (authed.status == 401 || authed.status == 403) {
                                blockedByAuth = true
                                errorMsg = "HTTP ${authed.status} (sign-in required)"
                            }
                        }
                    }

                    if (!succeeded && !blockedByAuth && !cancelledIds.contains(recordId) &&
                        (url.startsWith("http://", true) || url.startsWith("https://", true))
                    ) {
                        val httpResult = runCatching {
                            downloadViaOkHttp(
                                url = url,
                                target = target,
                                recordId = recordId,
                                pageReferer = pageReferer,
                                fallbackMimeType = contentType,
                                onBlocked = onBlocked
                            )
                        }
                        if (httpResult.exceptionOrNull() is CancellationException) throw httpResult.exceptionOrNull()!!
                        succeeded = httpResult.isSuccess
                        if (!succeeded) {
                            errorMsg = httpResult.exceptionOrNull()?.message ?: errorMsg
                        }
                    }
                }
            }
        } catch (_: CancellationException) {
            cancelled = true
        } finally {
            activeJobs.remove(recordId)
            activeCalls.remove(recordId)
        }

        if (cancelled || cancelledIds.remove(recordId)) {
            cleanupFailedTarget(target)
            repository.updateDownload(recordId, 0L, contentLength, "CANCELLED", "")
            onCompleted(target.displayName, false, "Cancelled: ${target.displayName}")
        } else if (!succeeded) {
            cleanupFailedTarget(target)
            repository.updateDownload(recordId, 0L, contentLength, "FAILED", "")
            onCompleted(target.displayName, false, errorMsg ?: "Download failed.")
        } else {
            onCompleted(target.displayName, true, null)
        }
    }

    private suspend fun downloadViaOkHttp(
        url: String,
        target: DownloadTarget,
        recordId: Long,
        pageReferer: String?,
        fallbackMimeType: String,
        onBlocked: () -> Unit = {}
    ) {
        val reqBuilder = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Android 14; Mobile; rv:143.0) Gecko/143.0 Firefox/143.0"
            )
            .header("Accept", "*/*")
        if (!pageReferer.isNullOrBlank() && pageReferer.startsWith("http", ignoreCase = true)) {
            reqBuilder.header("Referer", pageReferer)
        }

        val call = client.newCall(reqBuilder.build())
        activeCalls[recordId] = call
        call.execute().use { resp ->
            if (cancelledIds.contains(recordId)) throw CancellationException("Download cancelled")
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val finalUrl = resp.request.url.toString()
            val body = resp.body ?: error("Empty download body")
            val total = body.contentLength()
            val resolvedMime = resp.header("Content-Type")
                ?.substringBefore(';')
                ?.takeIf { it.isNotBlank() }
                ?: fallbackMimeType
            val resolvedDisposition = resp.header("Content-Disposition").orEmpty()
            val resolvedFileName = deriveFileName(finalUrl, resolvedDisposition, resolvedMime)

            if (ProxyAndSafetyDetector.isBlockedInstallerDownload(finalUrl, resolvedFileName, resolvedMime)) {
                onBlocked()
                error(BLOCKED_INSTALLER_MESSAGE)
            }

            copyStreamToTarget(
                input = body.byteStream(),
                target = target,
                recordId = recordId,
                totalBytes = total,
                mimeType = resolvedMime
            )
        }
    }

    private suspend fun copyStreamToTarget(
        input: InputStream,
        target: DownloadTarget,
        recordId: Long,
        totalBytes: Long,
        mimeType: String
    ): Long {
        var written = 0L
        target.openOutputStream().use { out ->
            input.use { stream ->
                val buf = ByteArray(16 * 1024)
                var lastUpdateBytes = 0L
                var lastUpdateMs = System.currentTimeMillis()
                while (true) {
                    if (!coroutineContext.isActive || cancelledIds.contains(recordId)) {
                        throw CancellationException("Download cancelled")
                    }
                    val read = stream.read(buf)
                    if (read == -1) break
                    out.write(buf, 0, read)
                    written += read
                    val now = System.currentTimeMillis()
                    if (written - lastUpdateBytes >= 64 * 1024 || now - lastUpdateMs >= 250L) {
                        lastUpdateBytes = written
                        lastUpdateMs = now
                        repository.updateDownload(
                            id = recordId,
                            downloadedBytes = written,
                            totalBytes = totalBytes,
                            status = "DOWNLOADING",
                            localPath = target.recordPath
                        )
                    }
                }
                out.flush()
            }
        }
        finalizeDownloadTarget(target, mimeType)
        repository.updateDownload(
            id = recordId,
            downloadedBytes = written,
            totalBytes = if (totalBytes > 0) totalBytes else written,
            status = "COMPLETED",
            localPath = target.recordPath
        )
        return written
    }

    private fun createDownloadTarget(fileName: String, mimeType: String): DownloadTarget {
        val cleanMime = mimeType.substringBefore(';').ifBlank { "application/octet-stream" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, cleanMime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SakeAura")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = runCatching {
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }.getOrNull()
            if (uri != null) {
                return DownloadTarget(
                    displayName = fileName,
                    recordPath = uri.toString(),
                    mediaStoreUri = uri,
                    file = null
                )
            }
        }

        val hasLegacyWrite = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

        val dir = if (hasLegacyWrite) {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "SakeAura"
            )
            if (publicDir.exists() || publicDir.mkdirs()) {
                publicDir
            } else {
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads").apply { mkdirs() }
            }
        } else {
            (context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads")).apply { mkdirs() }
        }

        val destFile = uniqueFile(dir, fileName)
        return DownloadTarget(
            displayName = destFile.name,
            recordPath = destFile.absolutePath,
            mediaStoreUri = null,
            file = destFile
        )
    }

    private fun finalizeDownloadTarget(target: DownloadTarget, mimeType: String) {
        if (target.mediaStoreUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val update = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            runCatching {
                context.contentResolver.update(target.mediaStoreUri, update, null, null)
            }
        } else if (target.file != null) {
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(target.file.absolutePath),
                    arrayOf(mimeType),
                    null
                )
            }
        }
    }

    private fun cleanupFailedTarget(target: DownloadTarget) {
        if (target.mediaStoreUri != null) {
            runCatching { context.contentResolver.delete(target.mediaStoreUri, null, null) }
        }
        target.file?.let { f -> runCatching { if (f.exists()) f.delete() } }
    }

    fun openDownloadedFile(download: DownloadEntity): Result<Unit> = runCatching {
        val mime = download.mimeType.substringBefore(';').ifBlank { "*/*" }
        if (ProxyAndSafetyDetector.isBlockedInstallerDownload(download.sourceUrl, download.fileName, mime)) {
            error(BLOCKED_INSTALLER_MESSAGE)
        }
        val uri: Uri = if (download.localPath.startsWith("content://")) {
            Uri.parse(download.localPath)
        } else {
            val file = File(download.localPath)
            if (!file.exists()) error("File no longer exists on disk.")
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val resolved = intent.resolveActivity(context.packageManager)
        if (resolved != null) {
            context.startActivity(intent)
        } else {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(fallback, "Open ${download.fileName}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    private fun decodeDataUri(dataUri: String): ByteArray? {
        val commaIndex = dataUri.indexOf(',')
        if (commaIndex == -1) return null
        val header = dataUri.substring(5, commaIndex)
        val dataPart = dataUri.substring(commaIndex + 1)
        return if (header.contains(";base64", ignoreCase = true)) {
            runCatching { Base64.decode(dataPart, Base64.DEFAULT) }.getOrNull()
        } else {
            Uri.decode(dataPart).toByteArray(Charsets.UTF_8)
        }
    }

    private fun inferMimeFromUrl(url: String): String {
        if (url.startsWith("data:", ignoreCase = true)) {
            return url.substringAfter("data:").substringBefore(';').substringBefore(',')
                .ifBlank { "application/octet-stream" }
        }
        val ext = MimeTypeMap.getFileExtensionFromUrl(url)
            ?.lowercase(Locale.US)
            .orEmpty()
        return if (ext.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        } else {
            "application/octet-stream"
        }
    }

    private fun deriveFileName(url: String, disposition: String, mimeType: String): String {
        val dispMatch = Regex("""filename\*?=(?:UTF-8''|")?([^";\r\n]+)""", RegexOption.IGNORE_CASE)
            .find(disposition)
        val fromDisposition = dispMatch?.groupValues?.get(1)?.trim()?.trim('"')
        if (!fromDisposition.isNullOrBlank()) return sanitizeFileName(Uri.decode(fromDisposition))

        if (!url.startsWith("data:", ignoreCase = true)) {
            val lastSegment = runCatching { Uri.parse(url).lastPathSegment }.getOrNull()
            if (!lastSegment.isNullOrBlank() && lastSegment.contains('.')) {
                return sanitizeFileName(lastSegment)
            }
        }

        val ext = MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(mimeType.substringBefore(';'))
            ?: "bin"
        return "sakeaura_${System.currentTimeMillis()}.$ext"
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80).ifBlank { "download.bin" }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "${base}_$idx.$ext" else "${base}_$idx"
            candidate = File(dir, nextName)
            idx++
        }
        return candidate
    }

    private inner class DownloadTarget(
        val displayName: String,
        val recordPath: String,
        val mediaStoreUri: Uri?,
        val file: File?
    ) {
        fun openOutputStream(): OutputStream {
            return if (mediaStoreUri != null) {
                context.contentResolver.openOutputStream(mediaStoreUri)
                    ?: error("Unable to open Downloads destination.")
            } else {
                FileOutputStream(requireNotNull(file))
            }
        }
    }

    companion object {
        const val BLOCKED_INSTALLER_MESSAGE =
            "Blocked: installing apps or other browsers is disabled in SakeAura."
    }
}
