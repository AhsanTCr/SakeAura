package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class BrowserDownloader(
    private val context: Context,
    private val repository: BrowserRepository,
    private val scope: CoroutineScope
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun enqueueExternalResponse(response: WebResponse, onStarted: (String) -> Unit) {
        val url = response.uri
        val contentType = response.headers["content-type"]
            ?: response.headers["Content-Type"]
            ?: "application/octet-stream"
        val disposition = response.headers["content-disposition"]
            ?: response.headers["Content-Disposition"]
            ?: ""
        val fileName = deriveFileName(url, disposition, contentType)
        val contentLength = (response.headers["content-length"] ?: response.headers["Content-Length"])
            ?.toLongOrNull() ?: -1L

        onStarted(fileName)

        scope.launch(Dispatchers.IO) {
            val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
            val destFile = uniqueFile(downloadsDir, fileName)
            val recordId = repository.createDownloadRecord(
                fileName = destFile.name,
                sourceUrl = url,
                localPath = destFile.absolutePath,
                mimeType = contentType,
                totalBytes = contentLength
            )

            val streamResult = runCatching {
                val bodyStream = response.body
                if (bodyStream != null) {
                    FileOutputStream(destFile).use { out ->
                        bodyStream.use { input ->
                            val buf = ByteArray(16 * 1024)
                            var written = 0L
                            var lastUpdate = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                out.write(buf, 0, read)
                                written += read
                                if (written - lastUpdate >= 64 * 1024) {
                                    lastUpdate = written
                                    repository.updateDownload(recordId, written, contentLength, "DOWNLOADING", destFile.absolutePath)
                                }
                            }
                            out.flush()
                            repository.updateDownload(recordId, written, if (contentLength > 0) contentLength else written, "COMPLETED", destFile.absolutePath)
                        }
                    }
                } else {
                    downloadViaOkHttp(url, destFile, recordId)
                }
            }

            if (streamResult.isFailure) {
                runCatching { downloadViaOkHttp(url, destFile, recordId) }.onFailure {
                    repository.updateDownload(recordId, destFile.length(), contentLength, "FAILED", destFile.absolutePath)
                }
            }
        }
    }

    private fun downloadViaOkHttp(url: String, destFile: File, recordId: Long) {
        val req = Request.Builder().url(url).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body ?: error("Empty body")
            val total = body.contentLength()
            FileOutputStream(destFile).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    var written = 0L
                    var lastUpdate = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                        written += read
                        if (written - lastUpdate >= 64 * 1024) {
                            lastUpdate = written
                            kotlinx.coroutines.runBlocking {
                                repository.updateDownload(recordId, written, total, "DOWNLOADING", destFile.absolutePath)
                            }
                        }
                    }
                    out.flush()
                    kotlinx.coroutines.runBlocking {
                        repository.updateDownload(recordId, written, if (total > 0) total else written, "COMPLETED", destFile.absolutePath)
                    }
                }
            }
        }
    }

    fun openDownloadedFile(download: DownloadEntity): Result<Unit> = runCatching {
        val file = File(download.localPath)
        if (!file.exists()) error("File no longer exists on disk.")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = download.mimeType.substringBefore(';').ifBlank { "*/*" }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun deriveFileName(url: String, disposition: String, mimeType: String): String {
        val dispMatch = Regex("""filename\*?=(?:UTF-8''|")?([^";\r\n]+)""", RegexOption.IGNORE_CASE)
            .find(disposition)
        val fromDisposition = dispMatch?.groupValues?.get(1)?.trim()?.trim('"')
        if (!fromDisposition.isNullOrBlank()) return sanitizeFileName(fromDisposition)

        val lastSegment = runCatching { Uri.parse(url).lastPathSegment }.getOrNull()
        if (!lastSegment.isNullOrBlank() && lastSegment.contains('.')) {
            return sanitizeFileName(lastSegment)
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
}
