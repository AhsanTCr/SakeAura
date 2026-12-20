package com.example.shield

import android.net.Uri
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class BlockCategory(val label: String) {
    HIDDEN_PROXY("Hidden Proxy / Unblocker"),
    ADULT_CONTENT("Adult Content"),
    GAMBLING("Gambling"),
    DOH_BYPASS("DNS-over-HTTPS Bypass"),
    CUSTOM_RULE("Custom Blocklist")
}

data class SafetyCheckResult(
    val isBlocked: Boolean,
    val category: BlockCategory? = null,
    val matchedRule: String? = null
)

object ProxyAndSafetyDetector {

    @Volatile
    private var activeCustomAllowlist: Set<String> = emptySet()

    @Volatile
    private var activeCustomBlocklist: Set<String> = emptySet()

    fun updateCustomRules(allowlist: Set<String>, blocklist: Set<String>) {
        activeCustomAllowlist = allowlist.mapNotNull { normalizeDomainRule(it) }.toSet()
        activeCustomBlocklist = blocklist.mapNotNull { normalizeDomainRule(it) }.toSet()
    }

    fun normalizeDomainRule(raw: String): String? {
        val trimmed = raw.trim().lowercase(Locale.US)
        if (trimmed.isBlank()) return null
        val extractedHost = if (trimmed.contains("://")) {
            runCatching { Uri.parse(trimmed).host }.getOrNull().orEmpty()
        } else {
            trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
        }
        val cleaned = extractedHost
            .substringBefore(':')
            .removePrefix("*.")
            .trim('.')
            .removePrefix("www.")
        if (cleaned.length !in 3..253 || !cleaned.contains('.')) return null
        val valid = cleaned.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' }
        if (!valid || cleaned.contains("..") || cleaned.startsWith('-') || cleaned.endsWith('-')) return null
        return cleaned
    }

    fun hostMatchesRule(host: String, rules: Set<String>): Boolean {
        if (host.isBlank() || rules.isEmpty()) return false
        val clean = host.lowercase(Locale.US).removeSuffix(".").removePrefix("www.")
        return rules.any { rule -> clean == rule || clean.endsWith(".$rule") }
    }

    private val LEGACY_INFRA_ALLOWLIST = setOf(
        "envoyproxy.io", "haproxy.org", "nginx.org", "mitmproxy.org",
        "proxyman.io", "charlesproxy.com", "squid-cache.org", "traefik.io",
        "caddyserver.com", "developer.mozilla.org", "developer.android.com"
    )

    private val BARE_PROXY_ROOTS = setOf(
        "proxy", "proxies", "unblock", "unblocker", "unblockers",
        "bypass", "anonymizer", "anonymiser", "webproxy", "surfproxy"
    )

    private val PROXY_ENGINE_STEMS = setOf(
        "croxyproxy", "blockaway", "proxyium", "proxysite", "rammerhead",
        "ultraviolet", "womginx", "holyunblocker", "holyub", "dogeproxy",
        "interstellarproxy", "shuttleproxy", "nebulaproxy", "scramjet",
        "corrosion", "glype", "miniproxy", "phproxy", "filterbypass",
        "hidemyass", "hideip", "plainproxies", "4everproxy", "megaproxy",
        "anonymouse", "stealthsurf", "kproxy", "proxynova", "proxify",
        "fastproxy"
    )

    private val DISPOSABLE_TLDS = listOf(
        ".win", ".gd", ".cc", ".ws", ".to", ".is", ".su", ".pw", ".cx",
        ".gg", ".lat", ".uno", ".ink", ".cfd", ".sbs", ".cyou", ".quest",
        ".rest", ".top", ".xyz", ".icu", ".buzz", ".click", ".tk", ".ml",
        ".ga", ".cf", ".gq", ".lol", ".club", ".live", ".online", ".site",
        ".workers.dev", ".pages.dev", ".vercel.app", ".netlify.app",
        ".replit.app", ".fly.dev", ".github.io"
    )

    private val PROXY_QUALIFIERS = setOf(
        "web", "site", "sites", "surf", "surfer", "browser", "hub", "zone",
        "portal", "free", "fast", "school", "online", "net", "now", "go",
        "pro", "vip", "mirror", "safe", "ssl", "onion", "stealth", "anon",
        "anonymous", "filter", "tube", "games", "all", "app", "get", "my"
    )

    private val PROXY_PATH_SIGNATURES = listOf(
        "/uv/service/", "/service/hvtrs", "/service/hvvr", "/uv/uv.",
        "/scramjet/", "/womginx/", "/corrosion/", "/rh/", "/rammerhead/",
        "/bare/", "/browse.php", "/includes/process.php", "/miniproxy.php",
        "/nph-proxy.cgi", "/proxy.php", "/webproxy/", "/unblocker/"
    )

    private val DOH_ENDPOINTS = setOf(
        "dns.google", "cloudflare-dns.com", "mozilla.cloudflare-dns.com",
        "dns.quad9.net", "doh.opendns.com", "dns.adguard.com",
        "dns.nextdns.io", "doh.cleanbrowsing.org"
    )

    private val ADULT_HOST_KEYWORDS = listOf(
        "undress", "nudify", "nudifier", "deepnude", "clothoff", "clothes-off",
        "clothremover", "clothesremover", "nudeai", "ainude", "fakenude",
        "soulgen", "pornpen", "pornworks", "porngen", "spicychat", "crushon",
        "candy.ai", "candyai", "seduced.ai", "seducedai", "dreamgf", "muah.ai",
        "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn",
        "chaturbate", "onlyfans", "spankbang", "brazzers", "rule34",
        "nhentai", "hanime", "hentai", "erome", "cam4", "bongacams",
        "stripchat", "livejasmin", "myfreecams", "eporner", "fapello",
        "coomer", "kemono", "simpcity", "camsoda", "jerkmate", "motherless",
        "beeg", "tnaflix", "tube8", "youjizz", "drtuber", "xtube", "javhd",
        "missav", "njav", "e-hentai", "exhentai", "gelbooru", "danbooru",
        "porn", "xxx", "nsfw", "escort", "camgirl"
    )

    private val SAFE_WORD_EXCLUSIONS = listOf(
        "sussex", "essex", "wessex", "middlesex", "laundress", "sexeducation", "headdress"
    )

    private val STRICT_URL_AND_QUERY_REGEX = Regex(
        """(?:^|[^a-z0-9])(undress(?:ing|er|app|ai|me)?|nudif(?:y|ier|ying|me)|deepnude|clothoff|cloth[-_ ]?remover|clothes[-_ ]?remover|remove[-_ ]?clothes|porn(?:hub|pen|works)?|xxx|hentai|nsfw|xvideos|xnxx|xhamster|redtube|youporn|onlyfans|chaturbate|rule34|nhentai|stripchat|bongacams|livejasmin|erome|fapello|camgirl|sex[-_ ]?cam)(?:[^a-z0-9]|$)""",
        RegexOption.IGNORE_CASE
    )

    private val GAMBLING_HOST_KEYWORDS = listOf(
        "bet365", "1xbet", "stake.com", "roobet", "draftkings", "fanduel",
        "betway", "pokerstars", "888casino", "bovada", "betmgm",
        "caesars", "unibet", "williamhill", "ladbrokes", "paddypower",
        "sportsbook", "onlinecasino"
    )

    private val FORWARDING_QUERY_KEYS = listOf(
        "u", "url", "target", "dest", "destination", "cdurl", "proxy_url", "q", "link"
    )

    fun hostLooksLikeProxy(host: String): Boolean {
        val clean = host.lowercase(Locale.US).trim().removeSuffix(".")
        if (clean.isBlank() || LEGACY_INFRA_ALLOWLIST.any { clean == it || clean.endsWith(".$it") }) {
            return false
        }
        val labels = clean.split('.').filter { it.isNotBlank() }
        if (labels.size < 2) return false
        val rootLabels = labels.dropLast(1).filterNot { it in setOf("www", "m", "mobile", "app", "web") }
        val hostBody = rootLabels.joinToString(".")
        if (hostBody.isBlank()) return false

        // Catches bare roots like proxy.gd, unblock.cc, bypass.to immediately
        if (rootLabels.any { it in BARE_PROXY_ROOTS }) return true

        // Catches fastproxy.win, croxyproxy.*, ultraviolet.*, etc.
        if (PROXY_ENGINE_STEMS.any { hostBody.contains(it) }) return true

        val tokens = rootLabels.flatMap { it.split('-', '_') }.filter { it.isNotBlank() }
        val hasRoot = tokens.any { it in BARE_PROXY_ROOTS } || BARE_PROXY_ROOTS.any { hostBody.contains(it) }
        if (!hasRoot) return false

        if (DISPOSABLE_TLDS.any { clean.endsWith(it) }) return true
        return tokens.any { it in PROXY_QUALIFIERS } ||
            PROXY_QUALIFIERS.any { q ->
                BARE_PROXY_ROOTS.any { r -> hostBody.contains("$r$q") || hostBody.contains("$q$r") }
            }
    }

    fun decodeUltravioletXor(encoded: String): String? {
        val trimmed = encoded.trim()
        if (!trimmed.startsWith("hvtrs", ignoreCase = true) &&
            !trimmed.startsWith("hvvr", ignoreCase = true)
        ) {
            return null
        }
        // Ultraviolet XOR-2 transforms every odd-indexed character by XOR 2
        val sb = StringBuilder(trimmed.length)
        for (i in trimmed.indices) {
            val ch = trimmed[i]
            sb.append(if (i % 2 == 1) (ch.code xor 2).toChar() else ch)
        }
        val decoded = sb.toString()
        return if (decoded.startsWith("http://", ignoreCase = true) ||
            decoded.startsWith("https://", ignoreCase = true)
        ) {
            decoded
        } else null
    }

    fun tryDecodeBase64Url(value: String): String? {
        val cleaned = value.trim()
        if (cleaned.length < 8) return null
        return runCatching {
            val normalized = cleaned.replace('-', '+').replace('_', '/')
            val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
            val bytes = Base64.decode(padded, Base64.DEFAULT)
            val text = String(bytes, StandardCharsets.UTF_8).trim()
            if (text.startsWith("http://", ignoreCase = true) ||
                text.startsWith("https://", ignoreCase = true)
            ) text else null
        }.getOrNull()
    }

    fun isHiddenProxyUrl(rawUrl: String): Boolean {
        return evaluateUrl(rawUrl, extraBlockedDomains = emptySet(), depth = 0).let {
            it.isBlocked && it.category == BlockCategory.HIDDEN_PROXY
        }
    }

    fun evaluateUrl(
        rawUrl: String,
        extraBlockedDomains: Set<String> = emptySet(),
        depth: Int = 0,
        customAllowlist: Set<String>? = null,
        customBlocklist: Set<String>? = null
    ): SafetyCheckResult {
        if (depth > 3) return SafetyCheckResult(isBlocked = false)
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() ||
            trimmed.startsWith("about:", ignoreCase = true) ||
            trimmed.startsWith("sakeaura:", ignoreCase = true) ||
            trimmed.startsWith("file:", ignoreCase = true)
        ) {
            return SafetyCheckResult(isBlocked = false)
        }

        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
            ?: return SafetyCheckResult(isBlocked = false)
        val host = uri.host.orEmpty().lowercase(Locale.US).removeSuffix(".")
        val decoded = runCatching { Uri.decode(trimmed) }.getOrDefault(trimmed).lowercase(Locale.US)
        val scrubbedForSafeWords = SAFE_WORD_EXCLUSIONS.fold(decoded) { acc, safe -> acc.replace(safe, " ") }

        val effectiveAllowlist = customAllowlist ?: activeCustomAllowlist
        val effectiveBlocklist = customBlocklist ?: activeCustomBlocklist

        // 1. DNS-over-HTTPS evasion check (always enforced)
        if (DOH_ENDPOINTS.any { host == it || host.endsWith(".$it") } ||
            decoded.contains("/dns-query")
        ) {
            return SafetyCheckResult(true, BlockCategory.DOH_BYPASS, host.ifBlank { "/dns-query" })
        }

        // 2. Strict nudify / undress / explicit path & search query enforcement (always locked)
        if (STRICT_URL_AND_QUERY_REGEX.containsMatchIn(scrubbedForSafeWords)) {
            return SafetyCheckResult(true, BlockCategory.ADULT_CONTENT, host.ifBlank { "restricted-query" })
        }

        // 3. User-configured custom blocklist domains
        if (hostMatchesRule(host, effectiveBlocklist)) {
            return SafetyCheckResult(true, BlockCategory.CUSTOM_RULE, host.removePrefix("www."))
        }

        // 4. User-configured custom allowlist bypasses proxy/keyword false positives
        if (hostMatchesRule(host, effectiveAllowlist)) {
            return SafetyCheckResult(isBlocked = false)
        }

        // 5. Proxy path signatures & Ultraviolet XOR tokens
        if (PROXY_PATH_SIGNATURES.any { decoded.contains(it) } ||
            decoded.contains("hvtrs8:") || decoded.contains("hvtrs8/")
        ) {
            return SafetyCheckResult(true, BlockCategory.HIDDEN_PROXY, "Proxy service path")
        }

        // 6. Proxy host & bare-root / disposable TLD rules
        if (hostLooksLikeProxy(host)) {
            return SafetyCheckResult(true, BlockCategory.HIDDEN_PROXY, host)
        }

        // 7. Forwarding query params & Base64 / XOR unwrapped targets
        val query = uri.encodedQuery.orEmpty().lowercase(Locale.US)
        if (query.contains("__cpo=") || query.contains("cdurl=") || query.contains("proxy_url=")) {
            return SafetyCheckResult(true, BlockCategory.HIDDEN_PROXY, "Proxy forwarder parameter")
        }

        for (key in FORWARDING_QUERY_KEYS) {
            val param = runCatching { uri.getQueryParameter(key) }.getOrNull() ?: continue
            val unwrapped = decodeUltravioletXor(param)
                ?: tryDecodeBase64Url(param)
                ?: param.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            if (unwrapped != null) {
                val nested = evaluateUrl(
                    rawUrl = unwrapped,
                    extraBlockedDomains = extraBlockedDomains,
                    depth = depth + 1,
                    customAllowlist = effectiveAllowlist,
                    customBlocklist = effectiveBlocklist
                )
                if (nested.isBlocked) return nested
                if (key in listOf("u", "url", "cdurl", "proxy_url") &&
                    (param.startsWith("aHR0c") || param.startsWith("hvtrs"))
                ) {
                    return SafetyCheckResult(true, BlockCategory.HIDDEN_PROXY, "Encoded forward target")
                }
            }
        }

        // Check path segments for embedded XOR / Base64 URLs (e.g. /service/hvtrs8...)
        uri.pathSegments.forEach { seg ->
            val xorDecoded = decodeUltravioletXor(seg)
            if (xorDecoded != null) {
                return SafetyCheckResult(true, BlockCategory.HIDDEN_PROXY, "XOR service segment")
            }
            val b64Decoded = tryDecodeBase64Url(seg)
            if (b64Decoded != null) {
                val nested = evaluateUrl(
                    rawUrl = b64Decoded,
                    extraBlockedDomains = extraBlockedDomains,
                    depth = depth + 1,
                    customAllowlist = effectiveAllowlist,
                    customBlocklist = effectiveBlocklist
                )
                if (nested.isBlocked) return nested
            }
        }

        // 8. Companion / policy blocklist domains
        if (host.isNotBlank() && extraBlockedDomains.any { host == it || host.endsWith(".$it") }) {
            return SafetyCheckResult(true, BlockCategory.ADULT_CONTENT, host)
        }

        // 9. Adult, nudify & gambling host enforcement (Regular + Incognito identically)
        if (host.isNotBlank() && !isTrustedSearchEngine(host)) {
            val hostScrubbed = SAFE_WORD_EXCLUSIONS.fold(host) { acc, safe -> acc.replace(safe, " ") }
            val matchedAdult = ADULT_HOST_KEYWORDS.firstOrNull { kw ->
                hostScrubbed == "$kw.com" ||
                    hostScrubbed.contains(".$kw.") ||
                    hostScrubbed.startsWith("$kw.") ||
                    hostScrubbed.contains(kw)
            }
            if (matchedAdult != null) {
                return SafetyCheckResult(true, BlockCategory.ADULT_CONTENT, host)
            }
            val matchedGambling = GAMBLING_HOST_KEYWORDS.firstOrNull { kw ->
                host == kw || host.endsWith(".$kw") || host.contains(kw)
            }
            if (matchedGambling != null) {
                return SafetyCheckResult(true, BlockCategory.GAMBLING, host)
            }
        }

        return SafetyCheckResult(isBlocked = false)
    }

    private fun isTrustedSearchEngine(host: String): Boolean {
        return host == "google.com" || host.endsWith(".google.com") ||
            host == "duckduckgo.com" || host.endsWith(".duckduckgo.com") ||
            host == "search.brave.com" ||
            host == "bing.com" || host.endsWith(".bing.com")
    }
}
