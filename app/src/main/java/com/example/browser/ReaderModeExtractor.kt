package com.example.browser

import android.net.Uri
import android.os.Build
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

enum class ReaderBlockKind {
    HEADING,
    PARAGRAPH,
    QUOTE,
    BULLET
}

data class ReaderBlock(
    val kind: ReaderBlockKind,
    val text: String
)

data class ReaderArticle(
    val url: String,
    val siteHost: String,
    val title: String,
    val readTimeMinutes: Int,
    val blocks: List<ReaderBlock>,
    val isFromOfflineCache: Boolean = false
)

sealed interface ReaderModeState {
    data object Idle : ReaderModeState
    data class Loading(val url: String, val titleHint: String) : ReaderModeState
    data class Ready(val article: ReaderArticle) : ReaderModeState
    data class Error(val url: String, val message: String) : ReaderModeState
}

object ReaderModeExtractor {

    private const val MAX_HTML_BYTES = 2 * 1024 * 1024
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val NOISE_TAGS_REGEX = Regex(
        """<(script|style|noscript|svg|iframe|canvas|nav|footer|header|aside|form|button|select|textarea|template)[^>]*>[\s\S]*?</\1>""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val COMMENT_REGEX = Regex("""<!--[\s\S]*?-->""")
    private val TITLE_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val H1_REGEX = Regex("""<h1[^>]*>([\s\S]*?)</h1>""", RegexOption.IGNORE_CASE)
    private val ARTICLE_REGEX = Regex("""<article[^>]*>([\s\S]*?)</article>""", RegexOption.IGNORE_CASE)
    private val MAIN_REGEX = Regex("""<main[^>]*>([\s\S]*?)</main>""", RegexOption.IGNORE_CASE)
    private val BODY_REGEX = Regex("""<body[^>]*>([\s\S]*?)</body>""", RegexOption.IGNORE_CASE)
    private val BLOCK_REGEX = Regex(
        """<(h[1-4]|p|li|blockquote)[^>]*>([\s\S]*?)</\1>""",
        RegexOption.IGNORE_CASE
    )
    private val STRIP_TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    suspend fun loadArticle(
        url: String,
        titleHint: String,
        localHtmlPath: String? = null
    ): Result<ReaderArticle> = withContext(Dispatchers.IO) {
        runCatching {
            val host = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull().orEmpty()
                .ifBlank { "Local Page" }

            var html: String? = null
            var fromCache = false

            if (!localHtmlPath.isNullOrBlank()) {
                val localFile = File(localHtmlPath)
                if (localFile.exists() && localFile.isFile) {
                    html = localFile.readText(Charsets.UTF_8).take(MAX_HTML_BYTES)
                    fromCache = true
                }
            }

            if (html == null && url.startsWith("file://", ignoreCase = true)) {
                val path = Uri.parse(url).path
                if (!path.isNullOrBlank()) {
                    val file = File(path)
                    if (file.exists() && file.isFile) {
                        html = file.readText(Charsets.UTF_8).take(MAX_HTML_BYTES)
                        fromCache = true
                    }
                }
            }

            if (html == null) {
                require(url.startsWith("http://", true) || url.startsWith("https://", true)) {
                    "Reader Mode works on web pages and saved offline articles."
                }
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .build()
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "Could not load article (HTTP ${response.code})." }
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    check(
                        contentType.isEmpty() ||
                            contentType.contains("html") ||
                            contentType.contains("text/plain")
                    ) {
                        "This page does not appear to be a readable article."
                    }
                    val body = response.body ?: error("Empty page response.")
                    val source = body.source()
                    source.request(MAX_HTML_BYTES.toLong())
                    val bytes = source.buffer.readByteArray(
                        minOf(source.buffer.size, MAX_HTML_BYTES.toLong())
                    )
                    html = String(bytes, Charsets.UTF_8)
                }
            }

            parseHtml(
                rawHtml = html.orEmpty(),
                url = url,
                siteHost = host,
                titleHint = titleHint,
                fromCache = fromCache
            )
        }
    }

    internal fun parseHtml(
        rawHtml: String,
        url: String,
        siteHost: String,
        titleHint: String,
        fromCache: Boolean = false
    ): ReaderArticle {
        val cleanedFull = rawHtml
            .replace(COMMENT_REGEX, " ")
            .replace(NOISE_TAGS_REGEX, " ")

        val extractedH1 = H1_REGEX.find(cleanedFull)?.groupValues?.get(1)?.let(::cleanText)
        val extractedTitle = TITLE_REGEX.find(cleanedFull)?.groupValues?.get(1)?.let(::cleanText)
        val finalTitle = sequenceOf(extractedH1, titleHint, extractedTitle)
            .map { it?.trim().orEmpty() }
            .firstOrNull { it.isNotBlank() && !it.equals("Speed Dial", ignoreCase = true) }
            ?: siteHost

        // Choose the richest semantic container to skip boilerplate menus and sidebars.
        val articleChunk = ARTICLE_REGEX.findAll(cleanedFull)
            .map { it.groupValues[1] }
            .maxByOrNull { it.length }
            ?.takeIf { it.length >= 260 }
        val mainChunk = MAIN_REGEX.find(cleanedFull)?.groupValues?.get(1)
            ?.takeIf { it.length >= 260 }
        val bodyChunk = BODY_REGEX.find(cleanedFull)?.groupValues?.get(1) ?: cleanedFull
        val targetChunk = articleChunk ?: mainChunk ?: bodyChunk

        val blocks = mutableListOf<ReaderBlock>()
        val seen = HashSet<String>()
        var wordCount = 0

        for (match in BLOCK_REGEX.findAll(targetChunk)) {
            val tag = match.groupValues[1].lowercase()
            val text = cleanText(match.groupValues[2])
            if (text.length < 2) continue
            if (tag == "h1" && text.equals(finalTitle, ignoreCase = true)) continue
            if ((tag == "p" || tag == "li") && text.length < 24) continue
            val norm = text.lowercase()
            if (!seen.add(norm)) continue

            val kind = when (tag) {
                "h1", "h2", "h3", "h4" -> ReaderBlockKind.HEADING
                "blockquote" -> ReaderBlockKind.QUOTE
                "li" -> ReaderBlockKind.BULLET
                else -> ReaderBlockKind.PARAGRAPH
            }
            blocks += ReaderBlock(kind, text)
            wordCount += text.split(' ').count { it.isNotBlank() }
            if (blocks.size >= 400) break
        }

        if (blocks.isEmpty()) {
            val fallback = cleanText(targetChunk)
            check(fallback.length >= 60) {
                "No readable article text found on this page."
            }
            fallback.chunked(700).take(40).forEach { chunk ->
                blocks += ReaderBlock(ReaderBlockKind.PARAGRAPH, chunk.trim())
            }
            wordCount = fallback.split(' ').count { it.isNotBlank() }
        }

        val minutes = max(1, (wordCount / 210f).roundToInt())
        return ReaderArticle(
            url = url,
            siteHost = siteHost,
            title = finalTitle,
            readTimeMinutes = minutes,
            blocks = blocks,
            isFromOfflineCache = fromCache
        )
    }

    private fun cleanText(fragment: String): String {
        val noTags = fragment
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), " ")
            .replace(STRIP_TAG_REGEX, " ")
        val decoded = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Html.fromHtml(noTags, Html.FROM_HTML_MODE_LEGACY).toString()
            } else {
                @Suppress("DEPRECATION")
                Html.fromHtml(noTags).toString()
            }
        }.getOrElse {
            noTags
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
        }
        return decoded.replace('\u00A0', ' ').replace(WHITESPACE_REGEX, " ").trim()
    }
}
