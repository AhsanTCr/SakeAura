package com.example

import com.example.data.ApkScanLogEntry
import com.example.data.ApkScanOutcome
import com.example.data.BookmarkEntity
import com.example.data.BookmarksHtmlCodec
import com.example.data.BrowserRepository
import com.example.data.HistoryDateBucket
import com.example.data.HistoryEntity
import com.example.data.HistoryGroupingHelper
import com.example.data.OfflineCrawlerHelpers
import com.example.data.OfflineSiteManager
import com.example.data.StorageUsageBreakdown
import com.example.shield.AntiTamperGuard
import com.example.shield.ApkSafetyInspector
import com.example.shield.BlockCategory
import com.example.shield.DnsBlockedLogBuffer
import com.example.shield.DnsBlockedLogEntry
import com.example.shield.DnsPacketFilter
import com.example.shield.PrivateDnsWatchdog
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.io.path.createTempDirectory
import com.example.shield.ProxyAndSafetyDetector
import com.example.shield.SafeSearchEnforcer
import com.example.shield.SearchEngine
import com.example.updater.GitHubSelfUpdater
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SakeAuraSafetyAndUpdaterTest {

    @Test
    fun `blocks bare-root and disposable-TLD hidden proxies while preserving legit infra`() {
        assertTrue(ProxyAndSafetyDetector.isHiddenProxyUrl("https://fastproxy.win/"))
        assertTrue(ProxyAndSafetyDetector.isHiddenProxyUrl("https://proxy.gd/"))
        assertTrue(ProxyAndSafetyDetector.isHiddenProxyUrl("https://unblock.cc/"))
        assertTrue(ProxyAndSafetyDetector.isHiddenProxyUrl("https://bypass.to/"))
        assertTrue(ProxyAndSafetyDetector.isHiddenProxyUrl("https://mirror-web.workers.dev/uv/service/hvtrs8%3A%2F%2Fexample.com"))

        assertFalse(ProxyAndSafetyDetector.isHiddenProxyUrl("https://envoyproxy.io/docs/"))
        assertFalse(ProxyAndSafetyDetector.isHiddenProxyUrl("https://developer.mozilla.org/en-US/"))
        assertFalse(ProxyAndSafetyDetector.isHiddenProxyUrl("https://github.com/Ahsantcr/sakeAura"))
    }

    @Test
    fun `unwraps base64 forwarding query parameters and blocks DoH`() {
        // Base64 of "https://fastproxy.win/go" -> aHR0cHM6Ly9mYXN0cHJveHkud2luL2dv
        val wrapped = "https://example.org/redirect?u=aHR0cHM6Ly9mYXN0cHJveHkud2luL2dv"
        val res = ProxyAndSafetyDetector.evaluateUrl(wrapped)
        assertTrue(res.isBlocked)
        assertEquals(BlockCategory.HIDDEN_PROXY, res.category)

        val doh = ProxyAndSafetyDetector.evaluateUrl("https://cloudflare-dns.com/dns-query")
        assertTrue(doh.isBlocked)
        assertEquals(BlockCategory.DOH_BYPASS, doh.category)
    }

    @Test
    fun `enforces safesearch on omnibox queries and search urls`() {
        val googleQuery = SafeSearchEnforcer.buildOmniboxDestination("kotlin compose", SearchEngine.GOOGLE)
        assertTrue(googleQuery.contains("safe=active"))

        val ddgUrl = SafeSearchEnforcer.enforceSafeSearchOnUrl("https://duckduckgo.com/?q=android")
        assertTrue(ddgUrl.contains("kp=1"))

        val braveUrl = SafeSearchEnforcer.enforceSafeSearchOnUrl("https://search.brave.com/search?q=geckoview")
        assertTrue(braveUrl.contains("safesearch=strict"))
    }

    @Test
    fun `parses release body metadata and compares version names`() {
        val body = """
            APK_VERSION_CODE=12
            APK_VERSION_NAME=1.12
            APK_SHA256=abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789
            APK_SHA256_ARM64=1111111111111111111111111111111111111111111111111111111111111111
            APK_SHA256_ARMV7=2222222222222222222222222222222222222222222222222222222222222222
        """.trimIndent()
        assertEquals(12, GitHubSelfUpdater.parseVersionCode(body, "v1.12"))
        assertEquals("1.12", GitHubSelfUpdater.parseVersionName(body, "v1.12"))
        assertEquals(
            "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            GitHubSelfUpdater.parseSha256(body)
        )
        assertEquals(
            "1111111111111111111111111111111111111111111111111111111111111111",
            GitHubSelfUpdater.parseSha256ForAbi(body, "arm64-v8a")
        )
        assertEquals(
            "2222222222222222222222222222222222222222222222222222222222222222",
            GitHubSelfUpdater.parseSha256ForAbi(body, "armeabi-v7a")
        )
        assertTrue(GitHubSelfUpdater.compareVersionNames("1.12", "1.05") > 0)
    }

    @Test
    fun `blocks AI undress and nudify domains and queries while allowing benign words`() {
        val undressApp = ProxyAndSafetyDetector.evaluateUrl("https://undress.app/")
        assertTrue(undressApp.isBlocked)
        assertEquals(BlockCategory.ADULT_CONTENT, undressApp.category)

        val undressAi = ProxyAndSafetyDetector.evaluateUrl("https://undress.ai/upload")
        assertTrue(undressAi.isBlocked)
        assertEquals(BlockCategory.ADULT_CONTENT, undressAi.category)

        val nudifySite = ProxyAndSafetyDetector.evaluateUrl("https://nudify.online/")
        assertTrue(nudifySite.isBlocked)

        val clothoff = ProxyAndSafetyDetector.evaluateUrl("https://clothoff.net/")
        assertTrue(clothoff.isBlocked)

        val searchQuery = ProxyAndSafetyDetector.evaluateUrl("https://www.google.com/search?q=undress+app&safe=active")
        assertTrue(searchQuery.isBlocked)
        assertEquals(BlockCategory.ADULT_CONTENT, searchQuery.category)

        // Benign words and universities must never false-positive
        assertFalse(ProxyAndSafetyDetector.evaluateUrl("https://www.sussex.ac.uk/").isBlocked)
        assertFalse(ProxyAndSafetyDetector.evaluateUrl("https://www.essex.ac.uk/").isBlocked)
        assertFalse(ProxyAndSafetyDetector.evaluateUrl("https://www.thelaundress.com/").isBlocked)
        assertFalse(ProxyAndSafetyDetector.evaluateUrl("https://www.dressbarn.com/").isBlocked)
    }

    @Test
    fun `detects login redirects and short sign-in forms without false-positiving dashboards`() {
        assertTrue(
            OfflineCrawlerHelpers.isLikelyLoginPage(
                requestedUrl = "https://portal.example.com/dashboard",
                finalUrl = "https://portal.example.com/login?next=%2Fdashboard",
                html = "<html><title>Portal</title><body><form></form></body></html>"
            )
        )
        assertTrue(
            OfflineCrawlerHelpers.isLikelyLoginPage(
                requestedUrl = "https://portal.example.com/app",
                finalUrl = "https://portal.example.com/app",
                html = "<html><title>Sign in</title><body><input type=\"password\" name=\"pw\"></body></html>"
            )
        )
        // Normal logged-in dashboard HTML should not be flagged as a login page
        assertFalse(
            OfflineCrawlerHelpers.isLikelyLoginPage(
                requestedUrl = "https://portal.example.com/dashboard",
                finalUrl = "https://portal.example.com/dashboard",
                html = "<html><title>My Dashboard</title><body><h1>Welcome back, Alex</h1></body></html>"
            )
        )
        // Signed-in account/settings page with change-password field and Sign out button must not false-positive
        assertFalse(
            OfflineCrawlerHelpers.isLikelyLoginPage(
                requestedUrl = "https://portal.example.com/account",
                finalUrl = "https://portal.example.com/account",
                html = "<html><title>Account Settings</title><body><a href=\"/logout\">Sign out</a><input type=\"password\" name=\"new_pw\"><span>Switch login</span></body></html>"
            )
        )
    }

    @Test
    fun `skips logout binary cross-origin and unsafe links during multi-page crawl`() {
        val origin = "https://docs.example.com"
        assertFalse(OfflineCrawlerHelpers.isSkipCrawlUrl("https://docs.example.com/guide/intro", origin, emptySet()))
        assertTrue(OfflineCrawlerHelpers.isSkipCrawlUrl("https://docs.example.com/logout", origin, emptySet()))
        assertTrue(OfflineCrawlerHelpers.isSkipCrawlUrl("https://docs.example.com/account?action=signout", origin, emptySet()))
        assertTrue(OfflineCrawlerHelpers.isSkipCrawlUrl("https://docs.example.com/manual.pdf", origin, emptySet()))
        assertTrue(OfflineCrawlerHelpers.isSkipCrawlUrl("https://other.example.com/page", origin, emptySet()))
        assertTrue(OfflineCrawlerHelpers.isSkipCrawlUrl("https://fastproxy.win/", origin, emptySet()))
    }

    @Test
    fun `rewrites internal links and asset paths accurately across root and subpages`() {
        val html = """
            <html><body>
              <a href="/about/">About</a>
              <a href="https://docs.example.com/guide#top">Guide</a>
              <a href="https://external.example.org/out">External</a>
              <a href="/logout">Logout</a>
            </body></html>
        """.trimIndent()
        val links = OfflineCrawlerHelpers.extractInternalLinks(
            html = html,
            pageBaseUrl = "https://docs.example.com/",
            rootOrigin = "https://docs.example.com",
            extraBlockedDomains = emptySet()
        )
        assertEquals(listOf("https://docs.example.com/about", "https://docs.example.com/guide"), links)

        val map = mapOf(
            "https://docs.example.com/" to "index.html",
            "https://docs.example.com/about" to "pages/p_2.html",
            "https://docs.example.com/guide" to "pages/p_3.html"
        )
        val fromRoot = OfflineCrawlerHelpers.rewriteInternalLinksToLocal(html, "https://docs.example.com/", "index.html", map)
        assertTrue(fromRoot.contains("href=\"pages/p_2.html\""))
        assertTrue(fromRoot.contains("href=\"pages/p_3.html#top\""))
        assertTrue(fromRoot.contains("href=\"https://external.example.org/out\""))

        assertEquals("../assets/s_1.css", OfflineCrawlerHelpers.relativePathBetween("pages/p_2.html", "assets/s_1.css"))
        assertEquals("assets/s_1.css", OfflineCrawlerHelpers.relativePathBetween("index.html", "assets/s_1.css"))
        assertEquals("../index.html", OfflineCrawlerHelpers.relativePathBetween("pages/p_2.html", "index.html"))
        assertEquals("p_3.html", OfflineCrawlerHelpers.relativePathBetween("pages/p_2.html", "pages/p_3.html"))
    }

    @Test
    fun `formats saved offline page labels and detects clipboard urls cleanly`() {
        assertEquals("Start page", OfflineCrawlerHelpers.formatPageLabel("https://docs.example.com/", "index.html"))
        assertEquals("/guide/intro", OfflineCrawlerHelpers.formatPageLabel("https://docs.example.com/guide/intro", "pages/p_2.html"))
        assertEquals("/docs?page=2", OfflineCrawlerHelpers.formatPageLabel("https://docs.example.com/docs?page=2", "pages/p_3.html"))

        assertTrue(OfflineCrawlerHelpers.isLikelyUrlText("https://github.com/Ahsantcr/sakeAura"))
        assertTrue(OfflineCrawlerHelpers.isLikelyUrlText("developer.android.com/compose"))
        assertFalse(OfflineCrawlerHelpers.isLikelyUrlText("how to cook pasta"))
        assertFalse(OfflineCrawlerHelpers.isLikelyUrlText("   "))
    }

    @Test
    fun `groups history items into Today Yesterday and Older buckets`() {
        val now = 1766188800000L // fixed mid-day reference point in UTC-like range
        val dayMs = 86_400_000L
        val items = listOf(
            HistoryEntity(id = 1, title = "Now", url = "https://a.example", visitedAt = now),
            HistoryEntity(id = 2, title = "Yest", url = "https://b.example", visitedAt = now - dayMs),
            HistoryEntity(id = 3, title = "Old", url = "https://c.example", visitedAt = now - (5 * dayMs))
        )
        val grouped = HistoryGroupingHelper.groupHistoryByDate(items, nowMillis = now)
        assertEquals(3, grouped.size)
        assertEquals(HistoryDateBucket.TODAY, grouped[0].first)
        assertEquals(HistoryDateBucket.YESTERDAY, grouped[1].first)
        assertEquals(HistoryDateBucket.OLDER, grouped[2].first)
    }

    @Test
    fun `exports and parses netscape bookmarks html with escaping and deduplication`() {
        val list = listOf(
            BookmarkEntity(id = 1, title = "Docs & Guides <v2>", url = "https://example.com/docs?a=1&b=2", createdAt = 1_700_000_000_000L),
            BookmarkEntity(id = 2, title = "SakeAura", url = "https://github.com/Ahsantcr/sakeAura", createdAt = 1_700_000_100_000L)
        )
        val html = BookmarksHtmlCodec.exportToNetscapeHtml(list)
        assertTrue(html.contains("NETSCAPE-Bookmark-file-1"))
        assertTrue(html.contains("Docs &amp; Guides &lt;v2&gt;"))

        val withExtras = html + """
            <DT><A HREF="javascript:alert(1)">Bad JS</A>
            <DT><A HREF="https://github.com/Ahsantcr/sakeAura">Duplicate</A>
        """.trimIndent()
        val parsed = BookmarksHtmlCodec.parseNetscapeHtml(withExtras)
        assertEquals(2, parsed.size)
        assertEquals("Docs & Guides <v2>", parsed[0].title)
        assertEquals("https://example.com/docs?a=1&b=2", parsed[0].url)
        assertEquals("https://github.com/Ahsantcr/sakeAura", parsed[1].url)
    }

    @Test
    fun `normalizes clamps and removes default entries in per-site text zoom map`() {
        var map = emptyMap<String, Int>()
        map = BrowserRepository.updateSiteZoomEntry(map, "www.Example.com", 190)
        map = BrowserRepository.updateSiteZoomEntry(map, "docs.kotlinlang.org", 50)
        assertEquals(mapOf("example.com" to 150, "docs.kotlinlang.org" to 80), map)

        // Resetting back to 100% removes the host override
        map = BrowserRepository.updateSiteZoomEntry(map, "example.com", 100)
        val roundTrip = BrowserRepository.parseSiteZoomMap(BrowserRepository.serializeSiteZoomMap(map))
        assertEquals(mapOf("docs.kotlinlang.org" to 80), roundTrip)
    }

    @Test
    fun `enforces custom blocklist and allowlist rules while keeping core safety locked`() {
        assertEquals("example.org", ProxyAndSafetyDetector.normalizeDomainRule("https://www.Example.org:8443/path"))
        assertEquals("sub.work.dev", ProxyAndSafetyDetector.normalizeDomainRule("*.sub.work.dev"))
        assertNull(ProxyAndSafetyDetector.normalizeDomainRule("not a domain"))

        val blocked = ProxyAndSafetyDetector.evaluateUrl(
            rawUrl = "https://cdn.distract.example/feed",
            customBlocklist = setOf("distract.example")
        )
        assertTrue(blocked.isBlocked)
        assertEquals(BlockCategory.CUSTOM_RULE, blocked.category)

        // Allowlist trusts false-positive proxy hostname while DoH and strict nudify remain locked
        assertTrue(ProxyAndSafetyDetector.evaluateUrl("https://my-dev-proxy.example.com/status").isBlocked)
        val allowed = ProxyAndSafetyDetector.evaluateUrl(
            rawUrl = "https://my-dev-proxy.example.com/status",
            customAllowlist = setOf("my-dev-proxy.example.com")
        )
        assertFalse(allowed.isBlocked)

        val dohStillBlocked = ProxyAndSafetyDetector.evaluateUrl(
            rawUrl = "https://cloudflare-dns.com/dns-query",
            customAllowlist = setOf("cloudflare-dns.com")
        )
        assertTrue(dohStillBlocked.isBlocked)
        assertEquals(BlockCategory.DOH_BYPASS, dohStillBlocked.category)
    }

    @Test
    fun `serializes and deduplicates signed-in sites and custom domain rules cleanly`() {
        val rules = setOf("distract.example", "portal.work.org")
        val parsedRules = BrowserRepository.parseDomainRulesJson(
            BrowserRepository.serializeDomainRulesJson(rules)
        )
        assertEquals(rules, parsedRules)

        var sites = BrowserRepository.upsertSignedInSite(
            existing = emptyList(),
            url = "https://www.portal.example.com/dashboard",
            title = "Team Portal",
            nowMillis = 1000L
        )
        sites = BrowserRepository.upsertSignedInSite(
            existing = sites,
            url = "https://docs.example.org/workspace",
            title = "Workspace",
            nowMillis = 2000L
        )
        sites = BrowserRepository.upsertSignedInSite(
            existing = sites,
            url = "https://portal.example.com/inbox",
            title = "Portal Inbox",
            nowMillis = 3000L
        )
        val roundTrip = BrowserRepository.parseSignedInSitesJson(
            BrowserRepository.serializeSignedInSitesJson(sites)
        )
        assertEquals(2, roundTrip.size)
        assertEquals("portal.example.com", roundTrip[0].host)
        assertEquals("Portal Inbox", roundTrip[0].title)
        assertEquals("docs.example.org", roundTrip[1].host)
    }

    @Test
    fun `persists and extracts per-domain remembered site permissions cleanly`() {
        val locKey = BrowserRepository.sitePermissionEntryKey("www.Maps.Example.com", BrowserRepository.PERM_GEOLOCATION)!!
        val notifKey = BrowserRepository.sitePermissionEntryKey("maps.example.com", BrowserRepository.PERM_NOTIFICATIONS)!!
        val otherKey = BrowserRepository.sitePermissionEntryKey("docs.example.org", BrowserRepository.PERM_PROTECTED_MEDIA)!!

        var map = emptyMap<String, Boolean>()
        map = BrowserRepository.updateSitePermissionEntry(map, locKey, true)
        map = BrowserRepository.updateSitePermissionEntry(map, notifKey, false)
        map = BrowserRepository.updateSitePermissionEntry(map, otherKey, true)

        val roundTrip = BrowserRepository.parseSitePermissionsJson(
            BrowserRepository.serializeSitePermissionsJson(map)
        )
        assertEquals(3, roundTrip.size)
        val extracted = BrowserRepository.extractPermissionsForHost(roundTrip, "https://www.maps.example.com".substringAfter("://"))
        assertEquals(
            listOf(
                BrowserRepository.PERM_GEOLOCATION to true,
                BrowserRepository.PERM_NOTIFICATIONS to false
            ),
            extracted
        )
    }

    @Test
    fun `builds safesearch urls across all quick search switcher engines`() {
        val q = "jetpack compose camera"
        val google = SafeSearchEnforcer.buildOmniboxDestination(q, SearchEngine.GOOGLE)
        val ddg = SafeSearchEnforcer.buildOmniboxDestination(q, SearchEngine.DUCKDUCKGO)
        val brave = SafeSearchEnforcer.buildOmniboxDestination(q, SearchEngine.BRAVE)

        assertTrue(google.contains("google.com/search") && google.contains("safe=active"))
        assertTrue(ddg.contains("duckduckgo.com/") && ddg.contains("kp=1"))
        assertTrue(brave.contains("search.brave.com/search") && brave.contains("safesearch=strict"))
    }

    @Test
    fun `computes recursive directory size and storage breakdown totals accurately`() {
        val tempRoot = createTempDirectory("sakeaura_storage_test").toFile()
        try {
            val offlineDir = File(tempRoot, "offline").apply { mkdirs() }
            val subDir = File(offlineDir, "site_a").apply { mkdirs() }
            File(subDir, "index.html").writeBytes(ByteArray(2048))
            File(subDir, "style.css").writeBytes(ByteArray(1024))

            val cacheDir = File(tempRoot, "cache").apply { mkdirs() }
            File(cacheDir, "chunk.bin").writeBytes(ByteArray(512))

            val offlineSize = OfflineSiteManager.computeDirectorySize(offlineDir)
            val cacheSize = OfflineSiteManager.computeDirectorySize(cacheDir)
            assertEquals(3072L, offlineSize)
            assertEquals(512L, cacheSize)

            val summary = StorageUsageBreakdown(
                offlineBundlesBytes = offlineSize,
                webCacheBytes = cacheSize,
                offlineSiteCount = 1
            )
            assertEquals(3584L, summary.totalBytes)
            assertEquals("3 KB", OfflineSiteManager.formatBytes(summary.offlineBundlesBytes))
            assertEquals("0 KB", OfflineSiteManager.formatBytes(summary.webCacheBytes))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `blocks apk and alternative browser installer downloads even when allowlisted`() {
        assertTrue(ProxyAndSafetyDetector.isBlockedInstallerDownload("https://cdn.example.com/browser.apk"))
        assertTrue(ProxyAndSafetyDetector.isBlockedInstallerDownload("https://cdn.example.com/bundle.xapk?v=12"))
        assertTrue(
            ProxyAndSafetyDetector.isBlockedInstallerDownload(
                url = "https://cdn.example.com/download?id=99",
                fileName = "chrome-mod.apks",
                contentType = "application/octet-stream"
            )
        )
        assertTrue(
            ProxyAndSafetyDetector.isBlockedInstallerDownload(
                url = "https://cdn.example.com/dl",
                fileName = "app.bin",
                contentType = "application/vnd.android.package-archive"
            )
        )
        assertTrue(
            ProxyAndSafetyDetector.isBlockedInstallerDownload(
                url = "https://cdn.example.com/get?file=opera.apk"
            )
        )

        val mirrorBlocked = ProxyAndSafetyDetector.evaluateUrl(
            rawUrl = "https://www.apkmirror.com/apk/mozilla/firefox/",
            customAllowlist = setOf("apkmirror.com")
        )
        assertTrue(mirrorBlocked.isBlocked)
        assertEquals(BlockCategory.APP_INSTALLER_BYPASS, mirrorBlocked.category)

        val browserDlBlocked = ProxyAndSafetyDetector.evaluateUrl("https://brave.com/download/")
        assertTrue(browserDlBlocked.isBlocked)
        assertEquals(BlockCategory.APP_INSTALLER_BYPASS, browserDlBlocked.category)

        // Legit PDFs, developer docs, and SakeAura's own GitHub repo must remain allowed
        assertFalse(ProxyAndSafetyDetector.isBlockedInstallerDownload("https://example.org/report.pdf", "report.pdf", "application/pdf"))
        assertFalse(ProxyAndSafetyDetector.evaluateUrl("https://developer.mozilla.org/en-US/docs/Web").isBlocked)
        assertFalse(ProxyAndSafetyDetector.evaluateUrl("https://github.com/Ahsantcr/sakeAura").isBlocked)
    }

    @Test
    fun `validates hashes and verifies anti-tamper pin with unique salts and cooldown math`() {
        assertFalse(AntiTamperGuard.isValidNewPin("123"))
        assertFalse(AntiTamperGuard.isValidNewPin("12a4"))
        assertTrue(AntiTamperGuard.isValidNewPin("2468"))
        assertTrue(AntiTamperGuard.isValidNewPin("987654321012"))

        val hash1 = AntiTamperGuard.hashPin("4826")
        val hash2 = AntiTamperGuard.hashPin("4826")
        assertNotEquals(hash1, hash2)
        assertTrue(AntiTamperGuard.verifyPin("4826", hash1))
        assertTrue(AntiTamperGuard.verifyPin("4826", hash2))
        assertFalse(AntiTamperGuard.verifyPin("0000", hash1))
        assertFalse(AntiTamperGuard.verifyPin("4826", "corrupted"))

        val start = 1_000_000L
        assertEquals(0L, AntiTamperGuard.remainingCooldownMillis(start, cooldownMinutes = 0, nowMillis = start))
        val rem = AntiTamperGuard.remainingCooldownMillis(start, cooldownMinutes = 5, nowMillis = start + 185_000L)
        assertEquals(115_000L, rem)
        assertEquals("1:55", AntiTamperGuard.formatCooldown(rem))
        assertEquals("42s", AntiTamperGuard.formatCooldown(42_000L))
    }

    @Test
    fun `parses ipv4 udp dns queries and builds nxdomain reply swapping ip and ports`() {
        val domainLabels = listOf("pornhub", "com")
        val dnsQuery = buildList<Byte> {
            // TxID 0x1234, standard query flags, QDCOUNT=1
            add(0x12); add(0x34); add(0x01); add(0x00)
            add(0x00); add(0x01); add(0x00); add(0x00)
            add(0x00); add(0x00); add(0x00); add(0x00)
            domainLabels.forEach { label ->
                add(label.length.toByte())
                label.toByteArray(Charsets.US_ASCII).forEach { add(it) }
            }
            add(0x00) // root label
            add(0x00); add(0x01) // QTYPE = A
            add(0x00); add(0x01) // QCLASS = IN
        }.toByteArray()

        val udpLen = 8 + dnsQuery.size
        val totalLen = 20 + udpLen
        val packet = ByteArray(totalLen)
        packet[0] = 0x45 // IPv4, IHL=5 (20 bytes)
        packet[2] = ((totalLen ushr 8) and 0xFF).toByte()
        packet[3] = (totalLen and 0xFF).toByte()
        packet[9] = 17 // UDP
        // Src IP: 10.214.0.1, Dst IP: 10.214.0.2
        packet[12] = 10; packet[13] = 214.toByte(); packet[14] = 0; packet[15] = 1
        packet[16] = 10; packet[17] = 214.toByte(); packet[18] = 0; packet[19] = 2
        // Src Port: 51234 (0xC822), Dst Port: 53 (0x0035)
        packet[20] = 0xC8.toByte(); packet[21] = 0x22
        packet[22] = 0x00; packet[23] = 0x35
        packet[24] = ((udpLen ushr 8) and 0xFF).toByte()
        packet[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(dnsQuery, 0, packet, 28, dnsQuery.size)

        val parsed = DnsPacketFilter.parseIpv4UdpDnsQuery(packet, packet.size)
        assertNotNull(parsed)
        assertEquals("pornhub.com", parsed!!.domain)

        val nx = DnsPacketFilter.buildNxDomainResponse(packet, parsed)
        // Src/Dst IPs swapped
        assertEquals(2, nx[15].toInt() and 0xFF)
        assertEquals(1, nx[19].toInt() and 0xFF)
        // Src/Dst UDP ports swapped
        assertEquals(53, ((nx[20].toInt() and 0xFF) shl 8) or (nx[21].toInt() and 0xFF))
        assertEquals(51234, ((nx[22].toInt() and 0xFF) shl 8) or (nx[23].toInt() and 0xFF))
        // TxID preserved and RCODE = 3 (NXDOMAIN)
        assertEquals(0x12, nx[28].toInt() and 0xFF)
        assertEquals(0x34, nx[29].toInt() and 0xFF)
        assertEquals(0x81, nx[30].toInt() and 0xFF)
        assertEquals(0x83, nx[31].toInt() and 0xFF)

        assertNull(DnsPacketFilter.parseIpv4UdpDnsQuery(ByteArray(12), 12))
    }

    @Test
    fun `apk safety inspector rejects browsers vpns stores and manifest threats while allowing benign apps`() {
        assertTrue(ApkSafetyInspector.isBlockedPackageOrLabel("com.android.chrome", "Chrome"))
        assertTrue(ApkSafetyInspector.isBlockedPackageOrLabel("org.mozilla.firefox", "Firefox"))
        assertTrue(ApkSafetyInspector.isBlockedPackageOrLabel("com.brave.browser", "Brave"))
        assertTrue(ApkSafetyInspector.isBlockedPackageOrLabel("org.torproject.torbrowser", "Tor"))
        assertTrue(ApkSafetyInspector.isBlockedPackageOrLabel("org.fdroid.fdroid", "F-Droid"))
        assertTrue(ApkSafetyInspector.isBlockedPackageOrLabel("com.example.fastvpn", "Secure Shield"))
        assertTrue(ApkSafetyInspector.isBlockedPackageOrLabel("com.example.notes", "Mini Browser"))

        assertFalse(ApkSafetyInspector.isBlockedPackageOrLabel("org.signal.messenger", "Signal"))
        assertFalse(ApkSafetyInspector.isBlockedPackageOrLabel("com.notes.simple", "Simple Notes"))

        val vpnUtf8 = "manifest android.permission.BIND_VPN_SERVICE".toByteArray(StandardCharsets.ISO_8859_1)
        assertNotNull(ApkSafetyInspector.inspectManifestBytesForThreats(vpnUtf8))

        val browserUtf16 = "manifest android.intent.category.APP_BROWSER".toByteArray(StandardCharsets.UTF_16LE)
        assertNotNull(ApkSafetyInspector.inspectManifestBytesForThreats(browserUtf16))

        val benign = "manifest com.notes.simple android.intent.category.LAUNCHER".toByteArray(StandardCharsets.UTF_16LE)
        assertNull(ApkSafetyInspector.inspectManifestBytesForThreats(benign))
    }

    @Test
    fun `distinguishes hard-blocked installer mirrors from inspectable standalone apk urls`() {
        assertTrue(ProxyAndSafetyDetector.isHardBlockedInstallerSource("https://www.apkmirror.com/apk/org/app/"))
        assertTrue(ProxyAndSafetyDetector.isHardBlockedInstallerSource("https://brave.com/download/"))
        assertTrue(ProxyAndSafetyDetector.isHardBlockedInstallerSource("https://cdn.example.org/app.xapk"))
        assertTrue(ProxyAndSafetyDetector.isHardBlockedInstallerSource("https://cdn.example.org/dl", fileName = "split.apks"))

        assertFalse(ProxyAndSafetyDetector.isStandaloneApkUrl("https://www.apkmirror.com/apk/org/app.apk"))
        assertFalse(ProxyAndSafetyDetector.isStandaloneApkUrl("https://cdn.example.org/bundle.xapk"))
        assertTrue(ProxyAndSafetyDetector.isStandaloneApkUrl("https://github.com/signalapp/Signal-Android/releases/download/v7/Signal-7.apk"))
        assertTrue(
            ProxyAndSafetyDetector.isStandaloneApkUrl(
                url = "https://releases.example.org/latest",
                fileName = "notes.apk",
                contentType = "application/vnd.android.package-archive"
            )
        )
        assertFalse(ProxyAndSafetyDetector.isStandaloneApkUrl("https://example.org/report.pdf", "report.pdf", "application/pdf"))
    }

    @Test
    fun `enforces escalating anti-tamper pin lockout delays`() {
        assertEquals(0L, AntiTamperGuard.computePinLockoutDurationMillis(0))
        assertEquals(0L, AntiTamperGuard.computePinLockoutDurationMillis(2))
        assertEquals(30_000L, AntiTamperGuard.computePinLockoutDurationMillis(3))
        assertEquals(2 * 60_000L, AntiTamperGuard.computePinLockoutDurationMillis(5))
        assertEquals(10 * 60_000L, AntiTamperGuard.computePinLockoutDurationMillis(7))
        assertEquals(30 * 60_000L, AntiTamperGuard.computePinLockoutDurationMillis(9))

        assertEquals(15_000L, AntiTamperGuard.remainingPinLockoutMillis(100_000L, 85_000L))
        assertEquals(0L, AntiTamperGuard.remainingPinLockoutMillis(100_000L, 120_000L))
        assertEquals(0L, AntiTamperGuard.remainingPinLockoutMillis(0L, 85_000L))
    }

    @Test
    fun `deduplicates caps and round-trips dns blocked logs and apk scan logs`() {
        val e1 = DnsBlockedLogEntry("pornhub.com", "Adult Content", 10_000L)
        val e1Dup = DnsBlockedLogEntry("pornhub.com", "Adult Content", 11_500L)
        val e2 = DnsBlockedLogEntry("fastproxy.win", "Hidden Proxy / Unblocker", 12_000L)
        val e1Later = DnsBlockedLogEntry("pornhub.com", "Adult Content", 15_000L)

        var dnsLogs = DnsBlockedLogBuffer.prependBounded(emptyList(), e1, maxEntries = 3)
        dnsLogs = DnsBlockedLogBuffer.prependBounded(dnsLogs, e1Dup, maxEntries = 3)
        assertEquals(1, dnsLogs.size)
        dnsLogs = DnsBlockedLogBuffer.prependBounded(dnsLogs, e2, maxEntries = 3)
        dnsLogs = DnsBlockedLogBuffer.prependBounded(dnsLogs, e1Later, maxEntries = 3)
        assertEquals(3, dnsLogs.size)
        assertEquals("pornhub.com", dnsLogs[0].domain)
        assertEquals(15_000L, dnsLogs[0].timestampMillis)

        val roundTripDns = BrowserRepository.parseDnsBlockedLogsJson(
            BrowserRepository.serializeDnsBlockedLogsJson(dnsLogs)
        )
        assertEquals(dnsLogs, roundTripDns)

        val apkLogs = listOf(
            ApkScanLogEntry(
                fileName = "Signal-7.apk",
                packageName = "org.signal.messenger",
                appLabel = "Signal",
                outcome = ApkScanOutcome.RELEASED_INSTALL,
                reason = "Approved & released for install",
                sha256Short = "ABCDEF1234567890",
                timestampMillis = 20_000L
            ),
            ApkScanLogEntry(
                fileName = "mystery.apk",
                packageName = "com.example.vpn",
                appLabel = "",
                outcome = ApkScanOutcome.REJECTED_DELETED,
                reason = "Blocked VPN service",
                sha256Short = "",
                timestampMillis = 19_000L
            )
        )
        val roundTripApk = BrowserRepository.parseApkScanLogsJson(
            BrowserRepository.serializeApkScanLogsJson(apkLogs)
        )
        assertEquals(apkLogs, roundTripApk)
    }

    @Test
    fun `detects private dns drift accurately for silent auto-restore`() {
        val expected = "adult-filter-dns.cleanbrowsing.org"
        assertTrue(PrivateDnsWatchdog.shouldRestorePrivateDns("off", expected, expected, autoRestoreEnabled = true))
        assertTrue(PrivateDnsWatchdog.shouldRestorePrivateDns("opportunistic", "", expected, autoRestoreEnabled = true))
        assertTrue(PrivateDnsWatchdog.shouldRestorePrivateDns("hostname", "dns.google", expected, autoRestoreEnabled = true))
        assertTrue(PrivateDnsWatchdog.shouldRestorePrivateDns(null, null, expected, autoRestoreEnabled = true))

        assertFalse(PrivateDnsWatchdog.shouldRestorePrivateDns("hostname", expected, expected, autoRestoreEnabled = true))
        assertFalse(
            PrivateDnsWatchdog.shouldRestorePrivateDns(
                "HOSTNAME",
                "  ADULT-FILTER-DNS.CLEANBROWSING.ORG ",
                expected,
                autoRestoreEnabled = true
            )
        )
        assertFalse(PrivateDnsWatchdog.shouldRestorePrivateDns("off", "", expected, autoRestoreEnabled = false))
        assertFalse(PrivateDnsWatchdog.shouldRestorePrivateDns("off", "", "", autoRestoreEnabled = true))
    }
}
