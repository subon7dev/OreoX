package com.oreox.browser

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.DrawableRes

/**
 * Favorites shown on the Safari-style start page.
 *
 * Built-in favorites ship with real favicons. Pages added from the share sheet
 * are stored locally and rendered with a coloured letter tile.
 */
object BookmarkStore {

    data class Bookmark(
        val title: String,
        val url: String,
        @DrawableRes val iconRes: Int = 0
    ) {
        val letter: String
            get() = title.trim().take(1).uppercase().ifBlank { "•" }
    }

    private val defaults = listOf(
        Bookmark("Google", "https://www.google.com", R.drawable.fav_google),
        Bookmark("YouTube", "https://www.youtube.com", R.drawable.fav_youtube),
        Bookmark("Wikipedia", "https://www.wikipedia.org", R.drawable.fav_wikipedia),
        Bookmark("GitHub", "https://github.com", R.drawable.fav_github),
        Bookmark("Reddit", "https://www.reddit.com", R.drawable.fav_reddit),
        Bookmark("Amazon", "https://www.amazon.com", R.drawable.fav_amazon),
        Bookmark("X", "https://x.com", R.drawable.fav_x),
        Bookmark("Apple", "https://www.apple.com", R.drawable.fav_apple)
    )

    private val custom = mutableListOf<Bookmark>()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext
            .getSharedPreferences("oreox_favorites", Context.MODE_PRIVATE)
        prefs = sp
        custom.clear()
        sp.getString("custom", "").orEmpty()
            .lineSequence()
            .filter { it.contains('|') }
            .forEach { line ->
                val title = line.substringBefore('|')
                val url = line.substringAfter('|')
                if (url.isNotBlank()) custom.add(Bookmark(title.ifBlank { url }, url))
            }
    }

    fun all(): List<Bookmark> = defaults + custom

    fun isCustom(url: String): Boolean = custom.any { it.url == url }

    /** Returns true when a new favorite was added. */
    fun add(title: String, url: String): Boolean {
        if (url.isBlank()) return false
        if (all().any { it.url == url }) return false
        custom.add(0, Bookmark(title.ifBlank { url }, url))
        persist()
        return true
    }

    fun remove(url: String) {
        if (custom.removeAll { it.url == url }) persist()
    }

    private fun persist() {
        val encoded = custom.joinToString("\n") {
            "${it.title.replace('|', ' ')}|${it.url}"
        }
        prefs?.edit()?.putString("custom", encoded)?.apply()
    }
}
