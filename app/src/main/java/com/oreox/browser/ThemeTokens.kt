package com.oreox.browser

import android.content.Context
import android.graphics.Color
import android.provider.Settings
import android.view.animation.PathInterpolator

/**
 * Centralized iOS Safari theme tokens and motion curves for OreoX.
 */
object ThemeTokens {
    const val BG_BLACK = Color.BLACK

    // Safari start-page wallpaper glow
    val BLOB_BLUE = Color.parseColor("#1D4ED8")
    val BLOB_VIOLET = Color.parseColor("#6D28D9")
    val BLOB_CYAN = Color.parseColor("#0E7490")
    val BLOB_MAGENTA = Color.parseColor("#9D174D")
    val BLOB_INDIGO = Color.parseColor("#312E81")

    val TEXT_PRIMARY = Color.WHITE
    val TEXT_SECONDARY = Color.parseColor("#8E8E93")
    val TEXT_DISABLED = Color.parseColor("#636366")

    val ACCENT_BLUE = Color.parseColor("#0A84FF")
    val ACCENT_GREEN = Color.parseColor("#30D158")
    val ACCENT_SILVER = Color.parseColor("#C7CCD9")

    // Glass surface tokens
    val GLASS_BORDER_INNER = Color.argb(46, 255, 255, 255)   // ~18% white
    val GLASS_BORDER_TOP = Color.argb(112, 255, 255, 255)    // ~44% white
    val GLASS_BORDER_BOTTOM = Color.argb(20, 255, 255, 255)  // ~8% white
    val GLASS_FOCUS_RING = Color.argb(235, 10, 132, 255)

    // Animation durations & curves
    const val DURATION_STANDARD_MS = 380L
    const val DURATION_SPRING_MS = 420L
    const val DURATION_PRESS_MS = 120L
    const val TAB_STAGGER_MS = 45L
    const val PRESS_SCALE = 0.95f

    val STANDARD_EASE = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)
    val SPRING_EASE = PathInterpolator(0.34f, 1.4f, 0.64f, 1f)

    fun isReducedMotion(context: Context): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        return scale == 0f
    }
}
