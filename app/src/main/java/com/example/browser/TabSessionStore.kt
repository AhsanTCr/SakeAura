package com.example.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedTabsSnapshot(
    val tabs: List<BrowserTab>,
    val activeTabId: String
)

/**
 * Lightweight persistence for normal (non-incognito) open tabs.
 * Deliberately skips heavy GeckoSession state blobs so cold start stays fast on low-RAM phones.
 */
object TabSessionStore {
    private const val PREFS_NAME = "sakeaura_tabs_state"
    private const val KEY_TABS_JSON = "tabs_json"
    private const val KEY_ACTIVE_TAB_ID = "active_tab_id"
    private const val MAX_SAVED_TABS = 12

    fun save(context: Context, tabs: List<BrowserTab>, activeTabId: String) {
        val normalTabs = tabs
            .filter { !it.isIncognito && !it.isAppMode }
            .takeLast(MAX_SAVED_TABS)
        val array = JSONArray()
        normalTabs.forEach { tab ->
            val obj = JSONObject().apply {
                put("id", tab.id)
                put("title", tab.title.take(120))
                put("url", tab.url.take(2048))
                put("isSpeedDial", tab.isSpeedDial)
                put("isDesktopMode", tab.isDesktopMode)
                put("isFastCacheActive", tab.isFastCacheActive)
                put("lastActiveAt", tab.lastActiveAt)
            }
            array.put(obj)
        }
        val persistedActiveId = normalTabs.firstOrNull { it.id == activeTabId }?.id
            ?: normalTabs.maxByOrNull { it.lastActiveAt }?.id
            ?: ""

        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TABS_JSON, array.toString())
            .putString(KEY_ACTIVE_TAB_ID, persistedActiveId)
            .apply()
    }

    fun restore(context: Context): SavedTabsSnapshot? {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY_TABS_JSON, null) ?: return null
        val savedActiveId = sp.getString(KEY_ACTIVE_TAB_ID, "").orEmpty()
        return runCatching {
            val array = JSONArray(raw)
            val restored = buildList {
                for (i in 0 until minOf(array.length(), MAX_SAVED_TABS)) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val url = obj.optString("url")
                    val isSpeedDial = obj.optBoolean("isSpeedDial", url.isBlank()) || url.isBlank()
                    val title = obj.optString("title").ifBlank { if (isSpeedDial) "Speed Dial" else url }
                    add(
                        BrowserTab(
                            id = id,
                            title = title,
                            url = if (isSpeedDial) "" else url,
                            isSpeedDial = isSpeedDial,
                            isIncognito = false,
                            isDesktopMode = obj.optBoolean("isDesktopMode", false),
                            isFastCacheActive = obj.optBoolean("isFastCacheActive", false),
                            lastActiveAt = obj.optLong("lastActiveAt", System.currentTimeMillis()),
                            // Keep restored tabs hibernated until selected for instant cold start.
                            isHibernated = !isSpeedDial
                        )
                    )
                }
            }
            if (restored.isEmpty()) return null
            val activeId = restored.firstOrNull { it.id == savedActiveId }?.id
                ?: restored.maxByOrNull { it.lastActiveAt }?.id
                ?: restored.first().id
            SavedTabsSnapshot(tabs = restored, activeTabId = activeId)
        }.getOrNull()
    }

    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}
