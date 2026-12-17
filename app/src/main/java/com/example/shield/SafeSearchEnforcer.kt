package com.example.shield

import android.net.Uri
import java.util.Locale

enum class SearchEngine(val displayName: String, val baseSearchUrl: String) {
    GOOGLE("Google SafeSearch", "https://www.google.com/search"),
    DUCKDUCKGO("DuckDuckGo Strict", "https://duckduckgo.com/"),
    BRAVE("Brave Safe", "https://search.brave.com/search")
}

object SafeSearchEnforcer {

    fun buildOmniboxDestination(rawInput: String, engine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return "about:blank"

        // If user entered a direct URL or host
        val looksLikeUrl = !trimmed.contains(' ') && (
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.contains('.')
            )

        val candidate = if (looksLikeUrl) {
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
        } else {
            val encodedQuery = Uri.encode(trimmed)
            when (engine) {
                SearchEngine.GOOGLE -> "https://www.google.com/search?q=$encodedQuery&safe=active"
                SearchEngine.DUCKDUCKGO -> "https://duckduckgo.com/?q=$encodedQuery&kp=1"
                SearchEngine.BRAVE -> "https://search.brave.com/search?q=$encodedQuery&safesearch=strict"
            }
        }

        return enforceSafeSearchOnUrl(candidate)
    }

    fun enforceSafeSearchOnUrl(rawUrl: String): String {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return rawUrl
        val host = uri.host?.lowercase(Locale.US) ?: return rawUrl

        return when {
            host == "google.com" || host.endsWith(".google.com") || host.contains(".google.") -> {
                val path = uri.path.orEmpty()
                if (path.startsWith("/search") || uri.getQueryParameter("q") != null) {
                    upsertQueryParam(uri, "safe", "active")
                } else rawUrl
            }
            host == "duckduckgo.com" || host.endsWith(".duckduckgo.com") -> {
                if (uri.getQueryParameter("q") != null) {
                    upsertQueryParam(uri, "kp", "1")
                } else rawUrl
            }
            host == "search.brave.com" -> {
                if (uri.getQueryParameter("q") != null) {
                    upsertQueryParam(uri, "safesearch", "strict")
                } else rawUrl
            }
            host == "bing.com" || host.endsWith(".bing.com") -> {
                if (uri.path.orEmpty().startsWith("/search") || uri.getQueryParameter("q") != null) {
                    upsertQueryParam(uri, "adlt", "strict")
                } else rawUrl
            }
            else -> rawUrl
        }
    }

    private fun upsertQueryParam(uri: Uri, key: String, value: String): String {
        if (uri.getQueryParameter(key) == value) return uri.toString()
        val builder = uri.buildUpon().clearQuery()
        uri.queryParameterNames.forEach { name ->
            if (name != key) {
                uri.getQueryParameters(name).forEach { v ->
                    builder.appendQueryParameter(name, v)
                }
            }
        }
        builder.appendQueryParameter(key, value)
        return builder.build().toString()
    }
}
