package com.oreox.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import android.view.ViewGroup.MarginLayoutParams
import com.oreox.browser.databinding.ActivityMainBinding
import java.net.URLEncoder
import java.util.UUID

class MainActivity : AppCompatActivity() {

    data class FavoriteItem(
        val label: String,
        val icon: Icons.Name,
        val url: String
    )

    data class BrowserTab(
        val id: String = UUID.randomUUID().toString(),
        val webView: WebView,
        var currentUrl: String = "",
        var title: String = "Start Page"
    )

    private lateinit var binding: ActivityMainBinding
    private val tabs = mutableListOf<BrowserTab>()
    private var activeTabIndex = 0
    private var isEditingAddress = false
    private var isTabSwitcherOpen = false

    private val favorites = listOf(
        FavoriteItem("Aurora", Icons.Name.AURORA, "https://www.google.com/"),
        FavoriteItem("Notes", Icons.Name.NOTES, "https://keep.google.com"),
        FavoriteItem("Maps", Icons.Name.MAPS, "https://maps.google.com"),
        FavoriteItem("Music", Icons.Name.MUSIC, "https://music.youtube.com"),
        FavoriteItem("Games", Icons.Name.GAMES, "https://www.crazygames.com"),
        FavoriteItem("Mail", Icons.Name.MAIL, "https://mail.google.com"),
        FavoriteItem("Video", Icons.Name.VIDEO, "https://www.youtube.com"),
        FavoriteItem("Shop", Icons.Name.SHOP, "https://www.amazon.com")
    )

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
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        configureGlassSurfaces()
        populateFavoritesGrid()
        setupControls()
        setupBackHandler()

        val initialUrl = intent?.dataString ?: ""
        createNewTab(initialUrl)
        updateStatusSummaries()
    }

    private fun applyEdgeToEdgeInsets() {
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            val navBottom = sys.bottom

            binding.startPageScroll.setPadding(
                (20 * density).toInt(),
                sys.top + (20 * density).toInt(),
                (20 * density).toInt(),
                navBottom + (92 * density).toInt()
            )
            binding.webViewContainer.setPadding(
                0,
                sys.top,
                0,
                navBottom + (66 * density).toInt()
            )
            binding.floatingBottomBar.updateLayoutParams<MarginLayoutParams> {
                bottomMargin = navBottom + (12 * density).toInt()
            }
            binding.suggestionsPanel.updateLayoutParams<MarginLayoutParams> {
                bottomMargin = navBottom + (68 * density).toInt()
            }
            binding.tabSwitcherOverlay.setPadding(0, sys.top, 0, navBottom)
            insets
        }
    }

    private fun configureGlassSurfaces() {
        binding.btnBackGlass.isPill = true
        binding.btnBackGlass.frostedDarkBase = true
        binding.btnForwardGlass.isPill = true
        binding.btnForwardGlass.frostedDarkBase = true
        binding.addressPillGlass.isPill = true
        binding.addressPillGlass.frostedDarkBase = true
        binding.btnTabsGlass.isPill = true
        binding.btnTabsGlass.frostedDarkBase = true
        binding.btnNewTabGlass.isPill = true
        binding.btnNewTabGlass.frostedDarkBase = true
        binding.btnDoneTabsGlass.isPill = true
        binding.btnDoneTabsGlass.frostedDarkBase = true

        binding.cardPrivacyReport.cornerRadiusDp = 26f
        binding.cardVpnShield.cornerRadiusDp = 26f
        binding.suggestionsPanel.cornerRadiusDp = 24f
        binding.suggestionsPanel.frostedDarkBase = true
        binding.suggestionsPanel.pressable = false
        binding.chipPrivacyIcon.cornerRadiusDp = 12f
        binding.chipPrivacyIcon.pressable = false
        binding.chipVpnIcon.cornerRadiusDp = 12f
        binding.chipVpnIcon.pressable = false
    }

    private fun populateFavoritesGrid() {
        val density = resources.displayMetrics.density
        binding.favoritesGrid.removeAllViews()

        for (fav in favorites) {
            val itemContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, (8 * density).toInt(), 0, (12 * density).toInt())
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
            }

            val tile = GlassSurfaceView(this).apply {
                cornerRadiusDp = 18f
                layoutParams = LinearLayout.LayoutParams(
                    (64 * density).toInt(),
                    (64 * density).toInt()
                )
            }

            val iconView = ImageView(this).apply {
                val pad = (18 * density).toInt()
                setPadding(pad, pad, pad, pad)
                Icons.apply(this, fav.icon, ThemeTokens.TEXT_PRIMARY)
            }
            tile.addView(iconView)

            val label = TextView(this).apply {
                text = fav.label
                textSize = 12f
                setTextColor(ThemeTokens.TEXT_SECONDARY)
                gravity = Gravity.CENTER
                setPadding(0, (6 * density).toInt(), 0, 0)
            }

            itemContainer.addView(tile)
            itemContainer.addView(label)

            tile.setOnClickListener {
                navigateCurrentTab(fav.url, isForwardNav = true)
            }

            binding.favoritesGrid.addView(itemContainer)
        }
    }

    private fun setupControls() {
        binding.cardPrivacyReport.setOnClickListener { openPrivacySettings() }
        binding.btnShieldQuick.setOnClickListener { openPrivacySettings() }
        binding.cardVpnShield.setOnClickListener { openVpnSheet() }

        binding.btnBackGlass.setOnClickListener {
            val tab = currentTab() ?: return@setOnClickListener
            if (tab.webView.canGoBack()) {
                animatePageTransition(forward = false)
                tab.webView.goBack()
            } else if (tab.currentUrl.isNotEmpty()) {
                animatePageTransition(forward = false)
                showStartPageForCurrentTab()
            }
        }

        binding.btnForwardGlass.setOnClickListener {
            val tab = currentTab() ?: return@setOnClickListener
            if (tab.webView.canGoForward()) {
                animatePageTransition(forward = true)
                tab.webView.goForward()
            }
        }

        binding.addressPillGlass.setOnClickListener {
            if (!isEditingAddress) enterAddressEditMode()
        }
        binding.editBackdropScrim.setOnClickListener {
            if (isEditingAddress) exitAddressEditMode()
        }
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

        binding.btnTabsGlass.setOnClickListener { openTabSwitcher() }
        binding.btnDoneTabsGlass.setOnClickListener { closeTabSwitcher() }
        binding.btnNewTabGlass.setOnClickListener {
            createNewTab("")
            closeTabSwitcher()
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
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

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebViewForTab(): WebView {
        return WebView(this).apply {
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
                    if (tab == currentTab()) {
                        updateAddressPillDisplay()
                        updateNavButtonsState()
                    }
                }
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
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeTabIndex = index
        val tab = tabs[index]
        binding.webViewContainer.removeAllViews()
        binding.webViewContainer.addView(tab.webView)

        if (tab.currentUrl.isBlank()) {
            binding.webViewContainer.visibility = View.GONE
            binding.startPageScroll.visibility = View.VISIBLE
        } else {
            binding.startPageScroll.visibility = View.GONE
            binding.webViewContainer.visibility = View.VISIBLE
        }

        binding.tvTabCount.text = tabs.size.toString()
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
    }

    private fun showStartPageForCurrentTab() {
        val tab = currentTab() ?: return
        tab.currentUrl = ""
        tab.title = "Start Page"
        binding.webViewContainer.visibility = View.GONE
        binding.startPageScroll.visibility = View.VISIBLE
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
        return when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> "https://www.google.com/search?q=${URLEncoder.encode(input, "UTF-8")}"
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
            Icons.apply(binding.ivPillIcon, Icons.Name.COMPASS, ThemeTokens.TEXT_SECONDARY)
            binding.tvAddressDisplay.text = "Search or URL"
            binding.tvAddressDisplay.setTextColor(ThemeTokens.TEXT_SECONDARY)
        } else {
            Icons.apply(binding.ivPillIcon, Icons.Name.LOCK, ThemeTokens.TEXT_PRIMARY)
            binding.tvAddressDisplay.text = hostOrFallback(url)
            binding.tvAddressDisplay.setTextColor(ThemeTokens.TEXT_PRIMARY)
        }
    }

    private fun updateNavButtonsState() {
        val tab = currentTab()
        val canBack = tab != null && (tab.webView.canGoBack() || tab.currentUrl.isNotBlank())
        val canForward = tab != null && tab.webView.canGoForward()

        binding.btnBackGlass.alpha = 1f
        binding.btnBackGlass.isEnabled = canBack
        binding.ivBack.alpha = if (canBack) 1f else 0.35f

        binding.btnForwardGlass.alpha = 1f
        binding.btnForwardGlass.isEnabled = canForward
        binding.ivForward.alpha = if (canForward) 1f else 0.35f
    }

    private fun updatePillProgress(progress: Int) {
        val line = binding.pillProgressLine
        if (progress in 1..99) {
            line.visibility = View.VISIBLE
            line.alpha = 1f
            line.scaleX = progress / 100f
        } else {
            line.scaleX = 1f
            line.animate().alpha(0f).setDuration(250L).withEndAction {
                line.visibility = View.GONE
            }.start()
        }
    }

    private fun enterAddressEditMode() {
        isEditingAddress = true
        binding.addressPillGlass.isFocusRingActive = true
        binding.tvAddressDisplay.visibility = View.GONE
        binding.btnShieldQuick.visibility = View.GONE
        binding.btnClearAddress.visibility = View.VISIBLE
        binding.etAddressEdit.visibility = View.VISIBLE
        binding.etAddressEdit.setText(currentTab()?.currentUrl.orEmpty())
        binding.etAddressEdit.requestFocus()
        binding.etAddressEdit.selectAll()

        val hideViews = listOf(binding.btnBackGlass, binding.btnForwardGlass, binding.btnTabsGlass)
        val dur = if (ThemeTokens.isReducedMotion(this)) 0L else 220L
        for (v in hideViews) {
            v.animate().alpha(0f).scaleX(0.5f).scaleY(0.5f).setDuration(dur).withEndAction {
                v.visibility = View.GONE
            }.start()
        }

        binding.editBackdropScrim.visibility = View.VISIBLE
        if (!ThemeTokens.isReducedMotion(this)) {
            binding.editBackdropScrim.alpha = 0f
            binding.editBackdropScrim.animate().alpha(1f).setDuration(220L).start()
            binding.pageViewport.animate().scaleX(0.95f).scaleY(0.95f).alpha(0.25f)
                .setDuration(260L).setInterpolator(ThemeTokens.STANDARD_EASE).start()
        }

        showKeyboard(binding.etAddressEdit)
        updateSuggestions(binding.etAddressEdit.text.toString())
        binding.suggestionsPanel.visibility = View.VISIBLE
        if (!ThemeTokens.isReducedMotion(this)) {
            binding.suggestionsPanel.alpha = 0f
            binding.suggestionsPanel.translationY = 40f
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
        binding.addressPillGlass.isFocusRingActive = false
        binding.etAddressEdit.visibility = View.GONE
        binding.btnClearAddress.visibility = View.GONE
        binding.tvAddressDisplay.visibility = View.VISIBLE
        binding.btnShieldQuick.visibility = View.VISIBLE
        binding.suggestionsPanel.visibility = View.GONE
        binding.editBackdropScrim.visibility = View.GONE
        hideKeyboard()

        if (!ThemeTokens.isReducedMotion(this)) {
            binding.pageViewport.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(240L).setInterpolator(ThemeTokens.STANDARD_EASE).start()
        } else {
            binding.pageViewport.scaleX = 1f
            binding.pageViewport.scaleY = 1f
            binding.pageViewport.alpha = 1f
        }

        val showViews = listOf(binding.btnBackGlass, binding.btnForwardGlass, binding.btnTabsGlass)
        val dur = if (ThemeTokens.isReducedMotion(this)) 0L else 240L
        for (v in showViews) {
            v.visibility = View.VISIBLE
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(dur)
                .setInterpolator(ThemeTokens.SPRING_EASE).start()
        }
    }

    private fun updateSuggestions(query: String) {
        val container = binding.suggestionsContainer
        container.removeAllViews()
        val trimmed = query.trim()

        if (trimmed.isNotEmpty()) {
            addSuggestionRow(Icons.Name.SEARCH, "Search Google for \"$trimmed\"") {
                exitAddressEditMode()
                navigateCurrentTab(resolveUrlOrSearch(trimmed), isForwardNav = true)
            }
        }

        val matching = if (trimmed.isEmpty()) {
            favorites.take(4)
        } else {
            favorites.filter {
                it.label.contains(trimmed, ignoreCase = true) ||
                    it.url.contains(trimmed, ignoreCase = true)
            }.take(4)
        }

        for (fav in matching) {
            addSuggestionRow(fav.icon, "${fav.label} — ${hostOrFallback(fav.url)}") {
                exitAddressEditMode()
                navigateCurrentTab(fav.url, isForwardNav = true)
            }
        }
    }

    private fun addSuggestionRow(icon: Icons.Name, text: String, onClick: () -> Unit) {
        val density = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt())
            setOnClickListener { onClick() }
        }
        val iv = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams((22 * density).toInt(), (22 * density).toInt())
            Icons.apply(this, icon, ThemeTokens.TEXT_PRIMARY)
        }
        val tv = TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(ThemeTokens.TEXT_PRIMARY)
            setPadding((12 * density).toInt(), 0, 0, 0)
        }
        row.addView(iv)
        row.addView(tv)
        binding.suggestionsContainer.addView(row)
    }

    private fun openTabSwitcher() {
        if (isEditingAddress) exitAddressEditMode()
        isTabSwitcherOpen = true
        populateTabSwitcherGrid()

        val dur = if (ThemeTokens.isReducedMotion(this)) 0L else ThemeTokens.DURATION_STANDARD_MS
        binding.pageViewport.animate()
            .scaleX(0.86f)
            .scaleY(0.86f)
            .alpha(0.35f)
            .setDuration(dur)
            .setInterpolator(ThemeTokens.STANDARD_EASE)
            .start()

        binding.tabSwitcherOverlay.visibility = View.VISIBLE
        binding.tabSwitcherOverlay.alpha = 0f
        binding.tabSwitcherOverlay.animate().alpha(1f).setDuration(220L).start()
    }

    private fun closeTabSwitcher() {
        isTabSwitcherOpen = false
        val dur = if (ThemeTokens.isReducedMotion(this)) 0L else ThemeTokens.DURATION_STANDARD_MS
        binding.pageViewport.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(dur)
            .setInterpolator(ThemeTokens.STANDARD_EASE)
            .start()

        binding.tabSwitcherOverlay.animate().alpha(0f).setDuration(200L).withEndAction {
            binding.tabSwitcherOverlay.visibility = View.GONE
        }.start()
    }

    private fun populateTabSwitcherGrid() {
        val density = resources.displayMetrics.density
        binding.tabsGrid.removeAllViews()
        val reducedMotion = ThemeTokens.isReducedMotion(this)

        tabs.forEachIndexed { index, tab ->
            val card = GlassSurfaceView(this).apply {
                cornerRadiusDp = 26f
                frostedDarkBase = true
                isFocusRingActive = (index == activeTabIndex)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (170 * density).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    val m = (6 * density).toInt()
                    setMargins(m, m, m, m)
                }
            }

            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding((12 * density).toInt(), (12 * density).toInt(), (12 * density).toInt(), (12 * density).toInt())
            }

            val closeBtn = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams((22 * density).toInt(), (22 * density).toInt()).apply {
                    gravity = Gravity.END
                }
                Icons.apply(this, Icons.Name.CLOSE, ThemeTokens.TEXT_SECONDARY)
                setOnClickListener {
                    if (reducedMotion) {
                        closeTab(index)
                        populateTabSwitcherGrid()
                    } else {
                        card.animate().scaleX(0.7f).scaleY(0.7f).alpha(0f).setDuration(180L)
                            .withEndAction {
                                closeTab(index)
                                populateTabSwitcherGrid()
                            }.start()
                    }
                }
            }

            val glyph = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams((54 * density).toInt(), (54 * density).toInt()).apply {
                    topMargin = (8 * density).toInt()
                }
                val iconName = if (tab.currentUrl.isBlank()) Icons.Name.COMPASS else Icons.Name.GLOBE
                Icons.apply(this, iconName, ThemeTokens.TEXT_PRIMARY)
            }

            val titleTv = TextView(this).apply {
                text = tab.title
                textSize = 13f
                maxLines = 1
                gravity = Gravity.CENTER
                setTextColor(ThemeTokens.TEXT_PRIMARY)
                setPadding(0, (12 * density).toInt(), 0, 0)
            }

            inner.addView(closeBtn)
            inner.addView(glyph)
            inner.addView(titleTv)
            card.addView(inner)

            card.setOnClickListener {
                switchToTab(index)
                closeTabSwitcher()
            }

            if (!reducedMotion) {
                card.alpha = 0f
                card.translationY = 60f * density
                card.scaleX = 0.8f
                card.scaleY = 0.8f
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

    private fun animatePageTransition(forward: Boolean) {
        if (ThemeTokens.isReducedMotion(this)) return
        val offset = 34f * resources.displayMetrics.density * if (forward) 1f else -1f
        binding.pageViewport.translationX = offset
        binding.pageViewport.alpha = 0.5f
        binding.pageViewport.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(320L)
            .setInterpolator(ThemeTokens.STANDARD_EASE)
            .start()
    }

    private fun openPrivacySettings() {
        PrivacySettingsBottomSheet {
            updateStatusSummaries()
        }.show(supportFragmentManager, "privacy_sheet")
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

    private fun updateStatusSummaries() {
        val total = BlockingPreferences.getTotalBlockedAll()
        val session = BlockingPreferences.getSessionBlockedAll()
        binding.tvStartPrivacySummary.text =
            "Session: $session blocked • Total: $total blocked"

        val shieldColor = if (BlockingPreferences.adBlockerEnabled) {
            R.color.oreo_green
        } else {
            R.color.oreo_text_muted
        }
        binding.btnShieldQuick.setColorFilter(ContextCompat.getColor(this, shieldColor))

        if (OreoXVpnService.isRunning) {
            binding.tvStartVpnSummary.text = "Connected (DNS Shield 1.1.1.1 / 9.9.9.9)"
            binding.ivStartVpnIcon.setColorFilter(ContextCompat.getColor(this, R.color.oreo_green))
        } else {
            binding.tvStartVpnSummary.text = "Tap to connect DNS Shield or VPNGate"
            binding.ivStartVpnIcon.setColorFilter(ContextCompat.getColor(this, R.color.oreo_text))
        }
    }

    private fun showKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etAddressEdit.windowToken, 0)
    }

    override fun onDestroy() {
        for (tab in tabs) {
            tab.webView.stopLoading()
            tab.webView.destroy()
        }
        tabs.clear()
        super.onDestroy()
    }
}
