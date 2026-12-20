package com.example.data

import java.util.Calendar
import java.util.Locale

enum class TabsFilter(val label: String) {
    ALL("All"),
    NORMAL("Normal"),
    INCOGNITO("Incognito")
}

enum class HistoryDateBucket(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    OLDER("Older")
}

data class ImportedBookmark(
    val title: String,
    val url: String
)

object HistoryGroupingHelper {
    fun groupHistoryByDate(
        items: List<HistoryEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<Pair<HistoryDateBucket, List<HistoryEntity>>> {
        if (items.isEmpty()) return emptyList()
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfToday = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val startOfYesterday = cal.timeInMillis

        val today = ArrayList<HistoryEntity>()
        val yesterday = ArrayList<HistoryEntity>()
        val older = ArrayList<HistoryEntity>()

        for (item in items) {
            when {
                item.visitedAt >= startOfToday -> today.add(item)
                item.visitedAt >= startOfYesterday -> yesterday.add(item)
                else -> older.add(item)
            }
        }

        return buildList {
            if (today.isNotEmpty()) add(HistoryDateBucket.TODAY to today)
            if (yesterday.isNotEmpty()) add(HistoryDateBucket.YESTERDAY to yesterday)
            if (older.isNotEmpty()) add(HistoryDateBucket.OLDER to older)
        }
    }
}

object BookmarksHtmlCodec {

    private val ANCHOR_REGEX = Regex(
        """<A\b[^>]*HREF\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))[^>]*>(.*?)</A>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val HTML_TAG_REGEX = Regex("<[^>]+>")

    fun exportToNetscapeHtml(bookmarks: List<BookmarkEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        sb.appendLine("<!-- This is an automatically generated SakeAura bookmarks backup. -->")
        sb.appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        sb.appendLine("<TITLE>SakeAura Bookmarks</TITLE>")
        sb.appendLine("<H1>SakeAura Bookmarks</H1>")
        sb.appendLine("<DL><p>")
        for (b in bookmarks) {
            val safeUrl = escapeHtml(b.url.trim())
            val safeTitle = escapeHtml(b.title.ifBlank { b.url }.trim())
            val addDateSec = (b.createdAt / 1000L).coerceAtLeast(0L)
            sb.appendLine("    <DT><A HREF=\"$safeUrl\" ADD_DATE=\"$addDateSec\">$safeTitle</A>")
        }
        sb.appendLine("</DL><p>")
        return sb.toString()
    }

    fun parseNetscapeHtml(html: String, maxCount: Int = 500): List<ImportedBookmark> {
        if (html.isBlank()) return emptyList()
        val seenUrls = LinkedHashSet<String>()
        val results = ArrayList<ImportedBookmark>()
        for (match in ANCHOR_REGEX.findAll(html)) {
            val rawHref = match.groupValues[1].ifEmpty {
                match.groupValues[2].ifEmpty { match.groupValues[3] }
            }
            val url = unescapeHtml(rawHref).trim()
            val lower = url.lowercase(Locale.US)
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) continue
            if (!seenUrls.add(url)) continue

            val rawTitle = match.groupValues[4].replace(HTML_TAG_REGEX, "")
            val title = unescapeHtml(rawTitle).replace(Regex("\\s+"), " ").trim()
                .ifBlank { url }
                .take(80)
            results.add(ImportedBookmark(title = title, url = url))
            if (results.size >= maxCount) break
        }
        return results
    }

    fun escapeHtml(text: String): String {
        return buildString(text.length + 8) {
            for (ch in text) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }
    }

    fun unescapeHtml(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
    }
}
