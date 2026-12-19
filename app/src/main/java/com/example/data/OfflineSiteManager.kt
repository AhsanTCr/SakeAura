package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import com.example.shield.ProxyAndSafetyDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class SyncSiteOutcome(
    val entity: OfflineSiteEntity,
    val contentChanged: Boolean,
    val localFileUri: String,
    val bundledAssetCount: Int = 0
)

class OfflineSiteManager(
    private val context: Context,
    private val repository: BrowserRepository
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val assetClient = client.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val offlineDir: File by lazy {
        File(context.filesDir, "offline_sites").apply { mkdirs() }
    }

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val withoutFragment = withScheme.substringBefore('#')
        val parsed = runCatching { Uri.parse(withoutFragment) }.getOrNull() ?: return withoutFragment
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return withoutFragment
        val host = parsed.host?.lowercase(Locale.US) ?: return withoutFragment
        val path = parsed.encodedPath.orEmpty().ifEmpty { "/" }
        val query = parsed.encodedQuery?.let { "?$it" }.orEmpty()
        return "$scheme://$host$path$query"
    }

    fun isSuitableForHtmlSnapshot(rawUrl: String): Boolean {
        val parsed = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = parsed.host.orEmpty().lowercase(Locale.US)
        val path = parsed.path.orEmpty().lowercase(Locale.US)
        if ((host.contains("google.") || host.contains("duckduckgo.") ||
                host.contains("bing.") || host == "search.brave.com") &&
            (path.startsWith("/search") || parsed.getQueryParameter("q") != null)
        ) {
            return false
        }
        return true
    }

    fun isOfflineBundleFileUri(uri: String): Boolean {
        if (!uri.startsWith("file:", ignoreCase = true)) return false
        val offlinePrefix = offlineDir.toURI().toString().lowercase(Locale.US)
        return uri.lowercase(Locale.US).startsWith(offlinePrefix)
    }

    fun resolveLocalFileUri(site: OfflineSiteEntity): String? {
        if (site.localHtmlPath.isBlank()) return null
        val file = File(site.localHtmlPath)
        return if (file.exists() && file.length() > 0L) file.toURI().toString() else null
    }

    suspend fun getCachedSite(rawUrl: String): OfflineSiteEntity? {
        val key = normalizeUrl(rawUrl)
        if (key.isBlank()) return null
        val entity = repository.getOfflineSite(key) ?: return null
        return if (resolveLocalFileUri(entity) != null) entity else null
    }

    suspend fun downloadAndCacheSite(
        rawUrl: String,
        titleHint: String?,
        desktopMode: Boolean,
        pinOffline: Boolean,
        extraBlockedDomains: Set<String>,
        includeFullAssets: Boolean = true,
        onProgress: ((stage: String, percent: Int) -> Unit)? = null
    ): Result<SyncSiteOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = normalizeUrl(rawUrl)
            if (normalized.isBlank()) error("Invalid site URL.")
            val initialCheck = ProxyAndSafetyDetector.evaluateUrl(normalized, extraBlockedDomains)
            if (initialCheck.isBlocked) {
                error("Blocked unsafe site.")
            }

            val ua = if (desktopMode) {
                "Mozilla/5.0 (X11; Linux x86_64; rv:143.0) Gecko/20100101 Firefox/143.0"
            } else {
                "Mozilla/5.0 (Android 14; Mobile; rv:143.0) Gecko/143.0 Firefox/143.0"
            }

            onProgress?.invoke("Fetching page HTML…", 12)
            val req = Request.Builder()
                .url(normalized)
                .header("User-Agent", ua)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val finalUrl = resp.request.url.toString()
                val redirectCheck = ProxyAndSafetyDetector.evaluateUrl(finalUrl, extraBlockedDomains)
                if (redirectCheck.isBlocked) {
                    error("Redirected to blocked destination.")
                }

                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                if (contentType.isNotBlank() &&
                    !contentType.contains("text/html") &&
                    !contentType.contains("application/xhtml") &&
                    !contentType.contains("text/plain")
                ) {
                    error("NON_HTML:$contentType")
                }

                val rawHtmlBytes = resp.body?.let { readLimitedBytes(it.byteStream(), MAX_HTML_BYTES) }
                    ?: error("Empty or oversized page body.")
                val rawHtml = String(rawHtmlBytes, StandardCharsets.UTF_8)

                val siteKey = sha256Hex(normalized.toByteArray(StandardCharsets.UTF_8)).take(32)
                val siteDir = File(offlineDir, siteKey)
                val assetsDir = File(siteDir, "assets")
                // Stage assets cleanly into a temp folder, then swap only on success
                val stagingDir = File(offlineDir, "${siteKey}_tmp")
                if (stagingDir.exists()) stagingDir.deleteRecursively()
                val stagingAssetsDir = File(stagingDir, "assets").apply { mkdirs() }

                var bundledCount = 0
                val totalBundleBytes = AtomicLong(rawHtmlBytes.size.toLong())
                val bundledHtml = if (includeFullAssets && !contentType.contains("text/plain")) {
                    val result = bundleHtmlAssetsToFiles(
                        rawHtml = rawHtml,
                        baseUrl = finalUrl,
                        userAgent = ua,
                        extraBlockedDomains = extraBlockedDomains,
                        assetsDir = stagingAssetsDir,
                        totalBundleBytes = totalBundleBytes,
                        onProgress = onProgress
                    )
                    bundledCount = result.second
                    result.first
                } else {
                    rawHtml
                }

                onProgress?.invoke("Finalizing offline app bundle…", 94)
                val preparedHtml = injectOfflineMetaAndBase(bundledHtml, finalUrl)
                val htmlBytes = preparedHtml.toByteArray(StandardCharsets.UTF_8)
                val newHash = sha256Hex(htmlBytes)

                val stagedIndex = File(stagingDir, "index.html")
                stagedIndex.writeBytes(htmlBytes)

                // Atomically swap staging directory into final bundle directory
                if (siteDir.exists()) siteDir.deleteRecursively()
                if (!stagingDir.renameTo(siteDir)) {
                    stagingDir.copyRecursively(siteDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }
                val finalIndex = File(siteDir, "index.html")
                // Remove old legacy single-file snapshot if present
                runCatching {
                    val legacyFile = File(offlineDir, "${sha256Hex(normalized.toByteArray(StandardCharsets.UTF_8))}.html")
                    if (legacyFile.exists()) legacyFile.delete()
                }

                val existing = repository.getOfflineSite(normalized)
                val extractedTitle = extractTitle(rawHtml)
                val resolvedTitle = extractedTitle
                    ?.takeIf { it.isNotBlank() }
                    ?: titleHint?.takeIf { it.isNotBlank() }
                    ?: (Uri.parse(normalized).host ?: normalized)

                val finalSizeBytes = directorySizeBytes(siteDir).coerceAtLeast(htmlBytes.size.toLong())
                val host = Uri.parse(normalized).host.orEmpty().removePrefix("www.")
                val updated = OfflineSiteEntity(
                    normalizedUrl = normalized,
                    host = host,
                    title = resolvedTitle.take(120),
                    localHtmlPath = finalIndex.absolutePath,
                    visitCount = existing?.visitCount ?: 1,
                    isPinnedOffline = (existing?.isPinnedOffline == true) || pinOffline,
                    lastSyncedAt = System.currentTimeMillis(),
                    sizeBytes = finalSizeBytes,
                    contentHash = newHash
                )
                repository.upsertOfflineSite(updated)

                onProgress?.invoke(
                    if (bundledCount > 0) "Saved ($bundledCount assets, ${finalSizeBytes / 1024} KB)"
                    else "Saved offline (${finalSizeBytes / 1024} KB)",
                    100
                )

                SyncSiteOutcome(
                    entity = updated,
                    contentChanged = existing != null && existing.contentHash.isNotBlank() && existing.contentHash != newHash,
                    localFileUri = finalIndex.toURI().toString(),
                    bundledAssetCount = bundledCount
                )
            }
        }
    }

    private suspend fun bundleHtmlAssetsToFiles(
        rawHtml: String,
        baseUrl: String,
        userAgent: String,
        extraBlockedDomains: Set<String>,
        assetsDir: File,
        totalBundleBytes: AtomicLong,
        onProgress: ((stage: String, percent: Int) -> Unit)?
    ): Pair<String, Int> = coroutineScope {
        val bundledCount = AtomicInteger(0)
        val assetCounter = AtomicInteger(0)
        val fileIndexCounter = AtomicInteger(0)
        val semaphore = Semaphore(MAX_CONCURRENT_ASSETS)
        val urlToRelPath = ConcurrentHashMap<String, String>()

        val stylesheetTags = STYLESHEET_LINK_REGEX.findAll(rawHtml).toList().take(MAX_STYLESHEETS)
        val iconTags = ICON_LINK_REGEX.findAll(rawHtml).toList().take(3)
        val imgTags = IMG_TAG_REGEX.findAll(rawHtml).toList().take(MAX_IMAGES)

        val totalWork = (stylesheetTags.size + iconTags.size + imgTags.size).coerceAtLeast(1)
        val completedWork = AtomicInteger(0)

        fun reportAssetProgress(label: String) {
            val done = completedWork.incrementAndGet()
            val pct = 18 + ((done * 72) / totalWork).coerceIn(0, 72)
            onProgress?.invoke(label, pct)
        }

        suspend fun saveAssetToDisk(
            url: String,
            referer: String,
            maxBytes: Int,
            fallbackExt: String
        ): String? {
            urlToRelPath[url]?.let { return it }
            if (ProxyAndSafetyDetector.evaluateUrl(url, extraBlockedDomains).isBlocked) return null
            if (assetCounter.get() >= MAX_TOTAL_ASSETS || totalBundleBytes.get() >= MAX_BUNDLE_BYTES) {
                return null
            }
            val result = semaphore.withPermit {
                runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", userAgent)
                        .header("Referer", referer)
                        .build()
                    assetClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        if (ProxyAndSafetyDetector.evaluateUrl(resp.request.url.toString(), extraBlockedDomains).isBlocked) {
                            return@use null
                        }
                        val body = resp.body ?: return@use null
                        if (body.contentLength() > maxBytes) return@use null
                        val bytes = readLimitedBytes(body.byteStream(), maxBytes) ?: return@use null
                        if (bytes.isEmpty()) return@use null
                        if (totalBundleBytes.get() + bytes.size > MAX_BUNDLE_BYTES) return@use null

                        val mime = resp.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
                        val ext = extensionForMimeOrUrl(mime, url, fallbackExt)
                        val name = "a_${fileIndexCounter.incrementAndGet()}.$ext"
                        val outFile = File(assetsDir, name)
                        outFile.writeBytes(bytes)
                        totalBundleBytes.addAndGet(bytes.size.toLong())
                        assetCounter.incrementAndGet()
                        bundledCount.incrementAndGet()
                        "assets/$name"
                    }
                }.getOrNull()
            }
            if (result != null) urlToRelPath[url] = result
            return result
        }

        // 1. Download stylesheets & rewrite CSS url(...) assets into sibling files
        val styleReplacements = stylesheetTags.mapNotNull { match ->
            val tag = match.value
            val href = extractAttr(tag, "href") ?: return@mapNotNull null
            val resolved = resolveUrl(baseUrl, href) ?: return@mapNotNull null
            async {
                if (assetCounter.get() >= MAX_TOTAL_ASSETS || totalBundleBytes.get() >= MAX_BUNDLE_BYTES) {
                    reportAssetProgress("Finalizing styles…")
                    return@async null
                }
                val cssText = semaphore.withPermit {
                    fetchTextAsset(resolved, userAgent, baseUrl, extraBlockedDomains, MAX_CSS_BYTES)
                }
                reportAssetProgress("Bundling styles (${completedWork.get()}/$totalWork)…")
                if (cssText == null) return@async null

                val rewrittenCss = rewriteCssUrlsToLocal(
                    css = cssText,
                    cssBaseUrl = resolved,
                    saveAsset = { assetUrl -> saveAssetToDisk(assetUrl, resolved, MAX_CSS_ASSET_BYTES, "bin") }
                )
                val cssName = "s_${fileIndexCounter.incrementAndGet()}.css"
                val cssFile = File(assetsDir, cssName)
                val cssBytes = rewrittenCss.toByteArray(StandardCharsets.UTF_8)
                if (totalBundleBytes.addAndGet(cssBytes.size.toLong()) > MAX_BUNDLE_BYTES) return@async null
                cssFile.writeBytes(cssBytes)
                assetCounter.incrementAndGet()
                bundledCount.incrementAndGet()
                tag to replaceAttr(tag, "href", "assets/$cssName")
            }
        }.awaitAll().filterNotNull()

        var html = rawHtml
        for ((orig, repl) in styleReplacements) {
            html = html.replaceFirst(orig, repl)
        }

        // 2. Download favicon(s)
        val iconReplacements = iconTags.mapNotNull { match ->
            val tag = match.value
            val href = extractAttr(tag, "href") ?: return@mapNotNull null
            val resolved = resolveUrl(baseUrl, href) ?: return@mapNotNull null
            async {
                val localPath = saveAssetToDisk(resolved, baseUrl, MAX_ICON_BYTES, "ico")
                reportAssetProgress("Bundling icon…")
                if (localPath == null) return@async null
                tag to replaceAttr(tag, "href", localPath)
            }
        }.awaitAll().filterNotNull()

        for ((orig, repl) in iconReplacements) {
            html = html.replaceFirst(orig, repl)
        }

        // 3. Download images into local assets/ files (zero Base64 bloat!)
        val imgReplacements = imgTags.mapNotNull { match ->
            val tag = match.value
            val rawSrc = extractAttr(tag, "src")?.takeIf { it.isNotBlank() && !it.startsWith("data:", true) }
                ?: extractAttr(tag, "data-src")?.takeIf { it.isNotBlank() && !it.startsWith("data:", true) }
                ?: return@mapNotNull null
            val resolved = resolveUrl(baseUrl, rawSrc) ?: return@mapNotNull null
            async {
                val localPath = saveAssetToDisk(resolved, baseUrl, MAX_ASSET_BYTES, "img")
                reportAssetProgress("Bundling images (${completedWork.get()}/$totalWork)…")
                if (localPath == null) return@async null
                var updatedTag = if (extractAttr(tag, "src") != null) {
                    replaceAttr(tag, "src", localPath)
                } else {
                    tag.replaceFirst("<img", "<img src=\"$localPath\"", ignoreCase = true)
                }
                updatedTag = SRCSET_ATTR_REGEX.replace(updatedTag, "")
                tag to updatedTag
            }
        }.awaitAll().filterNotNull()

        for ((orig, repl) in imgReplacements) {
            html = html.replaceFirst(orig, repl)
        }

        html to bundledCount.get()
    }

    private suspend fun rewriteCssUrlsToLocal(
        css: String,
        cssBaseUrl: String,
        saveAsset: suspend (String) -> String?
    ): String = coroutineScope {
        val matches = CSS_URL_REGEX.findAll(css).toList().take(MAX_CSS_SUB_ASSETS)
        if (matches.isEmpty()) return@coroutineScope css

        val replacements = matches.mapNotNull { m ->
            val rawUrl = m.groupValues[1].trim().trim('"', '\'')
            if (rawUrl.isBlank() || rawUrl.startsWith("data:", true) || rawUrl.startsWith("#")) {
                return@mapNotNull null
            }
            val resolved = resolveUrl(cssBaseUrl, rawUrl) ?: return@mapNotNull null
            async {
                val relPath = saveAsset(resolved) ?: return@async null
                // CSS file lives inside assets/, so strip "assets/" prefix for sibling paths
                val cssRelative = relPath.removePrefix("assets/")
                m.value to "url(\"$cssRelative\")"
            }
        }.awaitAll().filterNotNull()

        var out = css
        for ((orig, repl) in replacements) {
            out = out.replace(orig, repl)
        }
        out
    }

    private fun fetchTextAsset(
        url: String,
        userAgent: String,
        referer: String,
        extraBlockedDomains: Set<String>,
        maxBytes: Int
    ): String? {
        if (ProxyAndSafetyDetector.evaluateUrl(url, extraBlockedDomains).isBlocked) return null
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Referer", referer)
                .header("Accept", "text/css,*/*;q=0.1")
                .build()
            assetClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                if (ProxyAndSafetyDetector.evaluateUrl(resp.request.url.toString(), extraBlockedDomains).isBlocked) {
                    return@use null
                }
                val body = resp.body ?: return@use null
                val bytes = readLimitedBytes(body.byteStream(), maxBytes) ?: return@use null
                String(bytes, StandardCharsets.UTF_8)
            }
        }.getOrNull()
    }

    private fun readLimitedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    suspend fun recordVisitOnly(
        rawUrl: String,
        titleHint: String?
    ) = withContext(Dispatchers.IO) {
        if (!isSuitableForHtmlSnapshot(rawUrl)) return@withContext
        val normalized = normalizeUrl(rawUrl)
        if (normalized.isBlank()) return@withContext
        val existing = repository.getOfflineSite(normalized) ?: return@withContext
        repository.upsertOfflineSite(existing.copy(visitCount = existing.visitCount + 1))
    }

    suspend fun recordVisitAndAutoSync(
        rawUrl: String,
        titleHint: String?,
        desktopMode: Boolean,
        extraBlockedDomains: Set<String>,
        autoCacheEnabled: Boolean = false,
        includeFullAssets: Boolean = true
    ): SyncSiteOutcome? = withContext(Dispatchers.IO) {
        if (!isSuitableForHtmlSnapshot(rawUrl)) return@withContext null
        val normalized = normalizeUrl(rawUrl)
        if (normalized.isBlank()) return@withContext null

        val existing = repository.getOfflineSite(normalized)
        val nextVisits = (existing?.visitCount ?: 0) + 1
        val host = Uri.parse(normalized).host.orEmpty().removePrefix("www.")

        val placeholder = OfflineSiteEntity(
            normalizedUrl = normalized,
            host = host,
            title = titleHint?.takeIf { it.isNotBlank() } ?: existing?.title ?: host.ifBlank { normalized },
            localHtmlPath = existing?.localHtmlPath.orEmpty(),
            visitCount = nextVisits,
            isPinnedOffline = existing?.isPinnedOffline == true,
            lastSyncedAt = existing?.lastSyncedAt ?: 0L,
            sizeBytes = existing?.sizeBytes ?: 0L,
            contentHash = existing?.contentHash.orEmpty()
        )
        repository.upsertOfflineSite(placeholder)

        // Only auto-download in background when user explicitly turned on Auto-cache repeat visits
        if (autoCacheEnabled && (placeholder.isPinnedOffline || nextVisits >= 2) && isNetworkAvailable()) {
            return@withContext downloadAndCacheSite(
                rawUrl = normalized,
                titleHint = titleHint,
                desktopMode = desktopMode,
                pinOffline = placeholder.isPinnedOffline,
                extraBlockedDomains = extraBlockedDomains,
                includeFullAssets = includeFullAssets
            ).getOrNull()
        }
        null
    }

    suspend fun syncAllSavedSites(
        extraBlockedDomains: Set<String>,
        includeFullAssets: Boolean = true
    ): Int = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext 0
        val sites = repository.getSyncableSites()
        var syncedCount = 0
        for (site in sites) {
            val res = downloadAndCacheSite(
                rawUrl = site.normalizedUrl,
                titleHint = site.title,
                desktopMode = false,
                pinOffline = site.isPinnedOffline,
                extraBlockedDomains = extraBlockedDomains,
                includeFullAssets = includeFullAssets
            )
            if (res.isSuccess) syncedCount++
        }
        syncedCount
    }

    suspend fun deleteOfflineSite(site: OfflineSiteEntity) = withContext(Dispatchers.IO) {
        if (site.localHtmlPath.isNotBlank()) {
            runCatching {
                val f = File(site.localHtmlPath)
                if (f.name == "index.html" && f.parentFile?.parentFile == offlineDir) {
                    f.parentFile?.deleteRecursively()
                } else {
                    f.delete()
                }
            }
        }
        repository.deleteOfflineSite(site.normalizedUrl)
    }

    suspend fun clearAllOfflineSites(): Long = withContext(Dispatchers.IO) {
        val freedBytes = directorySizeBytes(offlineDir)
        offlineDir.listFiles()?.forEach { f ->
            runCatching { f.deleteRecursively() }
        }
        repository.clearAllOfflineSites()
        freedBytes
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnected == true
        }
    }

    internal fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String? {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.isBlank() ||
            trimmed.startsWith("data:", true) ||
            trimmed.startsWith("javascript:", true) ||
            trimmed.startsWith("about:", true) ||
            trimmed.startsWith("mailto:", true) ||
            trimmed.startsWith("tel:", true)
        ) {
            return null
        }
        return runCatching {
            val resolved = URI(baseUrl).resolve(trimmed).toString()
            if (resolved.startsWith("http://", true) || resolved.startsWith("https://", true)) resolved else null
        }.getOrNull()
    }

    internal fun extensionForMimeOrUrl(mime: String, url: String, fallback: String): String {
        val m = mime.lowercase(Locale.US)
        when {
            m.contains("png") -> return "png"
            m.contains("jpeg") || m.contains("jpg") -> return "jpg"
            m.contains("webp") -> return "webp"
            m.contains("gif") -> return "gif"
            m.contains("svg") -> return "svg"
            m.contains("icon") -> return "ico"
            m.contains("woff2") -> return "woff2"
            m.contains("woff") -> return "woff"
            m.contains("ttf") -> return "ttf"
            m.contains("css") -> return "css"
        }
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        val ext = clean.substringAfterLast('.', "")
        return if (ext.length in 2..5 && ext.all { it.isLetterOrDigit() }) ext else fallback
    }

    private fun extractAttr(tag: String, attrName: String): String? {
        val regex = Regex(
            """\b${Regex.escape(attrName)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
            RegexOption.IGNORE_CASE
        )
        val match = regex.find(tag) ?: return null
        return match.groupValues[1].ifEmpty {
            match.groupValues[2].ifEmpty { match.groupValues[3] }
        }.trim().takeIf { it.isNotEmpty() }
    }

    private fun replaceAttr(tag: String, attrName: String, newValue: String): String {
        val regex = Regex(
            """\b(${Regex.escape(attrName)})\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""",
            RegexOption.IGNORE_CASE
        )
        val match = regex.find(tag) ?: return tag
        val replacement = "${match.groupValues[1]}=\"$newValue\""
        return tag.substring(0, match.range.first) + replacement + tag.substring(match.range.last + 1)
    }

    private fun injectOfflineMetaAndBase(html: String, baseUrl: String): String {
        // Keep relative ./assets/ paths resolving locally (do NOT inject remote <base href> which would break local assets!)
        val metaMarker = "<!-- sakeaura-origin: ${baseUrl.replace("-->", "")} -->"
        return if (html.contains("<head", ignoreCase = true)) {
            val headRegex = Regex("<head(\\s[^>]*)?>", RegexOption.IGNORE_CASE)
            val match = headRegex.find(html)
            if (match != null) {
                html.substring(0, match.range.last + 1) + "\n$metaMarker\n" + html.substring(match.range.last + 1)
            } else {
                "$metaMarker\n$html"
            }
        } else {
            "<head><meta charset=\"utf-8\">$metaMarker</head>$html"
        }
    }

    private fun extractTitle(html: String): String? {
        val match = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html) ?: return null
        return match.groupValues[1]
            .replace(Regex("\\s+"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .trim()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MAX_CONCURRENT_ASSETS = 5
        private const val MAX_HTML_BYTES = 4 * 1024 * 1024
        private const val MAX_STYLESHEETS = 10
        private const val MAX_IMAGES = 32
        private const val MAX_CSS_SUB_ASSETS = 12
        private const val MAX_TOTAL_ASSETS = 55
        private const val MAX_CSS_BYTES = 400 * 1024
        private const val MAX_ASSET_BYTES = 750 * 1024
        private const val MAX_CSS_ASSET_BYTES = 250 * 1024
        private const val MAX_ICON_BYTES = 96 * 1024
        private const val MAX_BUNDLE_BYTES = 14L * 1024L * 1024L

        private val STYLESHEET_LINK_REGEX = Regex(
            """<link\b[^>]*rel\s*=\s*["']?stylesheet["']?[^>]*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val ICON_LINK_REGEX = Regex(
            """<link\b[^>]*rel\s*=\s*["']?(?:shortcut\s+icon|icon|apple-touch-icon)["']?[^>]*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val IMG_TAG_REGEX = Regex(
            """<img\b[^>]*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val SRCSET_ATTR_REGEX = Regex(
            """\s+srcset\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""",
            RegexOption.IGNORE_CASE
        )
        private val CSS_URL_REGEX = Regex(
            """url\(\s*([^)]+?)\s*\)""",
            RegexOption.IGNORE_CASE
        )
    }
}
