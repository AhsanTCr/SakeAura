package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import com.example.browser.WebAppShortcutHelper
import com.example.engine.AuthedBytesFetchResult
import com.example.engine.AuthedHtmlFetchResult
import com.example.engine.LiveDomCapture
import com.example.shield.ProxyAndSafetyDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class SavedOfflinePage(
    val relPath: String,
    val originalUrl: String,
    val displayLabel: String,
    val fileUri: String
)

data class SyncSiteOutcome(
    val entity: OfflineSiteEntity,
    val contentChanged: Boolean,
    val localFileUri: String,
    val bundledAssetCount: Int = 0,
    val pageCount: Int = 1,
    val isAuthenticatedSnapshot: Boolean = false
)

data class StorageUsageBreakdown(
    val offlineBundlesBytes: Long = 0L,
    val webCacheBytes: Long = 0L,
    val offlineSiteCount: Int = 0
) {
    val totalBytes: Long
        get() = offlineBundlesBytes + webCacheBytes
}

private data class CrawledPage(
    val requestedUrl: String,
    val finalUrl: String,
    val canonicalKey: String,
    val relPath: String,
    val rawHtml: String,
    var processedHtml: String
)

private data class FetchedHtmlPayload(
    val finalUrl: String,
    val html: String,
    val contentType: String,
    val viaAuthenticatedSession: Boolean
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

    private val pageMapCache = ConcurrentHashMap<String, Pair<Long, Map<String, String>>>()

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

    fun resolveOriginalUrlForLocalFileUri(fileUri: String): String? {
        if (!isOfflineBundleFileUri(fileUri)) return null
        val filePath = runCatching { java.net.URI(fileUri).path }.getOrNull() ?: return null
        val targetFile = File(filePath).canonicalFile
        val offlineCanonical = offlineDir.canonicalFile
        val relativeToOffline = runCatching { targetFile.relativeTo(offlineCanonical).path }.getOrNull()
            ?: return null
        val normalizedRel = relativeToOffline.replace(File.separatorChar, '/')
        val siteKey = normalizedRel.substringBefore('/')
        val pageRelPath = normalizedRel.substringAfter('/', "").substringBefore('#').substringBefore('?')
        if (siteKey.isBlank() || pageRelPath.isBlank()) return null

        val siteDir = File(offlineCanonical, siteKey)
        val mapFile = File(siteDir, PAGES_MAP_FILE)
        if (!mapFile.exists()) return null

        val lastMod = mapFile.lastModified()
        val cached = pageMapCache[siteKey]
        val map = if (cached != null && cached.first == lastMod) {
            cached.second
        } else {
            val loaded = runCatching {
                val json = JSONObject(mapFile.readText(StandardCharsets.UTF_8))
                buildMap {
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = json.optString(k)
                        if (v.isNotBlank()) put(k, v)
                    }
                }
            }.getOrDefault(emptyMap())
            pageMapCache[siteKey] = lastMod to loaded
            loaded
        }
        return map[pageRelPath]
    }

    suspend fun listPagesForOfflineSite(site: OfflineSiteEntity): List<SavedOfflinePage> = withContext(Dispatchers.IO) {
        if (site.localHtmlPath.isBlank()) return@withContext emptyList()
        val indexFile = File(site.localHtmlPath)
        if (!indexFile.exists()) return@withContext emptyList()
        val siteDir = indexFile.parentFile ?: return@withContext emptyList()
        val mapFile = File(siteDir, PAGES_MAP_FILE)
        val pages = ArrayList<SavedOfflinePage>()
        if (mapFile.exists()) {
            runCatching {
                val json = JSONObject(mapFile.readText(StandardCharsets.UTF_8))
                val keys = json.keys()
                while (keys.hasNext()) {
                    val relPath = keys.next()
                    val originalUrl = json.optString(relPath).ifBlank { site.normalizedUrl }
                    val targetFile = File(siteDir, relPath)
                    if (targetFile.exists() && targetFile.length() > 0L) {
                        pages.add(
                            SavedOfflinePage(
                                relPath = relPath,
                                originalUrl = originalUrl,
                                displayLabel = OfflineCrawlerHelpers.formatPageLabel(originalUrl, relPath),
                                fileUri = targetFile.toURI().toString()
                            )
                        )
                    }
                }
            }
        }
        if (pages.isEmpty()) {
            pages.add(
                SavedOfflinePage(
                    relPath = "index.html",
                    originalUrl = site.normalizedUrl,
                    displayLabel = "Start page",
                    fileUri = indexFile.toURI().toString()
                )
            )
        }
        pages.sortedWith(
            compareBy<SavedOfflinePage>(
                { if (it.relPath == "index.html") 0 else 1 },
                {
                    Regex("""p_(\d+)\.html$""").find(it.relPath)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        ?: Int.MAX_VALUE
                },
                { it.relPath }
            )
        )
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
        allowMultiPage: Boolean = true,
        liveInitialCapture: LiveDomCapture? = null,
        authedFetcher: (suspend (String) -> AuthedHtmlFetchResult?)? = null,
        authedAssetFetcher: (suspend (String) -> AuthedBytesFetchResult?)? = null,
        onProgress: ((BundleProgressSnapshot) -> Unit)? = null
    ): Result<SyncSiteOutcome> = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawUrl)
        if (normalized.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid site URL."))
        val siteKey = sha256Hex(normalized.toByteArray(StandardCharsets.UTF_8)).take(32)
        val siteDir = File(offlineDir, siteKey)
        val stagingDir = File(offlineDir, "${siteKey}_tmp")

        try {
            currentCoroutineContext().ensureActive()
            val initialCheck = ProxyAndSafetyDetector.evaluateUrl(normalized, extraBlockedDomains)
            if (initialCheck.isBlocked) {
                error("Blocked unsafe site.")
            }

            val existing = repository.getOfflineSite(normalized)
            val lowRamOrLite = WebAppShortcutHelper.isLowRamDevice(context) ||
                readBootSpeedProfile(context) == SpeedProfile.ULTRA_LITE
            val maxPages = when {
                !allowMultiPage -> 1
                lowRamOrLite -> MAX_PAGES_LITE
                else -> MAX_PAGES_BALANCED
            }
            val maxBundleBytes = if (lowRamOrLite) MAX_BUNDLE_BYTES_LITE else MAX_BUNDLE_BYTES_BALANCED
            val maxTotalAssets = if (lowRamOrLite) MAX_TOTAL_ASSETS_LITE else MAX_TOTAL_ASSETS_BALANCED
            val maxImagesPerPage = if (lowRamOrLite) MAX_IMAGES_PER_PAGE_LITE else MAX_IMAGES_PER_PAGE_BALANCED
            val maxStylesheetsPerPage = if (lowRamOrLite) MAX_STYLESHEETS_PER_PAGE_LITE else MAX_STYLESHEETS_PER_PAGE_BALANCED
            val maxConcurrentAssets = if (lowRamOrLite) 3 else MAX_CONCURRENT_ASSETS

            val ua = if (desktopMode) {
                "Mozilla/5.0 (X11; Linux x86_64; rv:143.0) Gecko/20100101 Firefox/143.0"
            } else {
                "Mozilla/5.0 (Android 14; Mobile; rv:143.0) Gecko/143.0 Firefox/143.0"
            }

            onProgress?.invoke(
                BundleProgressSnapshot(
                    stage = if (liveInitialCapture != null) "Capturing open page…" else "Fetching start page…",
                    percent = 8,
                    pagesDone = 0,
                    pagesTotal = maxPages,
                    assetsDone = 0,
                    totalBytes = 0L
                )
            )

            // 1. Obtain root page (prefer live GeckoView DOM capture for exact signed-in state!)
            val rootPayload = if (liveInitialCapture != null && liveInitialCapture.html.isNotBlank()) {
                val liveFinalUrl = liveInitialCapture.url.ifBlank { normalized }
                if (ProxyAndSafetyDetector.evaluateUrl(liveFinalUrl, extraBlockedDomains).isBlocked) {
                    error("Redirected to blocked destination.")
                }
                FetchedHtmlPayload(
                    finalUrl = liveFinalUrl,
                    html = liveInitialCapture.html,
                    contentType = "text/html",
                    viaAuthenticatedSession = true
                )
            } else {
                fetchPageHtml(
                    url = normalized,
                    userAgent = ua,
                    extraBlockedDomains = extraBlockedDomains,
                    authedFetcher = authedFetcher,
                    allowOkHttpFallback = true
                ) ?: error("Unable to fetch page HTML.")
            }

            if (rootPayload.contentType.isNotBlank() &&
                !rootPayload.contentType.contains("text/html") &&
                !rootPayload.contentType.contains("application/xhtml") &&
                !rootPayload.contentType.contains("text/plain")
            ) {
                error("NON_HTML:${rootPayload.contentType}")
            }

            // Protect existing signed-in offline bundles from being overwritten by a logged-out sign-in redirect
            val rootLooksLikeLogin = OfflineCrawlerHelpers.isLikelyLoginPage(
                requestedUrl = normalized,
                finalUrl = rootPayload.finalUrl,
                html = rootPayload.html
            )
            if (liveInitialCapture == null && existing?.isAuthenticatedSnapshot == true && rootLooksLikeLogin) {
                error("SESSION_EXPIRED")
            }

            val isAuthenticatedSnapshot = when {
                liveInitialCapture != null && !rootLooksLikeLogin -> true
                rootPayload.viaAuthenticatedSession && !rootLooksLikeLogin -> true
                existing?.isAuthenticatedSnapshot == true && !rootLooksLikeLogin -> true
                else -> false
            }

            val rootOrigin = OfflineCrawlerHelpers.originOf(rootPayload.finalUrl)
                ?: OfflineCrawlerHelpers.originOf(normalized)
                ?: error("Unsupported site origin.")

            // Stage everything cleanly in a temp directory
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            val stagingAssetsDir = File(stagingDir, "assets").apply { mkdirs() }
            val stagingPagesDir = File(stagingDir, "pages")

            val totalBundleBytes = AtomicLong(0L)
            val assetCounter = AtomicInteger(0)
            val fileIndexCounter = AtomicInteger(0)
            val urlToAssetRelPath = ConcurrentHashMap<String, String>()
            val semaphore = Semaphore(maxConcurrentAssets)

            val crawledPages = ArrayList<CrawledPage>()
            val visitedCanonical = LinkedHashSet<String>()
            val queuedCanonical = LinkedHashSet<String>()
            val queue = ArrayDeque<String>()

            val rootCanonical = OfflineCrawlerHelpers.canonicalCrawlKey(rootPayload.finalUrl)
            val requestedCanonical = OfflineCrawlerHelpers.canonicalCrawlKey(normalized)
            visitedCanonical.add(rootCanonical)
            visitedCanonical.add(requestedCanonical)

            val rootBytes = rootPayload.html.toByteArray(StandardCharsets.UTF_8).size.toLong()
            totalBundleBytes.addAndGet(rootBytes)

            val rootPage = CrawledPage(
                requestedUrl = normalized,
                finalUrl = rootPayload.finalUrl,
                canonicalKey = rootCanonical,
                relPath = "index.html",
                rawHtml = rootPayload.html,
                processedHtml = rootPayload.html
            )
            crawledPages.add(rootPage)

            val allowCrawlSubpages = allowMultiPage && !rootPayload.contentType.contains("text/plain")
            if (allowCrawlSubpages) {
                val discovered = OfflineCrawlerHelpers.extractInternalLinks(
                    html = rootPayload.html,
                    pageBaseUrl = rootPayload.finalUrl,
                    rootOrigin = rootOrigin,
                    extraBlockedDomains = extraBlockedDomains,
                    maxLinks = maxPages * 4
                )
                for (link in discovered) {
                    if (link !in visitedCanonical && queuedCanonical.add(link)) {
                        queue.addLast(link)
                    }
                }
            }

            // First bundle assets for the root page so shared CSS/images are cached immediately
            val canBundleAssets = includeFullAssets && !rootPayload.contentType.contains("text/plain")
            if (canBundleAssets) {
                rootPage.processedHtml = bundlePageAssets(
                    rawHtml = rootPage.rawHtml,
                    baseUrl = rootPage.finalUrl,
                    pageRelPath = rootPage.relPath,
                    userAgent = ua,
                    extraBlockedDomains = extraBlockedDomains,
                    assetsDir = stagingAssetsDir,
                    totalBundleBytes = totalBundleBytes,
                    maxBundleBytes = maxBundleBytes,
                    maxTotalAssets = maxTotalAssets,
                    maxImages = maxImagesPerPage,
                    maxStylesheets = maxStylesheetsPerPage,
                    semaphore = semaphore,
                    assetCounter = assetCounter,
                    fileIndexCounter = fileIndexCounter,
                    urlToAssetRelPath = urlToAssetRelPath,
                    authedAssetFetcher = authedAssetFetcher
                )
            }

            var pageTargetEstimate = (1 + queue.size).coerceIn(1, maxPages)
            onProgress?.invoke(
                BundleProgressSnapshot(
                    stage = "Page 1/$pageTargetEstimate saved",
                    percent = if (pageTargetEstimate == 1) 85 else 18,
                    pagesDone = 1,
                    pagesTotal = pageTargetEstimate,
                    assetsDone = assetCounter.get(),
                    totalBytes = totalBundleBytes.get()
                )
            )

            // 2. BFS crawl same-origin subpages up to maxPages / maxBundleBytes
            var nextPageNumber = 2
            while (allowCrawlSubpages &&
                queue.isNotEmpty() &&
                crawledPages.size < maxPages &&
                totalBundleBytes.get() < maxBundleBytes
            ) {
                currentCoroutineContext().ensureActive()
                val nextUrl = queue.removeFirst()
                if (!visitedCanonical.add(nextUrl)) continue
                if (OfflineCrawlerHelpers.isSkipCrawlUrl(nextUrl, rootOrigin, extraBlockedDomains)) continue

                val pct = 18 + ((crawledPages.size * 70) / pageTargetEstimate.coerceAtLeast(1)).coerceIn(0, 70)
                onProgress?.invoke(
                    BundleProgressSnapshot(
                        stage = "Downloading page ${crawledPages.size + 1}/$pageTargetEstimate…",
                        percent = pct,
                        pagesDone = crawledPages.size,
                        pagesTotal = pageTargetEstimate,
                        assetsDone = assetCounter.get(),
                        totalBytes = totalBundleBytes.get()
                    )
                )

                val subPayload = fetchPageHtml(
                    url = nextUrl,
                    userAgent = ua,
                    extraBlockedDomains = extraBlockedDomains,
                    authedFetcher = authedFetcher,
                    // For authenticated snapshots, avoid polluting the bundle with logged-out OkHttp pages
                    allowOkHttpFallback = !isAuthenticatedSnapshot
                ) ?: continue

                if (subPayload.contentType.isNotBlank() &&
                    !subPayload.contentType.contains("text/html") &&
                    !subPayload.contentType.contains("application/xhtml")
                ) {
                    continue
                }

                // Make sure redirects stayed on the same safe origin and didn't bounce to login
                val subOrigin = OfflineCrawlerHelpers.originOf(subPayload.finalUrl) ?: continue
                if (!subOrigin.equals(rootOrigin, ignoreCase = true)) continue
                if (OfflineCrawlerHelpers.isLikelyLoginPage(nextUrl, subPayload.finalUrl, subPayload.html)) {
                    continue
                }

                val finalSubCanonical = OfflineCrawlerHelpers.canonicalCrawlKey(subPayload.finalUrl)
                if (finalSubCanonical != nextUrl && !visitedCanonical.add(finalSubCanonical)) {
                    continue
                }

                val htmlSize = subPayload.html.toByteArray(StandardCharsets.UTF_8).size.toLong()
                if (totalBundleBytes.get() + htmlSize > maxBundleBytes) {
                    break
                }
                totalBundleBytes.addAndGet(htmlSize)

                val relPath = "pages/p_${nextPageNumber++}.html"
                val subPage = CrawledPage(
                    requestedUrl = nextUrl,
                    finalUrl = subPayload.finalUrl,
                    canonicalKey = finalSubCanonical,
                    relPath = relPath,
                    rawHtml = subPayload.html,
                    processedHtml = subPayload.html
                )

                // Queue any newly discovered internal links
                if (crawledPages.size + 1 < maxPages) {
                    val moreLinks = OfflineCrawlerHelpers.extractInternalLinks(
                        html = subPayload.html,
                        pageBaseUrl = subPayload.finalUrl,
                        rootOrigin = rootOrigin,
                        extraBlockedDomains = extraBlockedDomains,
                        maxLinks = maxPages * 3
                    )
                    for (link in moreLinks) {
                        if (link !in visitedCanonical && queuedCanonical.add(link)) {
                            queue.addLast(link)
                        }
                    }
                    pageTargetEstimate = (crawledPages.size + 1 + queue.size).coerceIn(crawledPages.size + 1, maxPages)
                }

                if (canBundleAssets && totalBundleBytes.get() < maxBundleBytes) {
                    subPage.processedHtml = bundlePageAssets(
                        rawHtml = subPage.rawHtml,
                        baseUrl = subPage.finalUrl,
                        pageRelPath = subPage.relPath,
                        userAgent = ua,
                        extraBlockedDomains = extraBlockedDomains,
                        assetsDir = stagingAssetsDir,
                        totalBundleBytes = totalBundleBytes,
                        maxBundleBytes = maxBundleBytes,
                        maxTotalAssets = maxTotalAssets,
                        maxImages = maxImagesPerPage,
                        maxStylesheets = maxStylesheetsPerPage,
                        semaphore = semaphore,
                        assetCounter = assetCounter,
                        fileIndexCounter = fileIndexCounter,
                        urlToAssetRelPath = urlToAssetRelPath,
                        authedAssetFetcher = authedAssetFetcher
                    )
                }

                crawledPages.add(subPage)
            }

            currentCoroutineContext().ensureActive()
            onProgress?.invoke(
                BundleProgressSnapshot(
                    stage = "Linking ${crawledPages.size} page(s) for offline browsing…",
                    percent = 94,
                    pagesDone = crawledPages.size,
                    pagesTotal = crawledPages.size,
                    assetsDone = assetCounter.get(),
                    totalBytes = totalBundleBytes.get()
                )
            )

            // 3. Rewrite internal <a href> links across all saved pages & write pages_map.json
            val canonicalToLocalRelPath = LinkedHashMap<String, String>()
            val relPathToOriginalUrl = JSONObject()
            for (page in crawledPages) {
                canonicalToLocalRelPath[page.canonicalKey] = page.relPath
                canonicalToLocalRelPath[OfflineCrawlerHelpers.canonicalCrawlKey(page.requestedUrl)] = page.relPath
                relPathToOriginalUrl.put(page.relPath, page.finalUrl)
            }
            canonicalToLocalRelPath[requestedCanonical] = "index.html"

            if (crawledPages.size > 1) {
                stagingPagesDir.mkdirs()
            }

            var rootFinalBytes = ByteArray(0)
            for (page in crawledPages) {
                val linkedHtml = OfflineCrawlerHelpers.rewriteInternalLinksToLocal(
                    html = page.processedHtml,
                    pageBaseUrl = page.finalUrl,
                    fromPageRelPath = page.relPath,
                    canonicalToLocalRelPath = canonicalToLocalRelPath
                )
                val preparedHtml = injectOfflineMeta(linkedHtml, page.finalUrl)
                val bytes = preparedHtml.toByteArray(StandardCharsets.UTF_8)
                val outFile = File(stagingDir, page.relPath)
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(bytes)
                if (page.relPath == "index.html") {
                    rootFinalBytes = bytes
                }
            }

            File(stagingDir, PAGES_MAP_FILE).writeText(relPathToOriginalUrl.toString(), StandardCharsets.UTF_8)

            // 4. Atomically swap staging directory into final bundle directory
            if (siteDir.exists()) siteDir.deleteRecursively()
            if (!stagingDir.renameTo(siteDir)) {
                stagingDir.copyRecursively(siteDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            pageMapCache.remove(siteKey)

            val finalIndex = File(siteDir, "index.html")
            runCatching {
                val legacyFile = File(offlineDir, "${sha256Hex(normalized.toByteArray(StandardCharsets.UTF_8))}.html")
                if (legacyFile.exists()) legacyFile.delete()
            }

            val newHash = sha256Hex(rootFinalBytes)
            val resolvedTitle = liveInitialCapture?.title?.takeIf { it.isNotBlank() }
                ?: OfflineCrawlerHelpers.extractTitle(rootPayload.html)
                ?: titleHint?.takeIf { it.isNotBlank() }
                ?: (Uri.parse(normalized).host ?: normalized)

            val finalSizeBytes = directorySizeBytes(siteDir).coerceAtLeast(rootFinalBytes.size.toLong())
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
                contentHash = newHash,
                pageCount = crawledPages.size,
                isAuthenticatedSnapshot = isAuthenticatedSnapshot
            )
            repository.upsertOfflineSite(updated)

            val assetCount = assetCounter.get()
            val pageCount = crawledPages.size
            val sizeLabel = formatBytes(finalSizeBytes)
            onProgress?.invoke(
                BundleProgressSnapshot(
                    stage = "Saved $pageCount page(s), $assetCount assets ($sizeLabel)",
                    percent = 100,
                    pagesDone = pageCount,
                    pagesTotal = pageCount,
                    assetsDone = assetCount,
                    totalBytes = finalSizeBytes
                )
            )

            Result.success(
                SyncSiteOutcome(
                    entity = updated,
                    contentChanged = existing != null && existing.contentHash.isNotBlank() && existing.contentHash != newHash,
                    localFileUri = finalIndex.toURI().toString(),
                    bundledAssetCount = assetCount,
                    pageCount = pageCount,
                    isAuthenticatedSnapshot = isAuthenticatedSnapshot
                )
            )
        } catch (ce: CancellationException) {
            runCatching { if (stagingDir.exists()) stagingDir.deleteRecursively() }
            throw ce
        } catch (t: Throwable) {
            runCatching { if (stagingDir.exists()) stagingDir.deleteRecursively() }
            Result.failure(t)
        }
    }

    private suspend fun fetchPageHtml(
        url: String,
        userAgent: String,
        extraBlockedDomains: Set<String>,
        authedFetcher: (suspend (String) -> AuthedHtmlFetchResult?)?,
        allowOkHttpFallback: Boolean
    ): FetchedHtmlPayload? {
        if (ProxyAndSafetyDetector.evaluateUrl(url, extraBlockedDomains).isBlocked) return null

        // Prefer GeckoView same-origin authenticated fetch so signed-in cookies are preserved
        if (authedFetcher != null) {
            val authed = runCatching { authedFetcher(url) }.getOrNull()
            if (authed != null) {
                if (authed.ok && authed.html.isNotBlank()) {
                    val safeFinal = authed.finalUrl.ifBlank { url }
                    if (ProxyAndSafetyDetector.evaluateUrl(safeFinal, extraBlockedDomains).isBlocked) {
                        return null
                    }
                    return FetchedHtmlPayload(
                        finalUrl = safeFinal,
                        html = authed.html,
                        contentType = "text/html",
                        viaAuthenticatedSession = true
                    )
                }
                // Explicit HTTP auth failure / forbidden / error from browser session: don't overwrite with logged-out HTML
                if (authed.status in listOf(401, 403, 404, 410)) {
                    return null
                }
            }
        }

        if (!allowOkHttpFallback) return null

        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val finalUrl = resp.request.url.toString()
                if (ProxyAndSafetyDetector.evaluateUrl(finalUrl, extraBlockedDomains).isBlocked) {
                    return@use null
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                val rawBytes = resp.body?.let { readLimitedBytes(it.byteStream(), MAX_HTML_BYTES) }
                    ?: return@use null
                FetchedHtmlPayload(
                    finalUrl = finalUrl,
                    html = String(rawBytes, StandardCharsets.UTF_8),
                    contentType = contentType,
                    viaAuthenticatedSession = false
                )
            }
        }.getOrNull()
    }

    private suspend fun bundlePageAssets(
        rawHtml: String,
        baseUrl: String,
        pageRelPath: String,
        userAgent: String,
        extraBlockedDomains: Set<String>,
        assetsDir: File,
        totalBundleBytes: AtomicLong,
        maxBundleBytes: Long,
        maxTotalAssets: Int,
        maxImages: Int,
        maxStylesheets: Int,
        semaphore: Semaphore,
        assetCounter: AtomicInteger,
        fileIndexCounter: AtomicInteger,
        urlToAssetRelPath: ConcurrentHashMap<String, String>,
        authedAssetFetcher: (suspend (String) -> AuthedBytesFetchResult?)? = null
    ): String = coroutineScope {
        val stylesheetTags = STYLESHEET_LINK_REGEX.findAll(rawHtml).toList().take(maxStylesheets)
        val iconTags = ICON_LINK_REGEX.findAll(rawHtml).toList().take(3)
        val imgTags = IMG_TAG_REGEX.findAll(rawHtml).toList().take(maxImages)

        fun relFromPage(bundleAssetRelPath: String): String {
            return OfflineCrawlerHelpers.relativePathBetween(pageRelPath, bundleAssetRelPath)
        }

        suspend fun saveAssetToDisk(
            url: String,
            referer: String,
            maxBytes: Int,
            fallbackExt: String
        ): String? {
            urlToAssetRelPath[url]?.let { return it }
            if (ProxyAndSafetyDetector.evaluateUrl(url, extraBlockedDomains).isBlocked) return null
            if (assetCounter.get() >= maxTotalAssets || totalBundleBytes.get() >= maxBundleBytes) {
                return null
            }
            val result = semaphore.withPermit {
                currentCoroutineContext().ensureActive()
                urlToAssetRelPath[url]?.let { return@withPermit it }
                var fetchedBytes: ByteArray? = null
                var fetchedMime = ""
                var shouldTryAuthed = false

                runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", userAgent)
                        .header("Referer", referer)
                        .build()
                    assetClient.newCall(req).execute().use { resp ->
                        if (resp.code == 401 || resp.code == 403) {
                            shouldTryAuthed = true
                            return@use
                        }
                        if (!resp.isSuccessful) return@use
                        if (ProxyAndSafetyDetector.evaluateUrl(resp.request.url.toString(), extraBlockedDomains).isBlocked) {
                            return@use
                        }
                        val body = resp.body ?: return@use
                        if (body.contentLength() > maxBytes) return@use
                        val bytes = readLimitedBytes(body.byteStream(), maxBytes) ?: return@use
                        if (bytes.isNotEmpty()) {
                            fetchedBytes = bytes
                            fetchedMime = resp.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
                        }
                    }
                }

                if (fetchedBytes == null && authedAssetFetcher != null && shouldTryAuthed) {
                    val authed = runCatching { authedAssetFetcher.invoke(url) }.getOrNull()
                    if (authed != null && authed.ok && authed.bytes.isNotEmpty() && authed.bytes.size <= maxBytes) {
                        fetchedBytes = authed.bytes
                        fetchedMime = authed.contentType.substringBefore(';').trim()
                    }
                }

                val bytes = fetchedBytes ?: return@withPermit null
                if (totalBundleBytes.get() + bytes.size > maxBundleBytes) return@withPermit null
                val ext = OfflineCrawlerHelpers.extensionForMimeOrUrl(fetchedMime, url, fallbackExt)
                val name = "a_${fileIndexCounter.incrementAndGet()}.$ext"
                val outFile = File(assetsDir, name)
                outFile.writeBytes(bytes)
                totalBundleBytes.addAndGet(bytes.size.toLong())
                assetCounter.incrementAndGet()
                "assets/$name"
            }
            if (result != null) urlToAssetRelPath[url] = result
            return result
        }

        // 1. Download & deduplicate stylesheets (rewriting inner url(...) references to sibling filenames)
        val styleReplacements = stylesheetTags.mapNotNull { match ->
            val tag = match.value
            val href = OfflineCrawlerHelpers.extractAttr(tag, "href") ?: return@mapNotNull null
            val resolved = OfflineCrawlerHelpers.resolveHttpUrl(baseUrl, href) ?: return@mapNotNull null
            async {
                urlToAssetRelPath[resolved]?.let { existingCssRel ->
                    return@async tag to OfflineCrawlerHelpers.replaceAttr(tag, "href", relFromPage(existingCssRel))
                }
                if (assetCounter.get() >= maxTotalAssets || totalBundleBytes.get() >= maxBundleBytes) {
                    return@async null
                }
                val cssText = semaphore.withPermit {
                    fetchTextAsset(resolved, userAgent, baseUrl, extraBlockedDomains, MAX_CSS_BYTES)
                        ?: authedAssetFetcher?.let { fetcher ->
                            val authed = runCatching { fetcher.invoke(resolved) }.getOrNull()
                            if (authed != null && authed.ok && authed.bytes.isNotEmpty() && authed.bytes.size <= MAX_CSS_BYTES) {
                                String(authed.bytes, StandardCharsets.UTF_8)
                            } else null
                        }
                } ?: return@async null

                val rewrittenCss = rewriteCssUrlsToLocal(
                    css = cssText,
                    cssBaseUrl = resolved,
                    saveAsset = { assetUrl -> saveAssetToDisk(assetUrl, resolved, MAX_CSS_ASSET_BYTES, "bin") }
                )
                val cssName = "s_${fileIndexCounter.incrementAndGet()}.css"
                val cssBytes = rewrittenCss.toByteArray(StandardCharsets.UTF_8)
                if (totalBundleBytes.addAndGet(cssBytes.size.toLong()) > maxBundleBytes) return@async null
                File(assetsDir, cssName).writeBytes(cssBytes)
                assetCounter.incrementAndGet()
                val bundleRel = "assets/$cssName"
                urlToAssetRelPath[resolved] = bundleRel
                tag to OfflineCrawlerHelpers.replaceAttr(tag, "href", relFromPage(bundleRel))
            }
        }.awaitAll().filterNotNull()

        var html = rawHtml
        for ((orig, repl) in styleReplacements) {
            html = html.replaceFirst(orig, repl)
        }

        // 2. Download & deduplicate favicon(s)
        val iconReplacements = iconTags.mapNotNull { match ->
            val tag = match.value
            val href = OfflineCrawlerHelpers.extractAttr(tag, "href") ?: return@mapNotNull null
            val resolved = OfflineCrawlerHelpers.resolveHttpUrl(baseUrl, href) ?: return@mapNotNull null
            async {
                val bundleRel = saveAssetToDisk(resolved, baseUrl, MAX_ICON_BYTES, "ico") ?: return@async null
                tag to OfflineCrawlerHelpers.replaceAttr(tag, "href", relFromPage(bundleRel))
            }
        }.awaitAll().filterNotNull()

        for ((orig, repl) in iconReplacements) {
            html = html.replaceFirst(orig, repl)
        }

        // 3. Download & deduplicate images
        val imgReplacements = imgTags.mapNotNull { match ->
            val tag = match.value
            val rawSrc = OfflineCrawlerHelpers.extractAttr(tag, "src")?.takeIf { it.isNotBlank() && !it.startsWith("data:", true) }
                ?: OfflineCrawlerHelpers.extractAttr(tag, "data-src")?.takeIf { it.isNotBlank() && !it.startsWith("data:", true) }
                ?: return@mapNotNull null
            val resolved = OfflineCrawlerHelpers.resolveHttpUrl(baseUrl, rawSrc) ?: return@mapNotNull null
            async {
                val bundleRel = saveAssetToDisk(resolved, baseUrl, MAX_ASSET_BYTES, "img") ?: return@async null
                val localPath = relFromPage(bundleRel)
                var updatedTag = if (OfflineCrawlerHelpers.extractAttr(tag, "src") != null) {
                    OfflineCrawlerHelpers.replaceAttr(tag, "src", localPath)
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

        html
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
            val resolved = OfflineCrawlerHelpers.resolveHttpUrl(cssBaseUrl, rawUrl) ?: return@mapNotNull null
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

    private fun directorySizeBytes(dir: File): Long = computeDirectorySize(dir)

    suspend fun computeStorageBreakdown(offlineSiteCount: Int): StorageUsageBreakdown = withContext(Dispatchers.IO) {
        val offlineBytes = computeDirectorySize(offlineDir)
        val appCache = computeDirectorySize(context.cacheDir)
        val codeCache = context.codeCacheDir?.let { cc ->
            if (cc.canonicalPath != context.cacheDir.canonicalPath) computeDirectorySize(cc) else 0L
        } ?: 0L
        StorageUsageBreakdown(
            offlineBundlesBytes = offlineBytes,
            webCacheBytes = appCache + codeCache,
            offlineSiteCount = offlineSiteCount
        )
    }

    suspend fun clearWebCacheDirectories(): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        context.cacheDir.listFiles()?.forEach { child ->
            freed += computeDirectorySize(child)
            runCatching { child.deleteRecursively() }
        }
        context.codeCacheDir?.let { cc ->
            if (cc.canonicalPath != context.cacheDir.canonicalPath) {
                cc.listFiles()?.forEach { child ->
                    freed += computeDirectorySize(child)
                    runCatching { child.deleteRecursively() }
                }
            }
        }
        freed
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
        includeFullAssets: Boolean = true,
        authedFetcher: (suspend (String) -> AuthedHtmlFetchResult?)? = null,
        authedAssetFetcher: (suspend (String) -> AuthedBytesFetchResult?)? = null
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
            contentHash = existing?.contentHash.orEmpty(),
            pageCount = existing?.pageCount ?: 1,
            isAuthenticatedSnapshot = existing?.isAuthenticatedSnapshot == true
        )
        repository.upsertOfflineSite(placeholder)

        // Only auto-download in background when user explicitly turned on Auto-cache repeat visits
        if (autoCacheEnabled && (placeholder.isPinnedOffline || nextVisits >= 2) && isNetworkAvailable()) {
            if (existing?.isAuthenticatedSnapshot == true && authedFetcher == null) {
                return@withContext null
            }
            return@withContext downloadAndCacheSite(
                rawUrl = normalized,
                titleHint = titleHint,
                desktopMode = desktopMode,
                pinOffline = placeholder.isPinnedOffline,
                extraBlockedDomains = extraBlockedDomains,
                includeFullAssets = includeFullAssets,
                authedFetcher = authedFetcher,
                authedAssetFetcher = authedAssetFetcher
            ).getOrNull()
        }
        null
    }

    suspend fun syncAllSavedSites(
        extraBlockedDomains: Set<String>,
        includeFullAssets: Boolean = true,
        authedFetcher: (suspend (String) -> AuthedHtmlFetchResult?)? = null,
        authedAssetFetcher: (suspend (String) -> AuthedBytesFetchResult?)? = null,
        onSiteProgress: ((index: Int, total: Int, site: OfflineSiteEntity, snapshot: BundleProgressSnapshot) -> Unit)? = null
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext 0 to 0
        val sites = repository.getSyncableSites()
        var syncedCount = 0
        var protectedSkipped = 0
        sites.forEachIndexed { idx, site ->
            currentCoroutineContext().ensureActive()
            val res = downloadAndCacheSite(
                rawUrl = site.normalizedUrl,
                titleHint = site.title,
                desktopMode = false,
                pinOffline = site.isPinnedOffline,
                extraBlockedDomains = extraBlockedDomains,
                includeFullAssets = includeFullAssets,
                authedFetcher = authedFetcher,
                authedAssetFetcher = authedAssetFetcher,
                onProgress = { snap -> onSiteProgress?.invoke(idx, sites.size, site, snap) }
            )
            if (res.isSuccess) {
                syncedCount++
            } else if (res.exceptionOrNull()?.message == "SESSION_EXPIRED") {
                protectedSkipped++
            }
        }
        syncedCount to protectedSkipped
    }

    suspend fun deleteOfflineSite(site: OfflineSiteEntity) = withContext(Dispatchers.IO) {
        if (site.localHtmlPath.isNotBlank()) {
            runCatching {
                val f = File(site.localHtmlPath)
                if (f.name == "index.html" && f.parentFile?.parentFile == offlineDir) {
                    pageMapCache.remove(f.parentFile?.name.orEmpty())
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
        pageMapCache.clear()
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

    private fun injectOfflineMeta(html: String, baseUrl: String): String {
        // Keep relative assets/... and ../assets/... paths resolving locally (never inject remote <base href>)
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

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PAGES_MAP_FILE = "pages_map.json"
        private const val MAX_CONCURRENT_ASSETS = 5
        private const val MAX_HTML_BYTES = 4 * 1024 * 1024
        private const val MAX_CSS_SUB_ASSETS = 12
        private const val MAX_CSS_BYTES = 400 * 1024
        private const val MAX_ASSET_BYTES = 750 * 1024
        private const val MAX_CSS_ASSET_BYTES = 250 * 1024
        private const val MAX_ICON_BYTES = 96 * 1024

        const val MAX_PAGES_BALANCED = 15
        const val MAX_BUNDLE_BYTES_BALANCED = 20L * 1024L * 1024L
        private const val MAX_TOTAL_ASSETS_BALANCED = 140
        private const val MAX_IMAGES_PER_PAGE_BALANCED = 24
        private const val MAX_STYLESHEETS_PER_PAGE_BALANCED = 8

        const val MAX_PAGES_LITE = 8
        const val MAX_BUNDLE_BYTES_LITE = 10L * 1024L * 1024L
        private const val MAX_TOTAL_ASSETS_LITE = 64
        private const val MAX_IMAGES_PER_PAGE_LITE = 12
        private const val MAX_STYLESHEETS_PER_PAGE_LITE = 6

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

        fun computeDirectorySize(dir: File?): Long {
            if (dir == null || !dir.exists()) return 0L
            if (dir.isFile) return dir.length()
            var sum = 0L
            dir.walkTopDown().forEach { f ->
                if (f.isFile) sum += f.length()
            }
            return sum
        }

        fun formatBytes(bytes: Long): String {
            return if (bytes >= 1024L * 1024L) {
                String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
            } else {
                "${(bytes / 1024L).coerceAtLeast(0L)} KB"
            }
        }
    }
}
