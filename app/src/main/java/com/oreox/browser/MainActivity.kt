package com.oreox.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.Formatter
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.oreox.browser.databinding.ActivityMainBinding
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class MainActivity : AppCompatActivity() {

    data class BrowserTab(
        val id: String = UUID.randomUUID().toString(),
        val webView: WebView,
        var currentUrl: String = "",
        var title: String = "Start Page",
        var isDesktopMode: Boolean = false
    )

    private lateinit var binding: ActivityMainBinding
    private val tabs = mutableListOf<BrowserTab>()
    private var activeTabIndex = 0
    private var isEditingAddress = false
    private var isTabSwitcherOpen = false
    private var isSettingsOpen = false
    private var isDownloadsOpen = false
    private var isBottomBarHidden = false
    private var scrollDirectionAccum = 0
    private var lastPageScrollY = 0
    private var lastBridgeReportAt = 0L
    private var isImeVisible = false
    private var webTouchStartY = 0f
    private var webTouchStartX = 0f
    private var webTouchLastY = 0f
    private var webTouchStartAt = 0L
    private var webTouchMoved = false
    private var webScrollAccum = 0f
    private var isWebInputFocused = false
    private lateinit var defaultUserAgent: String

    private data class PendingDownload(
        val url: String,
        val userAgent: String?,
        val contentDisposition: String?,
        val mimeType: String?,
        val referer: String?,
        val sourceWebView: WebView? = null
    )

    private data class BlobTarget(
        val file: File,
        var mime: String?,
        val suggestedName: String?,
        val sourceUrl: String?,
        var bytes: Long = 0
    )

    private var pendingDownload: PendingDownload? = null
    private val blobTargets = ConcurrentHashMap<String, BlobTarget>()

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingDownload
        pendingDownload = null
        if (granted && pending != null) {
            enqueueDownload(pending)
        } else {
            Toast.makeText(this, "Storage permission needed to save downloads", Toast.LENGTH_SHORT).show()
        }
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpnService()
        } else {
            Toast.makeText(this, "VPN permission denied", Toast.LENGTH_SHORT).show()
            updateStatusSummaries()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        BlockingPreferences.init(this)
        BrowserPreferences.init(this)
        BookmarkStore.init(this)
        DownloadStore.init(this)
        cleanupStaleBlobDownloads()
        defaultUserAgent = WebSettings.getDefaultUserAgent(this)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        configureGlassSurfaces()
        applyPremiumFinishes()
        populateFavoritesGrid()
        setupControls()
        setupSettings()
        setupDownloads()
        setupBackHandler()

        createNewTab(intent?.dataString ?: "")
        updateStatusSummaries()
        binding.rootContainer.post { animateStartPageEntrance() }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun cleanupStaleBlobDownloads() {
        val dir = File(cacheDir, "blob-downloads")
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) file.delete()
        }
    }

    private fun applyEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottom = if (ime.bottom > 0) ime.bottom else systemBars.bottom

            binding.startPageScroll.setPadding(
                dp(20),
                systemBars.top + dp(24),
                dp(20),
                systemBars.bottom + dp(104)
            )
            binding.webViewContainer.setPadding(
                0,
                systemBars.top,
                0,
                0
            )
            binding.floatingBottomBar.updateLayoutParams<MarginLayoutParams> {
                bottomMargin = bottom + dp(8)
            }
            binding.suggestionsPanel.updateLayoutParams<MarginLayoutParams> {
                bottomMargin = bottom + dp(72)
            }
            binding.tabSwitcherBar.updateLayoutParams<MarginLayoutParams> {
                bottomMargin = systemBars.bottom + dp(8)
            }
            binding.tabSwitcherOverlay.setPadding(0, systemBars.top, 0, 0)
            binding.settingsNavBar.updateLayoutParams<ViewGroup.LayoutParams> {
                height = systemBars.top + dp(56)
            }
            binding.settingsNavBar.setPadding(0, systemBars.top, 0, 0)
            binding.settingsScroll.setPadding(
                0,
                0,
                0,
                systemBars.bottom + dp(40)
            )
            val imeVisible = ime.bottom > 0
            if (imeVisible != isImeVisible) {
                isImeVisible = imeVisible
                if (imeVisible) {
                    // When someone is typing into the page (Flow, chat boxes,
                    // search fields) the toolbar would cover the send button, so
                    // it stays away until the keyboard closes.
                    if (isEditingAddress) showBottomBar()
                    else hideBottomBar()
                } else if (!isWebInputFocused) {
                    showBottomBar()
                }
            }
            binding.downloadsTopBar.setPadding(
                dp(20),
                systemBars.top + dp(10),
                dp(20),
                0
            )
            binding.downloadsScroll.setPadding(
                0,
                dp(4),
                0,
                systemBars.bottom + dp(28)
            )
            insets
        }
    }

    private fun configureGlassSurfaces() {
        binding.floatingBottomBar.apply {
            cornerRadiusDp = 28f
            frostedDarkBase = true
            pressable = false
        }
        binding.tabSwitcherBar.apply {
            cornerRadiusDp = 28f
            frostedDarkBase = true
            pressable = false
        }
        binding.suggestionsPanel.apply {
            cornerRadiusDp = 18f
            frostedDarkBase = true
            pressable = false
        }
        binding.startSearchPill.apply {
            isPill = true
            frostedDarkBase = false
            pressable = true
            cornerRadiusDp = 23f
        }
    }

    private fun applyPremiumFinishes() {
        decorateRowIcon(binding.cardPrivacyReport, R.drawable.bg_icon_tile_green)
        decorateRowIcon(binding.cardVpnShield, R.drawable.bg_icon_tile_blue)
        attachIosPressFeedback(
            binding.btnStartSettings,
            binding.btnBack,
            binding.btnForward,
            binding.btnReload,
            binding.btnShare,
            binding.btnTabs,
            binding.tvAa,
            binding.btnSettingsDone,
            binding.btnDownloadsClose,
            binding.btnDownloadsSearch,
            binding.btnDownloadsSettings,
            binding.btnNewTab,
            binding.btnDoneTabs
        )

        // iOS Settings style: every row glyph sits on a coloured glass tile.
        val palette = intArrayOf(
            R.drawable.bg_icon_tile_blue,
            R.drawable.bg_icon_tile_indigo,
            R.drawable.bg_icon_tile_green,
            R.drawable.bg_icon_tile_teal,
            R.drawable.bg_icon_tile_orange,
            R.drawable.bg_icon_tile_purple,
            R.drawable.bg_icon_tile_blue,
            R.drawable.bg_icon_tile_gray,
            R.drawable.bg_icon_tile_gray
        )
        var paletteIndex = 0

        fun applyIcon(icon: ImageView, tileRes: Int) {
            icon.layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            icon.setPadding(dp(7), dp(7), dp(7), dp(7))
            icon.setBackgroundResource(tileRes)
            icon.imageTintList = ColorStateList.valueOf(ThemeTokens.TEXT_PRIMARY)
        }

        fun walk(parent: ViewGroup) {
            for (index in 0 until parent.childCount) {
                val child = parent.getChildAt(index)
                if (child is LinearLayout && child.orientation == LinearLayout.HORIZONTAL) {
                    if (child.isClickable) {
                        attachIosPressFeedback(child, scale = 0.985f)
                    }
                    val icon = child.getChildAt(0) as? ImageView
                    if (icon != null &&
                        icon.layoutParams.width in dp(18)..dp(24) &&
                        icon.background == null
                    ) {
                        applyIcon(icon, palette[paletteIndex % palette.size])
                        paletteIndex++
                    }
                }
                if (child is ViewGroup) walk(child)
            }
        }

        walk(binding.settingsScroll)
    }

    private fun decorateRowIcon(row: LinearLayout, tileRes: Int) {
        val icon = row.getChildAt(0) as? ImageView ?: return
        icon.layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
        icon.setPadding(dp(7), dp(7), dp(7), dp(7))
        icon.setBackgroundResource(tileRes)
        icon.imageTintList = ColorStateList.valueOf(ThemeTokens.TEXT_PRIMARY)
    }

    /** iOS-style squish on touch: quick press-in, springy release. */
    private fun attachIosPressFeedback(vararg views: View, scale: Float = 0.93f) {
        if (ThemeTokens.isReducedMotion(this)) return
        for (view in views) {
            view.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> v.animate()
                        .scaleX(scale)
                        .scaleY(scale)
                        .setDuration(ThemeTokens.DURATION_PRESS_MS)
                        .setInterpolator(ThemeTokens.STANDARD_EASE)
                        .start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(340L)
                        .setInterpolator(ThemeTokens.SPRING_EASE)
                        .start()
                }
                false
            }
        }
    }

    private fun animateStartPageEntrance() {
        if (ThemeTokens.isReducedMotion(this)) return
        if (binding.startPageScroll.visibility != View.VISIBLE) return
        val targets = listOf(
            binding.startSearchPill to 0L,
            binding.favoritesGrid to 55L,
            binding.cardPrivacyReport to 115L,
            binding.cardVpnShield to 160L
        )
        for ((view, delay) in targets) {
            view.animate().cancel()
            view.alpha = 0f
            view.translationY = dp(18).toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(ThemeTokens.DURATION_SPRING_MS)
                .setInterpolator(ThemeTokens.SPRING_EASE)
                .start()
        }
    }

    private fun populateFavoritesGrid() {
        binding.favoritesGrid.removeAllViews()

        BookmarkStore.all().forEachIndexed { index, bookmark ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(12))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
            }

            val tile = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
                isClickable = true
                isFocusable = true
                foreground = selectableItemBackground()
            }

            if (bookmark.iconRes != 0) {
                tile.background = ContextCompat.getDrawable(this, R.drawable.bg_ios_fav_tile)
                tile.addView(ImageView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageResource(bookmark.iconRes)
                })
            } else {
                val base = letterColor(bookmark.url)
                tile.background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(lighten(base, 0.28f), base)
                ).apply {
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), 0x40FFFFFF)
                }
                tile.addView(TextView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                    text = bookmark.letter
                    setTextColor(android.graphics.Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                })
            }

            val label = TextView(this).apply {
                text = bookmark.title
                setTextColor(ThemeTokens.TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(2), dp(7), dp(2), 0)
            }

            tile.setOnClickListener {
                navigateCurrentTab(bookmark.url, isForwardNav = true)
            }
            tile.setOnLongClickListener {
                if (BookmarkStore.isCustom(bookmark.url)) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Remove Favorite")
                        .setMessage("Remove ${bookmark.title} from Favorites?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Remove") { _, _ ->
                            BookmarkStore.remove(bookmark.url)
                            populateFavoritesGrid()
                        }
                        .show()
                } else {
                    Toast.makeText(
                        this,
                        "Built-in favorites can't be removed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                true
            }

            cell.addView(tile)
            cell.addView(label)
            binding.favoritesGrid.addView(cell)

            if (!ThemeTokens.isReducedMotion(this)) {
                cell.alpha = 0f
                cell.translationY = dp(14).toFloat()
                cell.scaleX = 0.92f
                cell.scaleY = 0.92f
                cell.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(index * 32L)
                    .setDuration(ThemeTokens.DURATION_SPRING_MS)
                    .setInterpolator(ThemeTokens.SPRING_EASE)
                    .start()
            }
        }
    }

    private fun lighten(color: Int, amount: Float): Int {
        fun blend(channel: Int) = (channel + (255 - channel) * amount).toInt().coerceIn(0, 255)
        return android.graphics.Color.rgb(
            blend(android.graphics.Color.red(color)),
            blend(android.graphics.Color.green(color)),
            blend(android.graphics.Color.blue(color))
        )
    }

    private fun letterColor(url: String): Int {
        val palette = intArrayOf(
            0xFF0A84FF.toInt(), // blue
            0xFF5E5CE6.toInt(), // indigo
            0xFFBF5AF2.toInt(), // purple
            0xFFFF375F.toInt(), // pink
            0xFFFF9F0A.toInt(), // orange
            0xFF30D158.toInt(), // green
            0xFF64D2FF.toInt(), // teal
            0xFFFF453A.toInt()  // red
        )
        var hash = 0
        for (ch in url) hash = (hash * 31 + ch.code) and 0x7fffffff
        return palette[hash % palette.size]
    }

    private fun setupControls() {
        binding.btnStartSettings.setOnClickListener { openSettings() }
        binding.startSearchPill.setOnClickListener { enterAddressEditMode() }
        binding.cardPrivacyReport.setOnClickListener { openSettings(scrollToPrivacy = true) }
        binding.cardVpnShield.setOnClickListener { openVpnSheet() }

        binding.btnBack.setOnClickListener {
            val tab = currentTab() ?: return@setOnClickListener
            if (tab.webView.canGoBack()) {
                animatePageTransition(forward = false)
                tab.webView.goBack()
            } else if (tab.currentUrl.isNotEmpty()) {
                animatePageTransition(forward = false)
                showStartPageForCurrentTab()
            }
        }

        binding.btnForward.setOnClickListener {
            val tab = currentTab() ?: return@setOnClickListener
            if (tab.webView.canGoForward()) {
                animatePageTransition(forward = true)
                tab.webView.goForward()
            }
        }

        binding.addressPillGlass.setOnClickListener {
            if (!isEditingAddress) enterAddressEditMode()
        }
        binding.tvAa.setOnClickListener { openPageMenu() }
        binding.btnReload.setOnClickListener {
            val tab = currentTab() ?: return@setOnClickListener
            if (tab.currentUrl.isNotBlank()) tab.webView.reload()
        }

        binding.editBackdropScrim.setOnClickListener {
            if (isEditingAddress) exitAddressEditMode()
        }
        binding.btnCancelAddress.setOnClickListener { exitAddressEditMode() }
        binding.btnClearAddress.setOnClickListener {
            if (binding.etAddressEdit.text.isNotEmpty()) {
                binding.etAddressEdit.setText("")
            } else {
                exitAddressEditMode()
            }
        }

        binding.etAddressEdit.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                val query = binding.etAddressEdit.text.toString()
                exitAddressEditMode()
                if (query.isNotBlank()) {
                    navigateCurrentTab(resolveUrlOrSearch(query), isForwardNav = true)
                }
                true
            } else {
                false
            }
        }

        binding.etAddressEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (isEditingAddress) updateSuggestions(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnTabs.setOnClickListener { openTabSwitcher() }
        binding.btnDoneTabs.setOnClickListener { closeTabSwitcher() }
        binding.btnNewTab.setOnClickListener {
            createNewTab("")
            closeTabSwitcher()
        }
        binding.btnShare.setOnClickListener { openShareSheet() }
    }

    private fun setupSettings() {
        binding.tvVersion.text = versionName()
        binding.tvSearchEngineValue.text = BrowserPreferences.searchEngine().label

        binding.switchAdBlocker.isChecked = BlockingPreferences.adBlockerEnabled
        binding.switchPopupBlocker.isChecked = BlockingPreferences.popupBlockerEnabled
        binding.switchCosmeticFilter.isChecked = BlockingPreferences.cosmeticFilteringEnabled

        binding.switchAdBlocker.setOnCheckedChangeListener { _, enabled ->
            BlockingPreferences.setAdBlocker(enabled)
            updateStatusSummaries()
        }
        binding.switchPopupBlocker.setOnCheckedChangeListener { _, enabled ->
            BlockingPreferences.setPopupBlocker(enabled)
            updateStatusSummaries()
        }
        binding.switchCosmeticFilter.setOnCheckedChangeListener { _, enabled ->
            BlockingPreferences.setCosmeticFiltering(enabled)
            updateStatusSummaries()
        }

        binding.rowSearchEngine.setOnClickListener { showSearchEnginePicker() }
        binding.rowDownloads.setOnClickListener { openDownloads() }
        binding.btnResetStats.setOnClickListener { confirmResetStatistics() }
        binding.rowVpnShield.setOnClickListener { openVpnSheet() }
        binding.rowVpnServers.setOnClickListener { openVpnSheet() }
        binding.rowLicenses.setOnClickListener { showLicenses() }
        binding.btnSettingsDone.setOnClickListener { closeSettings() }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    isDownloadsOpen -> closeDownloads()
                    isSettingsOpen -> closeSettings()
                    isTabSwitcherOpen -> closeTabSwitcher()
                    isEditingAddress -> exitAddressEditMode()
                    else -> {
                        val tab = currentTab()
                        if (tab != null && tab.webView.canGoBack()) {
                            animatePageTransition(forward = false)
                            tab.webView.goBack()
                        } else if (tab != null && tab.currentUrl.isNotEmpty()) {
                            animatePageTransition(forward = false)
                            showStartPageForCurrentTab()
                        } else if (tabs.size > 1) {
                            closeTab(activeTabIndex)
                        } else {
                            finish()
                        }
                    }
                }
            }
        })
    }

    private inner class SafariWebView(context: Context) : WebView(context) {
        override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
            super.onScrollChanged(l, t, oldl, oldt)
            if (this != currentTab()?.webView) return
            // The JS bridge is more accurate; only fall back to native scroll values
            // when the page has not reported anything recently (e.g. JS blocked).
            val bridgeFresh = android.os.SystemClock.uptimeMillis() - lastBridgeReportAt < 1200L
            if (!bridgeFresh) {
                handleScrollPosition(t, isWebViewAtBottom(this))
            }
        }
    }

    private fun isWebViewAtBottom(view: WebView): Boolean {
        val scale = view.scale.takeIf { it > 0f } ?: 1f
        val contentPx = (view.contentHeight * scale).toInt()
        if (contentPx <= 0) return true
        return view.scrollY + view.height >= contentPx - dp(4)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebViewForTab(): WebView {
        return SafariWebView(this).apply {
            setBackgroundColor(ThemeTokens.BG_BLACK)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                safeBrowsingEnabled = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }

            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun onScroll(y: Int, atBottom: Boolean) {
                        lastBridgeReportAt = android.os.SystemClock.uptimeMillis()
                        runOnUiThread {
                            if (this@apply == currentTab()?.webView) {
                                handleScrollPosition(y, atBottom)
                            }
                        }
                    }

                    @JavascriptInterface
                    fun onEditableFocus(focused: Boolean) {
                        runOnUiThread {
                            if (this@apply != currentTab()?.webView) return@runOnUiThread
                            isWebInputFocused = focused
                            if (focused) {
                                hideBottomBar()
                            } else if (!isImeVisible && !isEditingAddress) {
                                showBottomBar()
                            }
                        }
                    }
                },
                "OreoXScroll"
            )

            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        webTouchStartX = event.rawX
                        webTouchStartY = event.rawY
                        webTouchLastY = event.rawY
                        webTouchStartAt = SystemClock.uptimeMillis()
                        webTouchMoved = false
                        webScrollAccum = 0f
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - webTouchStartX
                        val dy = event.rawY - webTouchStartY
                        if (Math.abs(dy) > dp(8) || Math.abs(dx) > dp(8)) {
                            webTouchMoved = true
                        }
                        val step = webTouchLastY - event.rawY // + means scrolling down
                        webTouchLastY = event.rawY
                        if (event.pointerCount == 1 &&
                            Math.abs(dy) > Math.abs(dx) * 1.2f &&
                            !isEditingAddress && !isTabSwitcherOpen &&
                            !isSettingsOpen && !isDownloadsOpen && !isImeVisible
                        ) {
                            if (step > 0) {
                                webScrollAccum = (webScrollAccum + step).coerceAtLeast(0f)
                                if (!isBottomBarHidden && webScrollAccum > dp(30)) {
                                    hideBottomBar()
                                }
                            } else if (step < 0) {
                                webScrollAccum = 0f
                                if (isBottomBarHidden && !isWebInputFocused) {
                                    showBottomBar()
                                }
                            }
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        // iOS Safari brings the toolbar back on a simple tap.
                        val quickTap = SystemClock.uptimeMillis() - webTouchStartAt < 280L
                        if (isBottomBarHidden && !webTouchMoved && quickTap &&
                            !isEditingAddress && !isTabSwitcherOpen &&
                            !isSettingsOpen && !isDownloadsOpen &&
                            !isWebInputFocused
                        ) {
                            showBottomBar()
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> webTouchMoved = true
                }
                false
            }

            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun append(token: String, base64Chunk: String) {
                        appendBlobChunk(token, base64Chunk)
                    }

                    @JavascriptInterface
                    fun finish(token: String, mime: String?) {
                        finishBlobDownload(token, mime)
                    }

                    @JavascriptInterface
                    fun fail(token: String, message: String?) {
                        failBlobDownload(token, message)
                    }

                    @JavascriptInterface
                    fun begin(url: String, suggestedName: String?) {
                        runOnUiThread {
                            requestDownload(
                                url = url,
                                userAgent = null,
                                contentDisposition = suggestedName,
                                mimeType = null,
                                referer = this@apply.url,
                                sourceWebView = this@apply
                            )
                        }
                    }
                },
                "OreoXDownload"
            )

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()
                    return when (AdBlocker.classifyUrl(reqUrl)) {
                        AdBlocker.BlockCategory.AD -> {
                            BlockingPreferences.recordAdBlocked()
                            runOnUiThread { updateStatusSummaries() }
                            AdBlocker.createEmptyResponse()
                        }
                        AdBlocker.BlockCategory.TRACKER -> {
                            BlockingPreferences.recordTrackerBlocked()
                            runOnUiThread { updateStatusSummaries() }
                            AdBlocker.createEmptyResponse()
                        }
                        AdBlocker.BlockCategory.NONE -> super.shouldInterceptRequest(view, request)
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val target = request?.url?.toString() ?: return false
                    val category = AdBlocker.classifyUrl(target)
                    if (category != AdBlocker.BlockCategory.NONE) {
                        if (category == AdBlocker.BlockCategory.AD) {
                            BlockingPreferences.recordAdBlocked()
                        } else {
                            BlockingPreferences.recordTrackerBlocked()
                        }
                        updateStatusSummaries()
                        return true
                    }
                    if (!target.startsWith("http://") && !target.startsWith("https://")) {
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                        }
                        return true
                    }
                    return false
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    val tab = tabs.find { it.webView == view } ?: return
                    if (!url.isNullOrBlank()) {
                        tab.currentUrl = url
                    }
                    if (tab == currentTab()) {
                        lastPageScrollY = 0
                        lastBridgeReportAt = 0L
                        isWebInputFocused = false
                        updateAddressPillDisplay()
                        updateNavButtonsState()
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val tab = tabs.find { it.webView == view } ?: return
                    tab.title = view?.title?.takeIf { it.isNotBlank() } ?: hostOrFallback(url)
                    if (BlockingPreferences.popupBlockerEnabled) {
                        view?.evaluateJavascript(AdBlocker.POPUP_GUARD_JS, null)
                    }
                    if (BlockingPreferences.cosmeticFilteringEnabled) {
                        view?.evaluateJavascript(AdBlocker.COSMETIC_FILTER_JS, null)
                    }
                    view?.evaluateJavascript(SCROLL_OBSERVER_JS, null)
                    view?.evaluateJavascript(BLOB_HELPER_JS, null)
                    if (tab == currentTab()) {
                        updateAddressPillDisplay()
                        updateNavButtonsState()
                    }
                    if (isTabSwitcherOpen) populateTabSwitcherGrid()
                }
            }

            setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                requestDownload(
                    url,
                    userAgent,
                    contentDisposition,
                    mimetype,
                    this@apply.url,
                    this@apply
                )
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (view != currentTab()?.webView) return
                    updatePillProgress(newProgress)
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?
                ): Boolean {
                    if (BlockingPreferences.popupBlockerEnabled) {
                        BlockingPreferences.recordPopupBlocked()
                        updateStatusSummaries()
                        return false
                    }
                    return super.onCreateWindow(view, isDialog, isUserGesture, resultMsg)
                }
            }
        }
    }

    private fun createNewTab(initialUrl: String) {
        val webView = createWebViewForTab()
        val tab = BrowserTab(
            webView = webView,
            currentUrl = initialUrl,
            title = if (initialUrl.isBlank()) "Start Page" else hostOrFallback(initialUrl)
        )
        tabs.add(tab)
        switchToTab(tabs.lastIndex)
        if (initialUrl.isNotBlank()) {
            webView.loadUrl(initialUrl)
        }
        updateTabsCount()
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeTabIndex = index
        val tab = tabs[index]
        lastPageScrollY = 0
        lastBridgeReportAt = 0L
        isWebInputFocused = false
        binding.webViewContainer.removeAllViews()
        binding.webViewContainer.addView(tab.webView)

        if (tab.currentUrl.isBlank()) {
            binding.webViewContainer.visibility = View.GONE
            binding.startPageScroll.visibility = View.VISIBLE
        } else {
            binding.startPageScroll.visibility = View.GONE
            binding.webViewContainer.visibility = View.VISIBLE
        }

        updateTabsCount()
        updateAddressPillDisplay()
        updateNavButtonsState()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        removed.webView.stopLoading()
        removed.webView.destroy()
        if (tabs.isEmpty()) {
            createNewTab("")
        } else {
            switchToTab(minOf(index, tabs.lastIndex))
        }
        updateTabsCount()
    }

    private fun showStartPageForCurrentTab() {
        val tab = currentTab() ?: return
        tab.currentUrl = ""
        tab.title = "Start Page"
        binding.webViewContainer.visibility = View.GONE
        binding.startPageScroll.visibility = View.VISIBLE
        animateStartPageEntrance()
        updateAddressPillDisplay()
        updateNavButtonsState()
    }

    private fun navigateCurrentTab(url: String, isForwardNav: Boolean) {
        val tab = currentTab() ?: return
        if (isForwardNav) animatePageTransition(forward = true)
        tab.currentUrl = url
        binding.startPageScroll.visibility = View.GONE
        binding.webViewContainer.visibility = View.VISIBLE
        tab.webView.loadUrl(url)
        updateAddressPillDisplay()
        updateNavButtonsState()
    }

    private fun resolveUrlOrSearch(raw: String): String {
        val input = raw.trim()
        val engine = BrowserPreferences.searchEngine()
        return when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> engine.queryTemplate.format(URLEncoder.encode(input, "UTF-8"))
        }
    }

    private fun currentTab(): BrowserTab? = tabs.getOrNull(activeTabIndex)

    private fun hostOrFallback(url: String?): String {
        if (url.isNullOrBlank()) return "Start Page"
        return runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: url
    }

    private fun updateAddressPillDisplay() {
        val tab = currentTab()
        val url = tab?.currentUrl.orEmpty()
        if (url.isBlank()) {
            binding.ivPillIcon.setImageResource(R.drawable.ic_sf_search)
            binding.ivPillIcon.setColorFilter(ThemeTokens.TEXT_SECONDARY)
            binding.tvAddressDisplay.text = "Search or enter website"
            binding.tvAddressDisplay.setTextColor(ThemeTokens.TEXT_SECONDARY)
            binding.btnReload.visibility = View.GONE
        } else {
            binding.ivPillIcon.setImageResource(
                if (url.startsWith("https://")) R.drawable.ic_sf_lock else R.drawable.ic_sf_globe
            )
            binding.ivPillIcon.setColorFilter(ThemeTokens.TEXT_SECONDARY)
            binding.tvAddressDisplay.text = hostOrFallback(url)
            binding.tvAddressDisplay.setTextColor(ThemeTokens.TEXT_PRIMARY)
            binding.btnReload.visibility = View.VISIBLE
        }
    }

    private fun updateNavButtonsState() {
        val tab = currentTab()
        val canBack = tab != null && (tab.webView.canGoBack() || tab.currentUrl.isNotBlank())
        val canForward = tab != null && tab.webView.canGoForward()

        binding.btnBack.isEnabled = canBack
        binding.ivBack.alpha = if (canBack) 1f else 0.3f

        binding.btnForward.isEnabled = canForward
        binding.ivForward.alpha = if (canForward) 1f else 0.3f

        if (isBottomBarHidden) showBottomBar()
    }

    private fun updatePillProgress(progress: Int) {
        val line = binding.pillProgressLine
        if (progress in 1..99) {
            line.visibility = View.VISIBLE
            line.alpha = 1f
            if (ThemeTokens.isReducedMotion(this)) {
                line.scaleX = progress / 100f
            } else {
                line.animate()
                    .scaleX(progress / 100f)
                    .setDuration(200L)
                    .setInterpolator(ThemeTokens.STANDARD_EASE)
                    .start()
            }
        } else {
            line.scaleX = 1f
            line.animate().alpha(0f).setDuration(220L).withEndAction {
                line.visibility = View.GONE
            }.start()
        }
    }

    private fun blurWebInput() {
        isWebInputFocused = false
        val webView = currentTab()?.webView ?: return
        webView.evaluateJavascript(
            "(function(){var e=document.activeElement;" +
                "if(e&&e.blur){e.blur();}return true;})()",
            null
        )
    }

    private fun enterAddressEditMode() {
        blurWebInput()
        isEditingAddress = true
        showBottomBar(animate = false)
        binding.addressPillGlass.setBackgroundResource(R.drawable.bg_ios_address_focus)
        binding.addressDisplayRow.visibility = View.GONE
        binding.etAddressEdit.visibility = View.VISIBLE
        binding.btnClearAddress.visibility = View.VISIBLE
        binding.btnCancelAddress.visibility = View.VISIBLE
        setNavigationVisible(false)

        binding.editBackdropScrim.visibility = View.VISIBLE
        if (!ThemeTokens.isReducedMotion(this)) {
            binding.editBackdropScrim.alpha = 0f
            binding.editBackdropScrim.animate().alpha(1f).setDuration(180L).start()
            binding.pageViewport.animate().scaleX(0.96f).scaleY(0.96f).alpha(0.3f)
                .setDuration(220L).setInterpolator(ThemeTokens.STANDARD_EASE).start()
        } else {
            binding.pageViewport.scaleX = 0.96f
            binding.pageViewport.scaleY = 0.96f
            binding.pageViewport.alpha = 0.3f
        }

        val tab = currentTab()
        binding.etAddressEdit.setText(tab?.currentUrl.orEmpty())
        binding.etAddressEdit.requestFocus()
        binding.etAddressEdit.selectAll()
        showKeyboard(binding.etAddressEdit)

        updateSuggestions(binding.etAddressEdit.text.toString())
        binding.suggestionsPanel.visibility = View.VISIBLE
        if (!ThemeTokens.isReducedMotion(this)) {
            binding.suggestionsPanel.alpha = 0f
            binding.suggestionsPanel.translationY = dp(24).toFloat()
            binding.suggestionsPanel.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(ThemeTokens.DURATION_SPRING_MS)
                .setInterpolator(ThemeTokens.SPRING_EASE)
                .start()
        }
    }

    private fun exitAddressEditMode() {
        isEditingAddress = false
        binding.addressPillGlass.setBackgroundResource(R.drawable.bg_ios_address)
        binding.etAddressEdit.visibility = View.GONE
        binding.btnClearAddress.visibility = View.GONE
        binding.btnCancelAddress.visibility = View.GONE
        binding.addressDisplayRow.visibility = View.VISIBLE
        binding.suggestionsPanel.visibility = View.GONE
        binding.editBackdropScrim.visibility = View.GONE
        setNavigationVisible(true)
        hideKeyboard()

        if (!ThemeTokens.isReducedMotion(this)) {
            binding.pageViewport.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(220L).setInterpolator(ThemeTokens.STANDARD_EASE).start()
        } else {
            binding.pageViewport.scaleX = 1f
            binding.pageViewport.scaleY = 1f
            binding.pageViewport.alpha = 1f
        }
        updateAddressPillDisplay()
    }

    private fun setNavigationVisible(visible: Boolean) {
        val state = if (visible) View.VISIBLE else View.GONE
        binding.btnBack.visibility = state
        binding.btnForward.visibility = state
        binding.btnShare.visibility = state
        binding.btnTabs.visibility = state
    }

    private fun updateSuggestions(query: String) {
        val container = binding.suggestionsContainer
        container.removeAllViews()
        val trimmed = query.trim()
        val engine = BrowserPreferences.searchEngine()

        if (trimmed.isNotEmpty()) {
            addSuggestionRow(
                iconRes = R.drawable.ic_sf_search,
                title = "Search ${engine.label}",
                subtitle = "\"$trimmed\"",
                tintIcon = true
            ) {
                exitAddressEditMode()
                navigateCurrentTab(resolveUrlOrSearch(trimmed), isForwardNav = true)
            }
        }

        val matching = if (trimmed.isEmpty()) {
            BookmarkStore.all().take(5)
        } else {
            BookmarkStore.all().filter {
                it.title.contains(trimmed, ignoreCase = true) ||
                    it.url.contains(trimmed, ignoreCase = true)
            }.take(5)
        }

        for (bookmark in matching) {
            addSuggestionRow(
                iconRes = if (bookmark.iconRes != 0) bookmark.iconRes else R.drawable.ic_sf_globe,
                title = bookmark.title,
                subtitle = hostOrFallback(bookmark.url),
                tintIcon = bookmark.iconRes == 0
            ) {
                exitAddressEditMode()
                navigateCurrentTab(bookmark.url, isForwardNav = true)
            }
        }
    }

    private fun addSuggestionRow(
        iconRes: Int,
        title: String,
        subtitle: String?,
        tintIcon: Boolean,
        onClick: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(9))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            isClickable = true
            isFocusable = true
            foreground = selectableItemBackground()
            setOnClickListener { onClick() }
        }

        val icon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(iconRes)
            if (tintIcon) setColorFilter(ThemeTokens.TEXT_SECONDARY)
        }

        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(11) }
        }

        textColumn.addView(TextView(this).apply {
            text = title
            setTextColor(ThemeTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })

        if (!subtitle.isNullOrBlank()) {
            textColumn.addView(TextView(this).apply {
                text = subtitle
                setTextColor(ThemeTokens.TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }

        row.addView(icon)
        row.addView(textColumn)
        binding.suggestionsContainer.addView(row)
    }

    private fun openTabSwitcher() {
        if (isEditingAddress) exitAddressEditMode()
        blurWebInput()
        isTabSwitcherOpen = true
        showBottomBar(animate = false)
        populateTabSwitcherGrid()

        val duration = if (ThemeTokens.isReducedMotion(this)) 0L
        else ThemeTokens.DURATION_STANDARD_MS
        binding.pageViewport.animate()
            .scaleX(0.9f)
            .scaleY(0.9f)
            .alpha(0.3f)
            .setDuration(duration)
            .setInterpolator(ThemeTokens.STANDARD_EASE)
            .start()

        binding.tabSwitcherOverlay.visibility = View.VISIBLE
        binding.tabSwitcherOverlay.alpha = 0f
        binding.tabSwitcherOverlay.animate().alpha(1f).setDuration(200L).start()
    }

    private fun closeTabSwitcher() {
        isTabSwitcherOpen = false
        val duration = if (ThemeTokens.isReducedMotion(this)) 0L
        else ThemeTokens.DURATION_STANDARD_MS
        binding.pageViewport.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(duration)
            .setInterpolator(ThemeTokens.STANDARD_EASE)
            .start()

        binding.tabSwitcherOverlay.animate().alpha(0f).setDuration(180L).withEndAction {
            binding.tabSwitcherOverlay.visibility = View.GONE
        }.start()
    }

    private fun populateTabSwitcherGrid() {
        binding.tabsGrid.removeAllViews()
        val reducedMotion = ThemeTokens.isReducedMotion(this)

        tabs.forEachIndexed { index, tab ->
            val card = FrameLayout(this).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(220)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    val margin = dp(5)
                    setMargins(margin, margin, margin, margin)
                }
                background = ContextCompat.getDrawable(
                    this@MainActivity,
                    if (index == activeTabIndex) R.drawable.bg_ios_tab_card_active
                    else R.drawable.bg_ios_tab_card
                )
                clipToOutline = true
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    switchToTab(index)
                    closeTabSwitcher()
                }
                attachIosPressFeedback(this, scale = 0.97f)
            }

            val preview = FrameLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(184)
                ).apply { gravity = Gravity.TOP }
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_ios_tab_preview)
            }

            val previewContent = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                setPadding(dp(16), 0, dp(16), 0)
            }
            previewContent.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                setImageResource(if (tab.currentUrl.isBlank()) R.drawable.ic_sf_compass else R.drawable.ic_sf_globe)
                setColorFilter(ThemeTokens.TEXT_SECONDARY)
            })
            previewContent.addView(TextView(this).apply {
                text = tab.title
                setTextColor(ThemeTokens.TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                maxLines = 2
                setPadding(0, dp(8), 0, 0)
            })
            preview.addView(previewContent)

            val footer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, dp(34), 0)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(36)
                ).apply { gravity = Gravity.BOTTOM }
            }
            footer.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(13), dp(13))
                setImageResource(R.drawable.ic_sf_globe)
                setColorFilter(ThemeTokens.TEXT_SECONDARY)
            })
            footer.addView(TextView(this).apply {
                text = if (tab.currentUrl.isBlank()) "Start Page" else hostOrFallback(tab.currentUrl)
                setTextColor(ThemeTokens.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(6), 0, 0, 0)
            })

            val close = FrameLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(dp(26), dp(26)).apply {
                    gravity = Gravity.TOP or Gravity.END
                    topMargin = dp(8)
                    marginEnd = dp(8)
                }
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_ios_tab_close)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (reducedMotion) {
                        closeTab(index)
                        populateTabSwitcherGrid()
                    } else {
                        card.animate().scaleX(0.8f).scaleY(0.8f).alpha(0f).setDuration(160L)
                            .withEndAction {
                                closeTab(index)
                                populateTabSwitcherGrid()
                            }.start()
                    }
                }
            }
            close.addView(ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams(dp(11), dp(11), Gravity.CENTER)
                setImageResource(R.drawable.ic_sf_close)
                setColorFilter(ThemeTokens.TEXT_PRIMARY)
            })

            card.addView(preview)
            card.addView(footer)
            card.addView(close)

            if (!reducedMotion) {
                card.alpha = 0f
                card.translationY = dp(36).toFloat()
                card.scaleX = 0.9f
                card.scaleY = 0.9f
                card.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(index * ThemeTokens.TAB_STAGGER_MS)
                    .setDuration(ThemeTokens.DURATION_SPRING_MS)
                    .setInterpolator(ThemeTokens.SPRING_EASE)
                    .start()
            }

            binding.tabsGrid.addView(card)
        }
    }

    private fun updateTabsCount() {
        binding.tvTabsCount.text = if (tabs.size == 1) "1 Tab" else "${tabs.size} Tabs"
    }

    private fun animatePageTransition(forward: Boolean) {
        if (ThemeTokens.isReducedMotion(this)) return
        val offset = dp(30).toFloat() * if (forward) 1f else -1f
        binding.pageViewport.translationX = offset
        binding.pageViewport.alpha = 0.55f
        binding.pageViewport.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(280L)
            .setInterpolator(ThemeTokens.STANDARD_EASE)
            .start()
    }

    private fun openSettings(scrollToPrivacy: Boolean = false) {
        blurWebInput()
        isSettingsOpen = true
        showBottomBar(animate = false)
        updateSettingsUi()
        binding.settingsOverlay.visibility = View.VISIBLE
        if (ThemeTokens.isReducedMotion(this)) {
            binding.settingsOverlay.alpha = 1f
        } else {
            binding.settingsOverlay.alpha = 0f
            binding.settingsOverlay.translationY = dp(26).toFloat()
            binding.settingsOverlay.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(300L)
                .setInterpolator(ThemeTokens.STANDARD_EASE)
                .start()
        }
        if (scrollToPrivacy) {
            binding.settingsScroll.post {
                binding.settingsScroll.smoothScrollTo(0, binding.tvPrivacySectionHeader.top - dp(8))
            }
        }
    }

    private fun closeSettings() {
        isSettingsOpen = false
        if (ThemeTokens.isReducedMotion(this)) {
            binding.settingsOverlay.visibility = View.GONE
            return
        }
        binding.settingsOverlay.animate()
            .alpha(0f)
            .translationY(dp(26).toFloat())
            .setDuration(220L)
            .withEndAction {
                binding.settingsOverlay.visibility = View.GONE
                binding.settingsOverlay.alpha = 1f
                binding.settingsOverlay.translationY = 0f
            }
            .start()
    }

    private fun updateSettingsUi() {
        binding.tvSearchEngineValue.text = BrowserPreferences.searchEngine().label
        binding.switchAdBlocker.isChecked = BlockingPreferences.adBlockerEnabled
        binding.switchPopupBlocker.isChecked = BlockingPreferences.popupBlockerEnabled
        binding.switchCosmeticFilter.isChecked = BlockingPreferences.cosmeticFilteringEnabled
        updateStatusSummaries()
    }

    private fun updateStatusSummaries() {
        val total = BlockingPreferences.getTotalBlockedAll()
        val session = BlockingPreferences.getSessionBlockedAll()
        binding.tvStartPrivacySummary.text = if (total == 0L) {
            "No ads or trackers blocked yet"
        } else {
            "$session blocked this session • $total total"
        }

        val vpnActive = OreoXVpnService.isRunning
        binding.tvStartVpnSummary.text = if (vpnActive) {
            "Connected • Unfiltered DNS"
        } else {
            "Not connected"
        }
        binding.ivStartVpnIcon.setBackgroundResource(
            if (vpnActive) R.drawable.bg_icon_tile_green else R.drawable.bg_icon_tile_gray
        )
        binding.ivStartVpnIcon.imageTintList =
            ColorStateList.valueOf(ThemeTokens.TEXT_PRIMARY)
        binding.tvSettingsVpnStatus.text = if (vpnActive) {
            "Connected • 1.1.1.1 / 9.9.9.9"
        } else {
            "Not connected"
        }
        binding.ivSettingsVpnIcon.setBackgroundResource(
            if (vpnActive) R.drawable.bg_icon_tile_green else R.drawable.bg_icon_tile_gray
        )
        binding.ivSettingsVpnIcon.imageTintList =
            ColorStateList.valueOf(ThemeTokens.TEXT_PRIMARY)

        binding.tvStatAds.text = BlockingPreferences.totalAds.get().toString()
        binding.tvStatTrackers.text = BlockingPreferences.totalTrackers.get().toString()
        binding.tvStatPopups.text = BlockingPreferences.totalPopups.get().toString()
    }

    private fun showSearchEnginePicker() {
        val engines = SearchEngine.values()
        val current = engines.indexOf(BrowserPreferences.searchEngine())
        MaterialAlertDialogBuilder(this)
            .setTitle("Search Engine")
            .setSingleChoiceItems(engines.map { it.label }.toTypedArray(), current) { dialog, which ->
                BrowserPreferences.setSearchEngine(engines[which])
                binding.tvSearchEngineValue.text = engines[which].label
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmResetStatistics() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Reset Statistics")
            .setMessage("Clear all blocked ad, tracker and pop-up counters?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset") { _, _ ->
                BlockingPreferences.resetStats()
                updateStatusSummaries()
                Toast.makeText(this, "Statistics reset", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showLicenses() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Acknowledgements")
            .setMessage(
                "OreoX is released under the MIT License.\n\n" +
                    "Built with AndroidX, Material Components, Kotlin Coroutines " +
                    "and the WebKit WebView."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun openShareSheet() {
        val tab = currentTab() ?: return
        val url = tab.currentUrl
        if (url.isBlank()) {
            Toast.makeText(this, "Open a page first", Toast.LENGTH_SHORT).show()
            return
        }

        SafariActionSheet(
            titleText = hostOrFallback(url),
            actions = listOf(
                SafariActionSheet.Action("Copy Link", R.drawable.ic_safari_copy) {
                    copyToClipboard(url)
                },
                SafariActionSheet.Action("Add to Favorites", R.drawable.ic_safari_star) {
                    addToFavorites()
                },
                SafariActionSheet.Action("Reload Page", R.drawable.ic_safari_reload) {
                    tab.webView.reload()
                },
                SafariActionSheet.Action("Share…", R.drawable.ic_safari_share) {
                    shareUrl(url)
                }
            )
        ).show(supportFragmentManager, "share_sheet")
    }

    private fun openPageMenu() {
        val tab = currentTab() ?: return
        val hasPage = tab.currentUrl.isNotBlank()
        val actions = mutableListOf<SafariActionSheet.Action>()

        if (hasPage) {
            actions += SafariActionSheet.Action(
                label = "Request Desktop Website",
                iconRes = R.drawable.ic_safari_desktop,
                checked = tab.isDesktopMode
            ) { toggleDesktopMode(tab) }
            actions += SafariActionSheet.Action(
                label = "Reload Page",
                iconRes = R.drawable.ic_safari_reload
            ) { tab.webView.reload() }
            actions += SafariActionSheet.Action(
                label = "Share…",
                iconRes = R.drawable.ic_safari_share
            ) { openShareSheet() }
        }
        actions += SafariActionSheet.Action(
            label = "Downloads",
            iconRes = R.drawable.ic_safari_download
        ) { openDownloads() }
        actions += SafariActionSheet.Action(
            label = "Settings",
            iconRes = R.drawable.ic_safari_gear,
            tint = ThemeTokens.TEXT_PRIMARY
        ) { openSettings() }

        SafariActionSheet(
            titleText = if (hasPage) hostOrFallback(tab.currentUrl) else "Start Page",
            actions = actions
        ).show(supportFragmentManager, "page_menu")
    }

    private fun toggleDesktopMode(tab: BrowserTab) {
        tab.isDesktopMode = !tab.isDesktopMode
        tab.webView.settings.userAgentString = if (tab.isDesktopMode) {
            DESKTOP_USER_AGENT
        } else {
            defaultUserAgent
        }
        tab.webView.reload()
        Toast.makeText(
            this,
            if (tab.isDesktopMode) "Desktop website requested" else "Mobile website requested",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun addToFavorites() {
        val tab = currentTab() ?: return
        val url = tab.currentUrl
        if (url.isBlank()) return
        val title = tab.title.takeIf { it.isNotBlank() && it != "Start Page" }
            ?: hostOrFallback(url)
        val added = BookmarkStore.add(title, url)
        populateFavoritesGrid()
        Toast.makeText(
            this,
            if (added) "Added to Favorites" else "Already in Favorites",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("OreoX", text))
        Toast.makeText(this, "Link Copied", Toast.LENGTH_SHORT).show()
    }

    private fun shareUrl(url: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(intent, "Share Link"))
    }

    private fun versionName(): String {
        return runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.4.0" }
    }

    private fun selectableItemBackground(): Drawable? {
        val outValue = TypedValue()
        val found = theme.resolveAttribute(
            android.R.attr.selectableItemBackground,
            outValue,
            true
        )
        return if (found && outValue.resourceId != 0) {
            ContextCompat.getDrawable(this, outValue.resourceId)
        } else {
            null
        }
    }

    private fun handleScrollPosition(scrollY: Int, atBottom: Boolean) {
        val previous = lastPageScrollY
        lastPageScrollY = scrollY
        handleWebViewScroll(scrollY, previous, atBottom)
    }

    private fun handleWebViewScroll(scrollY: Int, oldScrollY: Int, atBottom: Boolean) {
        if (isEditingAddress || isTabSwitcherOpen || isSettingsOpen || isDownloadsOpen) return
        if (isImeVisible) return
        if (isWebInputFocused) return
        val tab = currentTab() ?: return
        if (tab.currentUrl.isBlank()) return

        // Safari keeps the toolbar visible at the very top (incl. rubber-band)
        // and brings it back when the page bottoms out.
        if (scrollY <= dp(4) || atBottom) {
            scrollDirectionAccum = 0
            showBottomBar()
            return
        }

        val delta = scrollY - oldScrollY
        when {
            delta > 0 -> {
                // Scrolling down collapses the toolbar after a short gesture.
                scrollDirectionAccum = (scrollDirectionAccum + delta).coerceAtLeast(0)
                if (!isBottomBarHidden &&
                    scrollDirectionAccum >= dp(32) &&
                    scrollY > dp(32)
                ) {
                    hideBottomBar()
                }
            }
            delta < 0 -> {
                // Safari reveals the toolbar on the smallest upward movement.
                scrollDirectionAccum = 0
                if (isBottomBarHidden) showBottomBar()
            }
        }
    }

    private fun hideBottomBar() {
        if (isBottomBarHidden) return
        isBottomBarHidden = true
        scrollDirectionAccum = 0
        val duration = if (ThemeTokens.isReducedMotion(this)) 0L else 240L
        val bar = binding.floatingBottomBar
        val bottomMargin = (bar.layoutParams as MarginLayoutParams).bottomMargin
        val offset = (if (bar.height > 0) bar.height else dp(56)) + bottomMargin + dp(4)
        bar.animate().cancel()
        bar.animate()
            .translationY(offset.toFloat())
            .setDuration(duration)
            .setInterpolator(ThemeTokens.STANDARD_EASE)
            .start()
        binding.bottomBarGradientScrim.animate()
            .cancel()
        binding.bottomBarGradientScrim.animate()
            .alpha(0f)
            .setDuration(duration)
            .start()
    }

    private fun showBottomBar(animate: Boolean = true) {
        if (isWebInputFocused && !isEditingAddress) return
        if (!isBottomBarHidden && binding.floatingBottomBar.translationY == 0f) return
        isBottomBarHidden = false
        scrollDirectionAccum = 0
        val duration = if (!animate || ThemeTokens.isReducedMotion(this)) 0L else 250L
        val bar = binding.floatingBottomBar
        bar.animate().cancel()
        bar.animate()
            .translationY(0f)
            .setDuration(duration)
            .setInterpolator(ThemeTokens.SPRING_EASE)
            .start()
        binding.bottomBarGradientScrim.animate()
            .cancel()
        binding.bottomBarGradientScrim.animate()
            .alpha(1f)
            .setDuration(duration)
            .start()
    }

    private fun requestDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        referer: String?,
        sourceWebView: WebView? = null
    ) {
        val download = PendingDownload(
            url = url,
            userAgent = userAgent,
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            referer = referer,
            sourceWebView = sourceWebView
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownload = download
            storagePermissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        enqueueDownload(download)
    }

    private fun enqueueDownload(download: PendingDownload) {
        when {
            download.url.startsWith("http://") || download.url.startsWith("https://") ->
                enqueueHttpDownload(download)
            download.url.startsWith("blob:") -> startBlobDownload(download)
            download.url.startsWith("data:") -> saveDataUrl(download)
            download.url.startsWith("content:") -> saveContentUri(download)
            else -> Toast.makeText(
                this,
                "This link can't be downloaded",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun enqueueHttpDownload(download: PendingDownload) {
        try {
            val guessed = URLUtil.guessFileName(
                download.url,
                download.contentDisposition,
                download.mimeType
            )
            val fileName = uniqueDownloadName(
                guessed.ifBlank { "oreox-download-${System.currentTimeMillis()}" }
            )

            val request = DownloadManager.Request(Uri.parse(download.url)).apply {
                setTitle(fileName)
                setDescription("Saving to Downloads")
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                download.mimeType?.takeIf { it.isNotBlank() }?.let { setMimeType(it) }
                download.userAgent?.takeIf { it.isNotBlank() }?.let {
                    addRequestHeader("User-Agent", it)
                }
                download.referer?.takeIf { it.isNotBlank() }?.let {
                    addRequestHeader("Referer", it)
                }
                CookieManager.getInstance().getCookie(download.url)?.let {
                    addRequestHeader("Cookie", it)
                }
                setAllowedOverMetered(true)
                setAllowedOverRoaming(false)
            }

            val extension = fileName.substringAfterLast('.', "")
            val mime = download.mimeType?.takeIf { it.isNotBlank() }
                ?: MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(extension.lowercase(Locale.ROOT))
                ?: "application/octet-stream"

            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = manager.enqueue(request)
            DownloadStore.addHttpDownload(
                dmId = downloadId,
                name = fileName,
                mime = mime,
                sourceUrl = download.referer ?: download.url
            )
            Toast.makeText(this, "Downloading $fileName", Toast.LENGTH_SHORT).show()
            if (isDownloadsOpen) renderDownloadsList()
        } catch (t: Throwable) {
            Toast.makeText(
                this,
                "Download failed: ${t.message ?: "unknown error"}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /**
     * Blob URLs are generated in-page (Google Flow, social apps, media editors) and
     * cannot be handed to DownloadManager. We stream them through the page's fetch API
     * into a temp file, then publish to the public Downloads collection.
     */
    private fun startBlobDownload(download: PendingDownload) {
        val token = UUID.randomUUID().toString()
        val dir = File(cacheDir, "blob-downloads").apply { mkdirs() }
        val temp = File(dir, "blob-$token.tmp")
        if (!runCatching { temp.createNewFile() }.getOrDefault(false)) {
            Toast.makeText(this, "Couldn't prepare the download", Toast.LENGTH_SHORT).show()
            return
        }

        blobTargets[token] = BlobTarget(
            file = temp,
            mime = download.mimeType,
            suggestedName = download.contentDisposition,
            sourceUrl = download.referer ?: download.url
        )

        val webView = download.sourceWebView ?: currentTab()?.webView
        if (webView == null) {
            blobTargets.remove(token)?.file?.delete()
            Toast.makeText(this, "Couldn't start the download", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Preparing download…", Toast.LENGTH_SHORT).show()
        val script = "window.__oreoxStartBlob && window.__oreoxStartBlob(" +
            "${JSONObject.quote(token)}, ${JSONObject.quote(download.url)});"
        webView.evaluateJavascript(script, null)
    }

    private fun appendBlobChunk(token: String, base64Chunk: String) {
        val target = blobTargets[token] ?: return
        try {
            val bytes = Base64.decode(base64Chunk, Base64.NO_WRAP)
            synchronized(target) {
                java.io.FileOutputStream(target.file, true).use { it.write(bytes) }
                target.bytes += bytes.size
            }
        } catch (t: Throwable) {
            failBlobDownload(token, t.message)
        }
    }

    private fun finishBlobDownload(token: String, mime: String?) {
        val target = blobTargets.remove(token) ?: return
        try {
            if (target.bytes <= 0L) {
                target.file.delete()
                runOnUiThread {
                    Toast.makeText(this, "Download failed: empty file", Toast.LENGTH_SHORT).show()
                }
                return
            }
            if (!mime.isNullOrBlank()) target.mime = mime
            val savedName = publishToDownloads(
                target.file,
                target.mime,
                target.suggestedName,
                target.sourceUrl
            )
            runOnUiThread {
                Toast.makeText(this, "Saved $savedName to Downloads", Toast.LENGTH_LONG).show()
            }
        } catch (t: Throwable) {
            target.file.delete()
            runOnUiThread {
                Toast.makeText(
                    this,
                    "Download failed: ${t.message ?: "unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun failBlobDownload(token: String, message: String?) {
        val target = blobTargets.remove(token) ?: return
        target.file.delete()
        runOnUiThread {
            Toast.makeText(
                this,
                "Download failed: ${message?.takeIf { it.isNotBlank() } ?: "link expired"}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun saveDataUrl(download: PendingDownload) {
        Thread {
            var temp: File? = null
            try {
                val url = download.url
                val comma = url.indexOf(',')
                require(comma > 5) { "Malformed data link" }
                val meta = url.substring(5, comma)
                val isBase64 = meta.contains("base64", ignoreCase = true)
                val mime = meta.substringBefore(';').ifBlank {
                    download.mimeType ?: "application/octet-stream"
                }
                val payload = url.substring(comma + 1)
                val bytes = if (isBase64) {
                    Base64.decode(payload, Base64.DEFAULT)
                } else {
                    URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
                }

                val dir = File(cacheDir, "blob-downloads").apply { mkdirs() }
                val tempFile = File(dir, "data-${System.currentTimeMillis()}.tmp").apply {
                    writeBytes(bytes)
                }
                temp = tempFile
                val savedName = publishToDownloads(
                    tempFile,
                    mime,
                    download.contentDisposition,
                    download.referer ?: download.url
                )
                runOnUiThread {
                    Toast.makeText(this, "Saved $savedName to Downloads", Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                temp?.delete()
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Download failed: ${t.message ?: "unknown error"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.start()
    }

    private fun saveContentUri(download: PendingDownload) {
        Thread {
            var temp: File? = null
            try {
                val uri = Uri.parse(download.url)
                val resolver = applicationContext.contentResolver
                val mime = resolver.getType(uri) ?: download.mimeType
                var displayName = download.contentDisposition
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        displayName = cursor.getString(0)
                    }
                }

                val dir = File(cacheDir, "blob-downloads").apply { mkdirs() }
                val tempFile = File(dir, "content-${System.currentTimeMillis()}.tmp")
                temp = tempFile
                resolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Couldn't open this file")

                val savedName = publishToDownloads(tempFile, mime, displayName, download.referer ?: download.url)
                runOnUiThread {
                    Toast.makeText(this, "Saved $savedName to Downloads", Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                temp?.delete()
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Download failed: ${t.message ?: "unknown error"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.start()
    }

    private fun publishToDownloads(
        temp: File,
        mimeType: String?,
        suggestedName: String?,
        sourceUrl: String? = null
    ): String {
        val finalMime = mimeType
            ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: "application/octet-stream"
        val fileName = uniqueDownloadName(downloadFileName(suggestedName, finalMime))
        var contentUri: String? = null
        var directPath: String? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = applicationContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, finalMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Couldn't create the download entry")
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    temp.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Couldn't write the download file")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                contentUri = uri.toString()
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val destination = File(dir, fileName)
            temp.inputStream().use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            directPath = destination.absolutePath
            MediaScannerConnection.scanFile(
                applicationContext,
                arrayOf(destination.absolutePath),
                arrayOf(finalMime),
                null
            )
        }

        val size = runCatching { temp.length() }.getOrDefault(0L)
        temp.delete()
        DownloadStore.addCompleted(
            name = fileName,
            mime = finalMime,
            size = size,
            uri = contentUri,
            path = directPath,
            sourceUrl = sourceUrl
        )
        runOnUiThread {
            if (isDownloadsOpen) renderDownloadsList()
        }
        return fileName
    }

    private fun downloadFileName(suggested: String?, mimeType: String): String {
        val extension = MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(mimeType)
            ?.takeIf { it.isNotBlank() }
            ?: "bin"

        val candidate = when {
            suggested.isNullOrBlank() -> null
            suggested.contains("filename=", ignoreCase = true) -> URLUtil.guessFileName(
                "https://oreox.local/",
                suggested,
                mimeType
            ).takeIf { it != "downloadfile" }
            else -> suggested
        }

        val name = candidate?.takeIf { it.isNotBlank() }
            ?: "OreoX-${System.currentTimeMillis()}.$extension"
        val safe = name.replace('/', '_').replace('\\', '_').trim()
        return if (safe.substringAfterLast('.', "").isBlank()) {
            "$safe.$extension"
        } else {
            safe
        }
    }

    private fun uniqueDownloadName(raw: String): String {
        val safe = raw
            .replace('/', '_')
            .replace('\\', '_')
            .trim()
            .ifBlank { "oreox-download" }
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!File(dir, safe).exists()) return safe

        val dot = safe.lastIndexOf('.')
        val base = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        var index = 1
        while (File(dir, "$base ($index)$ext").exists()) index++
        return "$base ($index)$ext"
    }

    private fun setupDownloads() {
        binding.btnDownloadsClose.setOnClickListener { closeDownloads() }
        binding.btnDownloadsSearch.setOnClickListener {
            val showing = binding.downloadsSearchBar.visibility == View.VISIBLE
            if (showing) {
                binding.etDownloadsSearch.setText("")
                if (ThemeTokens.isReducedMotion(this)) {
                    binding.downloadsSearchBar.visibility = View.GONE
                } else {
                    binding.downloadsSearchBar.animate().cancel()
                    binding.downloadsSearchBar.animate()
                        .alpha(0f)
                        .translationY(-dp(8).toFloat())
                        .setDuration(160L)
                        .setInterpolator(ThemeTokens.STANDARD_EASE)
                        .withEndAction {
                            binding.downloadsSearchBar.visibility = View.GONE
                            binding.downloadsSearchBar.alpha = 1f
                            binding.downloadsSearchBar.translationY = 0f
                        }
                        .start()
                }
            } else {
                binding.downloadsSearchBar.visibility = View.VISIBLE
                if (ThemeTokens.isReducedMotion(this)) {
                    binding.downloadsSearchBar.alpha = 1f
                    binding.downloadsSearchBar.translationY = 0f
                } else {
                    binding.downloadsSearchBar.animate().cancel()
                    binding.downloadsSearchBar.alpha = 0f
                    binding.downloadsSearchBar.translationY = -dp(8).toFloat()
                    binding.downloadsSearchBar.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(300L)
                        .setInterpolator(ThemeTokens.SPRING_EASE)
                        .start()
                }
                binding.etDownloadsSearch.requestFocus()
                binding.etDownloadsSearch.post {
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showSoftInput(binding.etDownloadsSearch, InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
        binding.etDownloadsSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderDownloadsList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        binding.btnDownloadsSettings.setOnClickListener { showDownloadsMenu() }
    }

    private fun openDownloads() {
        blurWebInput()
        isDownloadsOpen = true
        showBottomBar(animate = false)
        binding.downloadsOverlay.bringToFront()
        binding.downloadsSearchBar.visibility = View.GONE
        if (binding.etDownloadsSearch.text.isNotEmpty()) {
            binding.etDownloadsSearch.setText("")
        }
        renderDownloadsList()
        binding.downloadsOverlay.visibility = View.VISIBLE
        if (ThemeTokens.isReducedMotion(this)) {
            binding.downloadsOverlay.alpha = 1f
        } else {
            binding.downloadsOverlay.alpha = 0f
            binding.downloadsOverlay.translationY = dp(26).toFloat()
            binding.downloadsOverlay.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(300L)
                .setInterpolator(ThemeTokens.STANDARD_EASE)
                .start()
        }
        syncHttpDownloadStatuses()
    }

    private fun closeDownloads() {
        isDownloadsOpen = false
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etDownloadsSearch.windowToken, 0)
        binding.etDownloadsSearch.clearFocus()
        if (ThemeTokens.isReducedMotion(this)) {
            binding.downloadsOverlay.visibility = View.GONE
            return
        }
        binding.downloadsOverlay.animate()
            .alpha(0f)
            .translationY(dp(26).toFloat())
            .setDuration(220L)
            .withEndAction {
                binding.downloadsOverlay.visibility = View.GONE
                binding.downloadsOverlay.alpha = 1f
                binding.downloadsOverlay.translationY = 0f
            }
            .start()
    }

    private fun renderDownloadsList() {
        val container = binding.downloadsList
        container.removeAllViews()
        val query = binding.etDownloadsSearch.text.toString().trim()
        val entries = DownloadStore.all().filter {
            query.isBlank() || it.name.contains(query, ignoreCase = true)
        }
        binding.downloadsStorageSummary.text = storageSummary()

        if (entries.isEmpty()) {
            container.addView(buildDownloadsEmptyState(query.isNotBlank()))
            return
        }

        var lastLabel: String? = null
        var group: LinearLayout? = null
        for (entry in entries) {
            val label = dayLabel(entry.timestamp)
            if (label != lastLabel) {
                lastLabel = label
                container.addView(buildDownloadsSectionHeader(label))
                group = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = ContextCompat.getDrawable(
                        this@MainActivity,
                        R.drawable.bg_ios_group
                    )
                    clipToOutline = true
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(dp(16), dp(2), dp(16), dp(20))
                    }
                }
                container.addView(group)
            }
            val target = group ?: continue
            if (target.childCount > 0) target.addView(buildDownloadsSeparator())
            target.addView(buildDownloadRow(entry))
        }
    }

    private fun buildDownloadsSectionHeader(label: String): TextView = TextView(this).apply {
        text = label
        setTextColor(ThemeTokens.TEXT_SECONDARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        letterSpacing = 0.01f
        setPadding(dp(32), dp(14), dp(32), dp(6))
    }

    private fun buildDownloadsSeparator(): View = View(this).apply {
        setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.ios_separator))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            .apply { marginStart = dp(64) }
    }

    private fun buildDownloadRow(entry: DownloadStore.Entry): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(6), dp(10))
            isClickable = true
            isFocusable = true
            foreground = selectableItemBackground()
        }

        val tile = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            background = ContextCompat.getDrawable(this@MainActivity, tileForMime(entry.mime))
        }
        tile.addView(ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            setImageResource(iconForMime(entry.mime))
            imageTintList = ColorStateList.valueOf(ThemeTokens.TEXT_PRIMARY)
        })
        row.addView(tile)

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(12) }
        }
        texts.addView(TextView(this).apply {
            text = entry.name
            setTextColor(ThemeTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        })
        texts.addView(TextView(this).apply {
            text = downloadSubtitle(entry)
            setTextColor(
                if (entry.status == DownloadStore.STATUS_FAILED) {
                    ThemeTokens.TEXT_DISABLED
                } else {
                    ThemeTokens.TEXT_SECONDARY
                }
            )
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        row.addView(texts)

        val more = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                .apply { marginStart = dp(4) }
            background = ContextCompat.getDrawable(
                this@MainActivity,
                R.drawable.bg_ios_circle_button
            )
            isClickable = true
            isFocusable = true
            foreground = selectableItemBackground()
        }
        more.addView(ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER)
            setImageResource(R.drawable.ic_safari_ellipsis)
            imageTintList = ColorStateList.valueOf(ThemeTokens.TEXT_SECONDARY)
        })
        more.setOnClickListener { showDownloadActions(entry) }
        row.addView(more)

        attachIosPressFeedback(row, scale = 0.985f)
        row.setOnClickListener { openDownloadEntry(entry) }
        return row
    }

    private fun buildDownloadsEmptyState(searching: Boolean): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(80), dp(32), dp(40))
        }
        val tile = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(78), dp(78))
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_ios_fav_tile)
            backgroundTintList = ColorStateList.valueOf(0x1FFFFFFF)
        }
        tile.addView(ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER)
            setImageResource(R.drawable.ic_safari_download)
            imageTintList = ColorStateList.valueOf(ThemeTokens.TEXT_SECONDARY)
        })
        wrap.addView(tile)
        wrap.addView(TextView(this).apply {
            text = if (searching) "No Results" else "No Downloads"
            setTextColor(ThemeTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(6))
        })
        wrap.addView(TextView(this).apply {
            text = if (searching) {
                "No downloads match that search."
            } else {
                "Files you download in OreoX will appear here."
            }
            setTextColor(ThemeTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
        })
        return wrap
    }

    private fun downloadSubtitle(entry: DownloadStore.Entry): String {
        val size = if (entry.size > 0L) {
            Formatter.formatShortFileSize(this, entry.size)
        } else {
            null
        }
        val time = SimpleDateFormat("h:mm a", Locale.getDefault())
            .format(Date(entry.timestamp))
        val host = entry.sourceUrl?.let { source ->
            runCatching { Uri.parse(source).host }.getOrNull()?.removePrefix("www.")
        }
        val status = when (entry.status) {
            DownloadStore.STATUS_DOWNLOADING -> "Downloading…"
            DownloadStore.STATUS_FAILED -> "Failed"
            else -> null
        }
        return listOfNotNull(status, size, time, host).joinToString(" • ")
    }

    private fun iconForMime(mime: String): Int {
        val type = mime.lowercase(Locale.ROOT)
        return when {
            type.startsWith("image/") -> R.drawable.ic_sf_image
            type.startsWith("video/") -> R.drawable.ic_sf_video
            type.startsWith("audio/") -> R.drawable.ic_sf_music
            type.contains("zip") || type.contains("rar") || type.contains("tar") ||
                type.contains("7z") || type.contains("gzip") -> R.drawable.ic_sf_archive
            type.startsWith("text/") || type.contains("pdf") ||
                type.contains("document") || type.contains("msword") ||
                type.contains("sheet") -> R.drawable.ic_sf_notes
            else -> R.drawable.ic_safari_download
        }
    }

    private fun tileForMime(mime: String): Int {
        val type = mime.lowercase(Locale.ROOT)
        return when {
            type.startsWith("image/") -> R.drawable.bg_icon_tile_teal
            type.startsWith("video/") -> R.drawable.bg_icon_tile_purple
            type.startsWith("audio/") -> R.drawable.bg_icon_tile_pink
            type.contains("zip") || type.contains("rar") || type.contains("tar") ||
                type.contains("7z") || type.contains("gzip") -> R.drawable.bg_icon_tile_orange
            type.startsWith("text/") || type.contains("pdf") ||
                type.contains("document") || type.contains("msword") ||
                type.contains("sheet") -> R.drawable.bg_icon_tile_red
            else -> R.drawable.bg_icon_tile_blue
        }
    }

    private fun dayLabel(timestamp: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = timestamp }
        val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
        val dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && dayDiff == 0 -> "Today"
            sameYear && dayDiff == 1 -> "Yesterday"
            sameYear -> SimpleDateFormat("EEEE, MMM d", Locale.getDefault())
                .format(Date(timestamp))
            else -> SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                .format(Date(timestamp))
        }
    }

    private fun storageSummary(): String = runCatching {
        val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
        val total = stat.blockCountLong * stat.blockSizeLong
        val free = stat.availableBlocksLong * stat.blockSizeLong
        val used = (total - free).coerceAtLeast(0L)
        "Using ${Formatter.formatShortFileSize(this, used)} of " +
            Formatter.formatShortFileSize(this, total)
    }.getOrDefault("Downloads")

    private fun showDownloadsMenu() {
        val actions = listOf(
            SafariActionSheet.Action(
                label = "Open Downloads Folder",
                iconRes = R.drawable.ic_safari_download
            ) { openSystemDownloads() },
            SafariActionSheet.Action(
                label = "Clear Download History",
                iconRes = R.drawable.ic_safari_trash,
                destructive = true
            ) { confirmClearDownloads() }
        )
        SafariActionSheet(actions = actions).show(supportFragmentManager, "downloads_menu")
    }

    private fun openSystemDownloads() {
        val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(this, "No downloads app found", Toast.LENGTH_SHORT).show()
            }
    }

    private fun confirmClearDownloads() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Clear download history?")
            .setMessage("This removes the list only. Files already saved stay in Downloads.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear") { _, _ ->
                DownloadStore.clear()
                renderDownloadsList()
            }
            .show()
    }

    private fun showDownloadActions(entry: DownloadStore.Entry) {
        val actions = mutableListOf<SafariActionSheet.Action>()
        if (entry.status == DownloadStore.STATUS_COMPLETED) {
            actions += SafariActionSheet.Action(
                label = "Open",
                iconRes = R.drawable.ic_safari_eye
            ) { openDownloadEntry(entry) }
            actions += SafariActionSheet.Action(
                label = "Share",
                iconRes = R.drawable.ic_safari_share
            ) { shareDownloadEntry(entry) }
        }
        actions += SafariActionSheet.Action(
            label = "Delete",
            iconRes = R.drawable.ic_safari_trash,
            tint = 0xFFFF453A.toInt(),
            destructive = true
        ) { confirmDeleteDownload(entry) }
        SafariActionSheet(titleText = entry.name, actions = actions)
            .show(supportFragmentManager, "download_actions")
    }

    private fun downloadContentUri(entry: DownloadStore.Entry): Uri? {
        entry.uri?.let { raw ->
            if (raw.startsWith("content://")) return Uri.parse(raw)
            if (raw.startsWith("file://")) {
                val path = runCatching { Uri.parse(raw).path }.getOrNull()
                if (!path.isNullOrBlank()) {
                    fileUri(File(path))?.let { return it }
                }
            }
        }
        entry.path?.let { path ->
            fileUri(File(path))?.let { return it }
        }
        return null
    }

    private fun fileUri(file: File): Uri? {
        if (!file.exists()) return null
        return runCatching {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        }.getOrNull()
    }

    private fun openDownloadEntry(entry: DownloadStore.Entry) {
        if (entry.status == DownloadStore.STATUS_DOWNLOADING) {
            Toast.makeText(this, "Still downloading…", Toast.LENGTH_SHORT).show()
            return
        }
        if (entry.status == DownloadStore.STATUS_FAILED) {
            Toast.makeText(this, "This download failed", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = downloadContentUri(entry)
        if (uri == null) {
            Toast.makeText(this, "File not found in Downloads", Toast.LENGTH_SHORT).show()
            return
        }
        val mime = entry.mime.ifBlank { "*/*" }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(this, "No app can open this file", Toast.LENGTH_SHORT).show()
            }
    }

    private fun shareDownloadEntry(entry: DownloadStore.Entry) {
        val uri = downloadContentUri(entry)
        if (uri == null) {
            Toast.makeText(this, "File not found in Downloads", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = entry.mime.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(intent, entry.name)) }
            .onFailure {
                Toast.makeText(this, "No app can share this file", Toast.LENGTH_SHORT).show()
            }
    }

    private fun confirmDeleteDownload(entry: DownloadStore.Entry) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete download?")
            .setMessage(entry.name)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> deleteDownloadEntry(entry) }
            .show()
    }

    private fun deleteDownloadEntry(entry: DownloadStore.Entry) {
        try {
            val dmId = entry.dmId
            if (dmId != null) {
                (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).remove(dmId)
            } else {
                entry.uri?.takeIf { it.startsWith("content://") }?.let { raw ->
                    runCatching { contentResolver.delete(Uri.parse(raw), null, null) }
                }
                entry.path?.let { path ->
                    runCatching { File(path).delete() }
                }
            }
        } catch (_: Throwable) {
            // The file may already be gone; still drop it from history.
        }
        DownloadStore.remove(entry.id)
        renderDownloadsList()
    }

    private fun syncHttpDownloadStatuses() {
        val pending = DownloadStore.all().filter { it.dmId != null }
        if (pending.isEmpty()) return
        Thread {
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            var changed = false
            for (entry in pending) {
                val id = entry.dmId ?: continue
                val cursor = runCatching {
                    manager.query(DownloadManager.Query().setFilterById(id))
                }.getOrNull() ?: continue
                cursor.use {
                    if (!it.moveToFirst()) return@use
                    val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    val size = it.getLong(
                        it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    )
                    val localUri = it.getString(
                        it.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)
                    )
                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            DownloadStore.updateByDmId(
                                id,
                                DownloadStore.STATUS_COMPLETED,
                                size,
                                localUri
                            )
                            changed = true
                        }
                        DownloadManager.STATUS_FAILED -> {
                            DownloadStore.updateByDmId(
                                id,
                                DownloadStore.STATUS_FAILED,
                                0L,
                                null
                            )
                            changed = true
                        }
                    }
                }
            }
            if (changed) {
                runOnUiThread {
                    if (isDownloadsOpen) renderDownloadsList()
                }
            }
        }.start()
    }

    private fun openVpnSheet() {
        VpnBottomSheet { enable ->
            if (enable) requestAndStartVpn() else stopVpnService()
        }.show(supportFragmentManager, "vpn_sheet")
    }

    private fun requestAndStartVpn() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            startVpnService()
        }
    }

    private fun startVpnService() {
        val intent = Intent(this, OreoXVpnService::class.java).apply {
            action = OreoXVpnService.ACTION_CONNECT
        }
        ContextCompat.startForegroundService(this, intent)
        binding.rootContainer.postDelayed({ updateStatusSummaries() }, 300)
    }

    private fun stopVpnService() {
        val intent = Intent(this, OreoXVpnService::class.java).apply {
            action = OreoXVpnService.ACTION_DISCONNECT
        }
        startService(intent)
        binding.rootContainer.postDelayed({ updateStatusSummaries() }, 300)
    }

    private fun showKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etAddressEdit.windowToken, 0)
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) {
            updateStatusSummaries()
        }
    }

    override fun onDestroy() {
        for (tab in tabs) {
            tab.webView.stopLoading()
            tab.webView.destroy()
        }
        tabs.clear()
        blobTargets.values.forEach { it.file.delete() }
        blobTargets.clear()
        super.onDestroy()
    }

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Version/17.4 Safari/605.1.15"

        private const val SCROLL_OBSERVER_JS = """
            (function() {
              if (window.__oreoxScrollBridge) return;
              window.__oreoxScrollBridge = true;
              var lastY = -1;
              var lastBottom = false;
              function report() {
                var doc = document.documentElement;
                var body = document.body;
                var y = Math.max(0, Math.round(
                  window.scrollY ||
                  doc.scrollTop ||
                  (body ? body.scrollTop : 0) || 0
                ));
                var scrollHeight = Math.max(
                  doc.scrollHeight,
                  body ? body.scrollHeight : 0
                );
                var viewport = window.innerHeight || doc.clientHeight || 0;
                var maxScroll = Math.max(0, scrollHeight - viewport);
                var atBottom = y >= maxScroll - 2;
                if (y !== lastY || atBottom !== lastBottom) {
                  lastY = y;
                  lastBottom = atBottom;
                  if (window.OreoXScroll) window.OreoXScroll.onScroll(y, atBottom);
                }
              }
              window.addEventListener('scroll', function() {
                window.requestAnimationFrame(report);
              }, { passive: true });
              window.addEventListener('resize', report, { passive: true });
              window.addEventListener('pageshow', report, { passive: true });
              report();

              function editableTarget(t) {
                if (!t || !t.tagName) return false;
                var tag = t.tagName.toLowerCase();
                var role = t.getAttribute ? t.getAttribute('role') : null;
                return tag === 'input' || tag === 'textarea' || tag === 'select' ||
                  t.isContentEditable === true || role === 'textbox';
              }
              document.addEventListener('focusin', function(e) {
                if (editableTarget(e.target) && window.OreoXScroll) {
                  window.OreoXScroll.onEditableFocus(true);
                }
              }, true);
              document.addEventListener('focusout', function() {
                setTimeout(function() {
                  if (window.OreoXScroll) {
                    window.OreoXScroll.onEditableFocus(
                      editableTarget(document.activeElement)
                    );
                  }
                }, 120);
              }, true);
              window.addEventListener('pageshow', function() {
                if (window.OreoXScroll) {
                  window.OreoXScroll.onEditableFocus(
                    editableTarget(document.activeElement)
                  );
                }
              }, { passive: true });
            })();
        """

        private const val BLOB_HELPER_JS = """
            (function() {
              window.__oreoxStartBlob = function(token, url) {
                if (!window.fetch || !window.btoa || !window.OreoXDownload) {
                  if (window.OreoXDownload) window.OreoXDownload.fail(token, 'Blob API unavailable');
                  return;
                }
                fetch(url).then(function(response) {
                  if (!response.ok) throw new Error('HTTP ' + response.status);
                  return response.blob();
                }).then(function(blob) {
                  if (!blob.stream) throw new Error('Stream API unavailable');
                  var reader = blob.stream().getReader();
                  function pump() {
                    return reader.read().then(function(result) {
                      if (result.done) {
                        window.OreoXDownload.finish(token, blob.type || '');
                        return;
                      }
                      var bytes = result.value;
                      var binary = '';
                      var step = 0x8000;
                      for (var i = 0; i < bytes.length; i += step) {
                        binary += String.fromCharCode.apply(null, bytes.subarray(i, i + step));
                      }
                      window.OreoXDownload.append(token, window.btoa(binary));
                      return pump();
                    });
                  }
                  return pump();
                }).catch(function(error) {
                  if (window.OreoXDownload) window.OreoXDownload.fail(token, String(error));
                });
              };

              document.addEventListener('click', function(event) {
                var node = event.target;
                while (node && node.tagName !== 'A') node = node.parentElement;
                if (!node || !node.hasAttribute('download')) return;
                var href = node.getAttribute('href') || '';
                if (href.indexOf('blob:') !== 0 && href.indexOf('data:') !== 0) return;
                event.preventDefault();
                event.stopPropagation();
                if (window.OreoXDownload) {
                  window.OreoXDownload.begin(node.href, node.getAttribute('download') || '');
                }
              }, true);
            })();
        """
    }
}
