package com.oreox.browser

import android.content.Context
import android.content.SharedPreferences

/**
 * Search engine selection for the Safari-style address field.
 */
enum class SearchEngine(val label: String, val queryTemplate: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s")
}

/**
 * Lightweight preferences for browser behaviour that is not privacy related.
 */
object BrowserPreferences {

    private const val PREFS_NAME = "oreox_browser_prefs"
    private const val KEY_SEARCH_ENGINE = "search_engine"

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun searchEngine(): SearchEngine {
        val stored = prefs?.getString(KEY_SEARCH_ENGINE, null)
        return SearchEngine.values().firstOrNull { it.name == stored } ?: SearchEngine.GOOGLE
    }

    fun setSearchEngine(engine: SearchEngine) {
        prefs?.edit()?.putString(KEY_SEARCH_ENGINE, engine.name)?.apply()
    }
}
