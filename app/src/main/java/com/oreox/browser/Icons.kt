package com.oreox.browser

import android.content.Context
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat

/**
 * Centralized SF-Symbols-style vector icon registry for OreoX.
 */
object Icons {

    enum class Name(@DrawableRes val resId: Int) {
        BACK(R.drawable.ic_sf_back),
        FORWARD(R.drawable.ic_sf_forward),
        LOCK(R.drawable.ic_sf_lock),
        TABS(R.drawable.ic_sf_tabs),
        PLUS(R.drawable.ic_sf_plus),
        CLOSE(R.drawable.ic_sf_close),
        SEARCH(R.drawable.ic_sf_search),
        COMPASS(R.drawable.ic_sf_compass),
        GLOBE(R.drawable.ic_sf_globe),
        SHIELD(R.drawable.ic_sf_shield),
        VPN(R.drawable.ic_vpn),
        AURORA(R.drawable.ic_sf_aurora),
        NOTES(R.drawable.ic_sf_notes),
        MAPS(R.drawable.ic_sf_maps),
        MUSIC(R.drawable.ic_sf_music),
        GAMES(R.drawable.ic_sf_games),
        MAIL(R.drawable.ic_sf_mail),
        VIDEO(R.drawable.ic_sf_video),
        SHOP(R.drawable.ic_sf_shop)
    }

    fun apply(imageView: ImageView, name: Name, color: Int = ThemeTokens.TEXT_PRIMARY) {
        imageView.setImageResource(name.resId)
        imageView.setColorFilter(color)
    }

    fun drawable(context: Context, name: Name): Drawable? =
        ContextCompat.getDrawable(context, name.resId)
}
