package com.example.data

import com.example.shield.ProxyAndSafetyDetector
import java.net.URI
import java.util.Locale

data class BundleProgressSnapshot(
    val stage: String,
    val percent: Int,
    val pagesDone: Int,
    val pagesTotal: Int,
    val assetsDone: Int,
    val totalBytes: Long
)

object OfflineCrawlerHelpers {

    private val ANCHOR_TAG_REGEX = Regex(
        """<a\b[^>]*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val PASSWORD_INPUT_REGEX = Regex(
        """<input\b[^>]*type\s*=\s*["']?password["']?[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val LOGIN_KEYWORD_REGEX = Regex(
        """\b(sign\s*in|log\s*in|login|signin|sign\s*into|enter\s+password|authenticate)\b""",
        RegexOption.IGNORE_CASE
    )
    private val TITLE_REGEX = Regex(
        """<title[^>]*>(.*?)</title>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val SKIP_PATH_KEYWORDS = listOf(
        "logout", "log-out", "log_out",
        "signout", "sign-out", "sign_out",
        "unsubscribe", "/delete", "delete-account", "remove-account"
    )

    private val LOGIN_PATH_MARKERS = listOf(
        "/login", "/signin", "/sign-in", "/log-in", "/log_in",
        "/users/sign_in", "/account/login", "/accounts/login",
        "/auth/login", "/auth/signin", "/sso/login", "/oauth/authorize"
    )

    private val BINARY_EXTENSIONS = setOf(
        "pdf", "zip", "rar", "7z", "tar", "gz", "bz2",
        "apk", "aab", "exe", "dmg", "msi", "deb", "iso",
        "mp3", "wav", "ogg", "m4a", "flac", "aac",
        "mp4", "mkv", "avi", "mov", "webm", "m3u8",
        "jpg", "jpeg", "png", "gif", "webp", "svg", "ico", "bmp", "avif",
        "woff", "woff2", "ttf", "otf", "eot",
        "css", "js", "mjs", "json", "xml", "csv", "txt"
    )

    fun canonicalCrawlKey(rawUrl: String): String {
        val withoutFragment = rawUrl.trim().substringBefore('#')
        val uri = runCatching { URI(withoutFragment) }.getOrNull() ?: return withoutFragment
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return withoutFragment
        val host = uri.host?.lowercase(Locale.US) ?: return withoutFragment
        val portPart = if (uri.port != -1 &&
            !((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443))
        ) {
            ":${uri.port}"
        } else {
            ""
        }
        val rawPath = uri.rawPath.orEmpty().ifEmpty { "/" }
        val normalizedPath = if (rawPath.length > 1 && rawPath.endsWith('/')) {
            rawPath.trimEnd('/')
        } else {
            rawPath
        }
        val query = uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { "?$it" }.orEmpty()
        return "$scheme://$host$portPart$normalizedPath$query"
    }

    fun originOf(rawUrl: String): String? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.US) ?: return null
        val portPart = if (uri.port != -1 &&
            !((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443))
        ) {
            ":${uri.port}"
        } else {
            ""
        }
        return "$scheme://$host$portPart"
    }

    fun resolveHttpUrl(baseUrl: String, relativeOrAbsolute: String): String? {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.isBlank() ||
            trimmed.startsWith("#") ||
            trimmed.startsWith("data:", true) ||
            trimmed.startsWith("javascript:", true) ||
            trimmed.startsWith("about:", true) ||
            trimmed.startsWith("mailto:", true) ||
            trimmed.startsWith("tel:", true) ||
            trimmed.startsWith("blob:", true)
        ) {
            return null
        }
        return runCatching {
            val resolved = URI(baseUrl).resolve(trimmed).toString()
            if (resolved.startsWith("http://", true) || resolved.startsWith("https://", true)) {
                resolved
            } else {
                null
            }
        }.getOrNull()
    }

    fun isSkipCrawlUrl(
        candidateUrl: String,
        rootOrigin: String,
        extraBlockedDomains: Set<String>
    ): Boolean {
        val candidateOrigin = originOf(candidateUrl) ?: return true
        if (!candidateOrigin.equals(rootOrigin, ignoreCase = true)) return true

        val uri = runCatching { URI(candidateUrl) }.getOrNull() ?: return true
        val path = uri.rawPath.orEmpty().lowercase(Locale.US)
        val fullLower = candidateUrl.substringBefore('#').lowercase(Locale.US)

        if (SKIP_PATH_KEYWORDS.any { path.contains(it) || fullLower.contains("action=logout") || fullLower.contains("action=signout") }) {
            return true
        }

        val lastSegment = path.substringAfterLast('/', "")
        val ext = lastSegment.substringAfterLast('.', "")
        if (ext.isNotEmpty() && ext != lastSegment && ext in BINARY_EXTENSIONS) {
            return true
        }

        if (ProxyAndSafetyDetector.evaluateUrl(candidateUrl, extraBlockedDomains).isBlocked) {
            return true
        }
        return false
    }

    private val LOGOUT_INDICATOR_REGEX = Regex(
        """\b(sign\s*out|log\s*out|logout|signout)\b""",
        RegexOption.IGNORE_CASE
    )

    fun isLikelyLoginPage(
        requestedUrl: String,
        finalUrl: String,
        html: String
    ): Boolean {
        val reqPath = runCatching { URI(requestedUrl).rawPath.orEmpty().lowercase(Locale.US) }.getOrDefault("")
        val finalPath = runCatching { URI(finalUrl).rawPath.orEmpty().lowercase(Locale.US) }.getOrDefault("")

        val reqWasLogin = LOGIN_PATH_MARKERS.any { reqPath.contains(it) }
        val finalIsLogin = LOGIN_PATH_MARKERS.any { finalPath.contains(it) }
        if (!reqWasLogin && finalIsLogin) {
            return true
        }

        // Only run form heuristic on non-huge pages so big logged-in dashboards with a password modal don't false-positive
        if (html.length < 180_000 && PASSWORD_INPUT_REGEX.containsMatchIn(html)) {
            val title = extractTitle(html).orEmpty()
            if (LOGIN_KEYWORD_REGEX.containsMatchIn(title)) {
                return true
            }
            if (html.length < 60_000 &&
                LOGIN_KEYWORD_REGEX.containsMatchIn(html) &&
                !LOGOUT_INDICATOR_REGEX.containsMatchIn(html)
            ) {
                return true
            }
        }
        return false
    }

    fun extractInternalLinks(
        html: String,
        pageBaseUrl: String,
        rootOrigin: String,
        extraBlockedDomains: Set<String>,
        maxLinks: Int = 60
    ): List<String> {
        val out = LinkedHashSet<String>()
        for (match in ANCHOR_TAG_REGEX.findAll(html)) {
            val tag = match.value
            val href = extractAttr(tag, "href") ?: continue
            if (href.startsWith("#")) continue
            val resolved = resolveHttpUrl(pageBaseUrl, href) ?: continue
            val clean = resolved.substringBefore('#')
            if (isSkipCrawlUrl(clean, rootOrigin, extraBlockedDomains)) continue
            val canonical = canonicalCrawlKey(clean)
            if (out.add(canonical) && out.size >= maxLinks) break
        }
        return out.toList()
    }

    fun relativePathBetween(fromPageRelPath: String, toRelPath: String): String {
        val fromParts = fromPageRelPath.split('/').dropLast(1).filter { it.isNotEmpty() }
        val toParts = toRelPath.split('/').filter { it.isNotEmpty() }
        var common = 0
        while (common < fromParts.size && common < toParts.size && fromParts[common] == toParts[common]) {
            common++
        }
        val upSteps = List(fromParts.size - common) { ".." }
        val downSteps = toParts.drop(common)
        val combined = upSteps + downSteps
        return if (combined.isEmpty()) toRelPath.substringAfterLast('/') else combined.joinToString("/")
    }

    fun rewriteInternalLinksToLocal(
        html: String,
        pageBaseUrl: String,
        fromPageRelPath: String,
        canonicalToLocalRelPath: Map<String, String>
    ): String {
        if (canonicalToLocalRelPath.isEmpty()) return html
        return ANCHOR_TAG_REGEX.replace(html) { match ->
            val tag = match.value
            val href = extractAttr(tag, "href") ?: return@replace tag
            if (href.startsWith("#") ||
                href.startsWith("mailto:", true) ||
                href.startsWith("tel:", true) ||
                href.startsWith("javascript:", true)
            ) {
                return@replace tag
            }
            val resolved = resolveHttpUrl(pageBaseUrl, href) ?: return@replace tag
            val fragment = resolved.substringAfter('#', "")
            val canonical = canonicalCrawlKey(resolved.substringBefore('#'))
            val targetRelPath = canonicalToLocalRelPath[canonical] ?: return@replace tag
            val relativeHref = relativePathBetween(fromPageRelPath, targetRelPath) +
                if (fragment.isNotEmpty()) "#$fragment" else ""
            replaceAttr(tag, "href", relativeHref)
        }
    }

    fun extractAttr(tag: String, attrName: String): String? {
        val regex = Regex(
            """\b${Regex.escape(attrName)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
            RegexOption.IGNORE_CASE
        )
        val match = regex.find(tag) ?: return null
        return match.groupValues[1].ifEmpty {
            match.groupValues[2].ifEmpty { match.groupValues[3] }
        }.trim().takeIf { it.isNotEmpty() }
    }

    fun replaceAttr(tag: String, attrName: String, newValue: String): String {
        val regex = Regex(
            """\b(${Regex.escape(attrName)})\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""",
            RegexOption.IGNORE_CASE
        )
        val match = regex.find(tag) ?: return tag
        val replacement = "${match.groupValues[1]}=\"$newValue\""
        return tag.substring(0, match.range.first) + replacement + tag.substring(match.range.last + 1)
    }

    fun extractTitle(html: String): String? {
        val match = TITLE_REGEX.find(html) ?: return null
        return match.groupValues[1]
            .replace(Regex("\\s+"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    fun extensionForMimeOrUrl(mime: String, url: String, fallback: String): String {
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

    fun formatPageLabel(originalUrl: String, relPath: String): String {
        if (relPath == "index.html") return "Start page"
        val uri = runCatching { URI(originalUrl) }.getOrNull()
        val path = uri?.path.orEmpty().trim('/')
        val query = uri?.query?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
        return if (path.isNotBlank()) {
            "/$path$query".take(72)
        } else {
            uri?.host ?: originalUrl.take(72)
        }
    }

    fun isLikelyUrlText(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.contains('\n') || trimmed.contains(' ')) return false
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return true
        }
        val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
        val dotIdx = hostPart.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx >= hostPart.length - 1) return false
        val tld = hostPart.substring(dotIdx + 1)
        return tld.length in 2..10 && tld.all { it.isLetter() }
    }
}
