package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.util.Base64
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
import java.io.File
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class SyncSiteOutcome(
    val entity: OfflineSiteEntity,
    val contentChanged: Boolean,
    val htmlBytes: ByteArray,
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
        val withoutFragment = trimmed.substringBefore('#')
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

    suspend fun getCachedSite(rawUrl: String): OfflineSiteEntity? {
        val key = normalizeUrl(rawUrl)
        if (key.isBlank()) return null
        val entity = repository.getOfflineSite(key) ?: return null
        val file = File(entity.localHtmlPath)
        return if (file.exists() && file.length() > 0L) entity else null
    }

    fun readCachedHtmlBytes(site: OfflineSiteEntity): ByteArray? {
        val file = File(site.localHtmlPath)
        if (!file.exists() || file.length() == 0L) return null
        return runCatching { file.readBytes() }.getOrNull()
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

                val rawHtml = resp.body?.string() ?: error("Empty page body.")
                var bundledCount = 0
                val bundledHtml = if (includeFullAssets && !contentType.contains("text/plain")) {
                    val result = bundleHtmlAssets(
                        rawHtml = rawHtml,
                        baseUrl = finalUrl,
                        userAgent = ua,
                        extraBlockedDomains = extraBlockedDomains,
                        onProgress = onProgress
                    )
                    bundledCount = result.second
                    result.first
                } else {
                    rawHtml
                }

                onProgress?.invoke("Saving instant offline bundle…", 94)
                val preparedHtml = injectBaseHref(bundledHtml, finalUrl)
                val htmlBytes = preparedHtml.toByteArray(StandardCharsets.UTF_8)
                val newHash = sha256Hex(htmlBytes)

                val existing = repository.getOfflineSite(normalized)
                val file = File(offlineDir, "${sha256Hex(normalized.toByteArray(StandardCharsets.UTF_8))}.html")
                file.writeBytes(htmlBytes)

                val extractedTitle = extractTitle(rawHtml)
                val resolvedTitle = extractedTitle
                    ?.takeIf { it.isNotBlank() }
                    ?: titleHint?.takeIf { it.isNotBlank() }
                    ?: (Uri.parse(normalized).host ?: normalized)

                val host = Uri.parse(normalized).host.orEmpty().removePrefix("www.")
                val updated = OfflineSiteEntity(
                    normalizedUrl = normalized,
                    host = host,
                    title = resolvedTitle.take(120),
                    localHtmlPath = file.absolutePath,
                    visitCount = existing?.visitCount ?: 1,
                    isPinnedOffline = (existing?.isPinnedOffline == true) || pinOffline,
                    lastSyncedAt = System.currentTimeMillis(),
                    sizeBytes = htmlBytes.size.toLong(),
                    contentHash = newHash
                )
                repository.upsertOfflineSite(updated)
                onProgress?.invoke(
                    if (bundledCount > 0) "Saved with $bundledCount bundled assets (${htmlBytes.size / 1024} KB)"
                    else "Saved offline (${htmlBytes.size / 1024} KB)",
                    100
                )

                SyncSiteOutcome(
                    entity = updated,
                    contentChanged = existing != null && existing.contentHash.isNotBlank() && existing.contentHash != newHash,
                    htmlBytes = htmlBytes,
                    bundledAssetCount = bundledCount
                )
            }
        }
    }

    private suspend fun bundleHtmlAssets(
        rawHtml: String,
        baseUrl: String,
        userAgent: String,
        extraBlockedDomains: Set<String>,
        onProgress: ((stage: String, percent: Int) -> Unit)?
    ): Pair<String, Int> = coroutineScope {
        val totalBudgetBytes = AtomicLong(rawHtml.length.toLong())
        val bundledCount = AtomicInteger(0)
        val fetchedAssetCounter = AtomicInteger(0)
        val semaphore = Semaphore(MAX_CONCURRENT_ASSETS)

        // 1. Collect stylesheet <link>, icon <link>, and <img src/data-src> URLs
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

        // Fetch stylesheets in parallel and inline CSS + CSS url(...) references
        val styleReplacements = stylesheetTags.mapNotNull { match ->
            val tag = match.value
            val href = extractAttr(tag, "href") ?: return@mapNotNull null
            val resolved = resolveUrl(baseUrl, href) ?: return@mapNotNull null
            async {
                if (fetchedAssetCounter.get() >= MAX_TOTAL_ASSETS ||
                    totalBudgetBytes.get() >= MAX_BUNDLE_BYTES
                ) {
                    reportAssetProgress("Finalizing bundle…")
                    return@async null
                }
                val cssText = semaphore.withPermit {
                    fetchTextAsset(resolved, userAgent, baseUrl, extraBlockedDomains, MAX_CSS_BYTES)
                }
                reportAssetProgress("Bundling styles & assets (${completedWork.get()}/$totalWork)…")
                if (cssText == null) return@async null

                val inlinedCss = inlineCssUrls(
                    css = cssText,
                    cssBaseUrl = resolved,
                    userAgent = userAgent,
                    extraBlockedDomains = extraBlockedDomains,
                    totalBudgetBytes = totalBudgetBytes,
                    fetchedAssetCounter = fetchedAssetCounter,
                    bundledCount = bundledCount,
                    semaphore = semaphore
                )
                val safeCss = inlinedCss.replace("</style", "<\\/style", ignoreCase = true)
                val bytesAdded = safeCss.length.toLong()
                if (totalBudgetBytes.addAndGet(bytesAdded) > MAX_BUNDLE_BYTES) return@async null
                fetchedAssetCounter.incrementAndGet()
                bundledCount.incrementAndGet()
                tag to "<style data-sakeaura-bundled=\"1\">$safeCss</style>"
            }
        }.awaitAll().filterNotNull()

        var html = rawHtml
        for ((orig, repl) in styleReplacements) {
            html = html.replaceFirst(orig, repl)
        }

        // Fetch favicon(s) and inline as data URI
        val iconReplacements = iconTags.mapNotNull { match ->
            val tag = match.value
            val href = extractAttr(tag, "href") ?: return@mapNotNull null
            if (href.startsWith("data:", ignoreCase = true)) return@mapNotNull null
            val resolved = resolveUrl(baseUrl, href) ?: return@mapNotNull null
            async {
                val dataUri = semaphore.withPermit {
                    fetchAsDataUri(
                        url = resolved,
                        userAgent = userAgent,
                        referer = baseUrl,
                        extraBlockedDomains = extraBlockedDomains,
                        maxBytes = MAX_ICON_BYTES,
                        totalBudgetBytes = totalBudgetBytes,
                        fetchedAssetCounter = fetchedAssetCounter
                    )
                }
                reportAssetProgress("Bundling page icon…")
                if (dataUri == null) return@async null
                bundledCount.incrementAndGet()
                tag to replaceAttr(tag, "href", dataUri)
            }
        }.awaitAll().filterNotNull()

        for ((orig, repl) in iconReplacements) {
            html = html.replaceFirst(orig, repl)
        }

        // Fetch images in parallel and inline as Base64 data URIs
        val imgCache = java.util.concurrent.ConcurrentHashMap<String, String>()
        val imgReplacements = imgTags.mapNotNull { match ->
            val tag = match.value
            val rawSrc = extractAttr(tag, "src")?.takeIf { it.isNotBlank() && !it.startsWith("data:", true) }
                ?: extractAttr(tag, "data-src")?.takeIf { it.isNotBlank() && !it.startsWith("data:", true) }
                ?: return@mapNotNull null
            val resolved = resolveUrl(baseUrl, rawSrc) ?: return@mapNotNull null
            async {
                if (fetchedAssetCounter.get() >= MAX_TOTAL_ASSETS ||
                    totalBudgetBytes.get() >= MAX_BUNDLE_BYTES
                ) {
                    reportAssetProgress("Wrapping up images…")
                    return@async null
                }
                val dataUri = imgCache[resolved] ?: semaphore.withPermit {
                    fetchAsDataUri(
                        url = resolved,
                        userAgent = userAgent,
                        referer = baseUrl,
                        extraBlockedDomains = extraBlockedDomains,
                        maxBytes = MAX_ASSET_BYTES,
                        totalBudgetBytes = totalBudgetBytes,
                        fetchedAssetCounter = fetchedAssetCounter
                    )
                }?.also { imgCache[resolved] = it }

                reportAssetProgress("Bundling images (${completedWork.get()}/$totalWork)…")
                if (dataUri == null) return@async null
                bundledCount.incrementAndGet()

                var updatedTag = if (extractAttr(tag, "src") != null) {
                    replaceAttr(tag, "src", dataUri)
                } else {
                    tag.replaceFirst("<img", "<img src=\"$dataUri\"", ignoreCase = true)
                }
                // Strip srcset so GeckoView immediately displays the bundled data URI offline
                updatedTag = SRCSET_ATTR_REGEX.replace(updatedTag, "")
                tag to updatedTag
            }
        }.awaitAll().filterNotNull()

        for ((orig, repl) in imgReplacements) {
            html = html.replaceFirst(orig, repl)
        }

        html to bundledCount.get()
    }

    private suspend fun inlineCssUrls(
        css: String,
        cssBaseUrl: String,
        userAgent: String,
        extraBlockedDomains: Set<String>,
        totalBudgetBytes: AtomicLong,
        fetchedAssetCounter: AtomicInteger,
        bundledCount: AtomicInteger,
        semaphore: Semaphore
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
                if (fetchedAssetCounter.get() >= MAX_TOTAL_ASSETS ||
                    totalBudgetBytes.get() >= MAX_BUNDLE_BYTES
                ) {
                    return@async null
                }
                val dataUri = semaphore.withPermit {
                    fetchAsDataUri(
                        url = resolved,
                        userAgent = userAgent,
                        referer = cssBaseUrl,
                        extraBlockedDomains = extraBlockedDomains,
                        maxBytes = MAX_CSS_ASSET_BYTES,
                        totalBudgetBytes = totalBudgetBytes,
                        fetchedAssetCounter = fetchedAssetCounter
                    )
                } ?: return@async null
                bundledCount.incrementAndGet()
                m.value to "url(\"$dataUri\")"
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

    private fun fetchAsDataUri(
        url: String,
        userAgent: String,
        referer: String,
        extraBlockedDomains: Set<String>,
        maxBytes: Int,
        totalBudgetBytes: AtomicLong,
        fetchedAssetCounter: AtomicInteger
    ): String? {
        if (ProxyAndSafetyDetector.evaluateUrl(url, extraBlockedDomains).isBlocked) return null
        if (totalBudgetBytes.get() >= MAX_BUNDLE_BYTES || fetchedAssetCounter.get() >= MAX_TOTAL_ASSETS) {
            return null
        }
        return runCatching {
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
                val declaredLength = body.contentLength()
                if (declaredLength > maxBytes) return@use null
                val bytes = readLimitedBytes(body.byteStream(), maxBytes) ?: return@use null
                if (bytes.isEmpty()) return@use null

                val estimatedBase64Len = (bytes.size * 4L) / 3L + 64L
                if (totalBudgetBytes.get() + estimatedBase64Len > MAX_BUNDLE_BYTES) return@use null

                val mime = resp.header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.takeIf { it.contains('/') }
                    ?: guessMimeType(url)

                totalBudgetBytes.addAndGet(estimatedBase64Len)
                fetchedAssetCounter.incrementAndGet()
                val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                "data:$mime;base64,$encoded"
            }
        }.getOrNull()
    }

    private fun readLimitedBytes(input: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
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

    suspend fun recordVisitAndAutoSync(
        rawUrl: String,
        titleHint: String?,
        desktopMode: Boolean,
        extraBlockedDomains: Set<String>,
        autoCacheEnabled: Boolean = true,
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

        val shouldCache = placeholder.isPinnedOffline || (autoCacheEnabled && nextVisits >= 2)
        if (shouldCache && isNetworkAvailable()) {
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
            runCatching { File(site.localHtmlPath).delete() }
        }
        repository.deleteOfflineSite(site.normalizedUrl)
    }

    suspend fun clearAllOfflineSites(): Long = withContext(Dispatchers.IO) {
        var freedBytes = 0L
        offlineDir.listFiles()?.forEach { f ->
            freedBytes += f.length()
            runCatching { f.delete() }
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

    internal fun guessMimeType(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return when {
            clean.endsWith(".png") -> "image/png"
            clean.endsWith(".jpg") || clean.endsWith(".jpeg") -> "image/jpeg"
            clean.endsWith(".webp") -> "image/webp"
            clean.endsWith(".gif") -> "image/gif"
            clean.endsWith(".svg") -> "image/svg+xml"
            clean.endsWith(".ico") -> "image/x-icon"
            clean.endsWith(".woff2") -> "font/woff2"
            clean.endsWith(".woff") -> "font/woff"
            clean.endsWith(".ttf") -> "font/ttf"
            else -> "application/octet-stream"
        }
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

    private fun injectBaseHref(html: String, baseUrl: String): String {
        if (html.contains("<base ", ignoreCase = true)) return html
        val safeBase = baseUrl.replace("\"", "&quot;")
        val baseTag = "<base href=\"$safeBase\">"
        val headRegex = Regex("<head(\\s[^>]*)?>", RegexOption.IGNORE_CASE)
        val match = headRegex.find(html)
        return if (match != null) {
            html.substring(0, match.range.last + 1) + baseTag + html.substring(match.range.last + 1)
        } else {
            "<head>$baseTag</head>$html"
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
        private const val MAX_CONCURRENT_ASSETS = 4
        private const val MAX_STYLESHEETS = 8
        private const val MAX_IMAGES = 28
        private const val MAX_CSS_SUB_ASSETS = 10
        private const val MAX_TOTAL_ASSETS = 40
        private const val MAX_CSS_BYTES = 350 * 1024
        private const val MAX_ASSET_BYTES = 512 * 1024
        private const val MAX_CSS_ASSET_BYTES = 200 * 1024
        private const val MAX_ICON_BYTES = 96 * 1024
        private const val MAX_BUNDLE_BYTES = 8L * 1024L * 1024L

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
