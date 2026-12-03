package com.oreox.browser

import android.content.Context
import android.graphics.Color
import android.provider.Settings
import android.view.animation.PathInterpolator

/**
 * Centralized Liquid Glass theme tokens and motion curves for OreoX.
 */
object ThemeTokens {
    const val BG_BLACK = Color.BLACK
    val BLOB_SLATE_1 = Color.parseColor("#59607A")
    val BLOB_SLATE_2 = Color.parseColor("#2C2F3D")
    val BLOB_SILVER = Color.parseColor("#9097AD")

    val TEXT_PRIMARY = Color.parseColor("#F4F4F6")
    val TEXT_SECONDARY = Color.argb(153, 244, 244, 246) // 60% opacity
    val TEXT_DISABLED = Color.argb(102, 244, 244, 246)  // 40% opacity

    val ACCENT_GREEN = Color.parseColor("#22C55E")
    val ACCENT_SILVER = Color.parseColor("#C7CCD9")

    // Glass surface tokens
    val GLASS_BORDER_INNER = Color.argb(46, 255, 255, 255)   // ~18% white
    val GLASS_BORDER_TOP = Color.argb(153, 255, 255, 255)    // ~60% white
    val GLASS_BORDER_BOTTOM = Color.argb(26, 255, 255, 255)  // ~10% white
    val GLASS_FOCUS_RING = Color.argb(230, 255, 255, 255)

    // Animation durations & curves
    const val DURATION_STANDARD_MS = 480L
    const val DURATION_SPRING_MS = 520L
    const val DURATION_PRESS_MS = 140L
    const val TAB_STAGGER_MS = 55L
    const val PRESS_SCALE = 0.92f

    val STANDARD_EASE = PathInterpolator(0.2f, 0.8f, 0.2f, 1f)
    val SPRING_EASE = PathInterpolator(0.34f, 1.56f, 0.64f, 1f)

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
