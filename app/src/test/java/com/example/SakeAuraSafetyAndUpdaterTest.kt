package com.example

import com.example.shield.BlockCategory
import com.example.shield.ProxyAndSafetyDetector
import com.example.shield.SafeSearchEnforcer
import com.example.shield.SearchEngine
import com.example.updater.GitHubSelfUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
