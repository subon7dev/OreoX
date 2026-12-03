package com.oreox.browser

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe preferences and statistics store for OreoX Privacy & Protection.
 */
object BlockingPreferences {

    private const val PREFS_NAME = "oreox_privacy_prefs"
    private const val KEY_AD_BLOCKER = "ad_blocker_enabled"
    private const val KEY_POPUP_BLOCKER = "popup_blocker_enabled"
    private const val KEY_COSMETIC_FILTER = "cosmetic_filter_enabled"
    private const val KEY_TOTAL_ADS = "total_ads_blocked"
    private const val KEY_TOTAL_TRACKERS = "total_trackers_blocked"
    private const val KEY_TOTAL_POPUPS = "total_popups_blocked"

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    var adBlockerEnabled: Boolean = true
        private set

    @Volatile
    var popupBlockerEnabled: Boolean = true
        private set

    @Volatile
    var cosmeticFilteringEnabled: Boolean = true
        private set

    val sessionAds = AtomicLong(0L)
    val sessionTrackers = AtomicLong(0L)
    val sessionPopups = AtomicLong(0L)

    val totalAds = AtomicLong(0L)
    val totalTrackers = AtomicLong(0L)
    val totalPopups = AtomicLong(0L)

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            adBlockerEnabled = sp.getBoolean(KEY_AD_BLOCKER, true)
            popupBlockerEnabled = sp.getBoolean(KEY_POPUP_BLOCKER, true)
            cosmeticFilteringEnabled = sp.getBoolean(KEY_COSMETIC_FILTER, true)
            totalAds.set(sp.getLong(KEY_TOTAL_ADS, 0L))
            totalTrackers.set(sp.getLong(KEY_TOTAL_TRACKERS, 0L))
            totalPopups.set(sp.getLong(KEY_TOTAL_POPUPS, 0L))
        }
    }

    fun setAdBlocker(enabled: Boolean) {
        adBlockerEnabled = enabled
        prefs?.edit()?.putBoolean(KEY_AD_BLOCKER, enabled)?.apply()
    }

    fun setPopupBlocker(enabled: Boolean) {
        popupBlockerEnabled = enabled
        prefs?.edit()?.putBoolean(KEY_POPUP_BLOCKER, enabled)?.apply()
    }

    fun setCosmeticFiltering(enabled: Boolean) {
        cosmeticFilteringEnabled = enabled
        prefs?.edit()?.putBoolean(KEY_COSMETIC_FILTER, enabled)?.apply()
    }

    fun recordAdBlocked(): Long {
        sessionAds.incrementAndGet()
        val total = totalAds.incrementAndGet()
        prefs?.edit()?.putLong(KEY_TOTAL_ADS, total)?.apply()
        return total
    }

    fun recordTrackerBlocked(): Long {
        sessionTrackers.incrementAndGet()
        val total = totalTrackers.incrementAndGet()
        prefs?.edit()?.putLong(KEY_TOTAL_TRACKERS, total)?.apply()
        return total
    }

    fun recordPopupBlocked(): Long {
        sessionPopups.incrementAndGet()
        val total = totalPopups.incrementAndGet()
        prefs?.edit()?.putLong(KEY_TOTAL_POPUPS, total)?.apply()
        return total
    }

    fun getTotalBlockedAll(): Long =
        totalAds.get() + totalTrackers.get() + totalPopups.get()

    fun getSessionBlockedAll(): Long =
        sessionAds.get() + sessionTrackers.get() + sessionPopups.get()

    fun resetStats() {
        sessionAds.set(0L)
        sessionTrackers.set(0L)
        sessionPopups.set(0L)
        totalAds.set(0L)
        totalTrackers.set(0L)
        totalPopups.set(0L)
        prefs?.edit()
            ?.putLong(KEY_TOTAL_ADS, 0L)
            ?.putLong(KEY_TOTAL_TRACKERS, 0L)
            ?.putLong(KEY_TOTAL_POPUPS, 0L)
            ?.apply()
    }
}
