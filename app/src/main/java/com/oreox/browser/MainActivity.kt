package com.oreox.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.oreox.browser.databinding.ActivityMainBinding
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val tabs = mutableListOf<WebView>()
    private var activeTabIndex = 0
    private var blockedCount = 0
    private var adBlockEnabled = true
    private var desktopMode = false

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpnService()
        } else {
            Toast.makeText(this, "VPN permission denied", Toast.LENGTH_SHORT).show()
            updateVpnButtonColor()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupControls()
        setupBackHandler()

        val initialUrl = intent?.dataString ?: HOME_URL
        createNewTab(initialUrl)
    }

    private fun setupControls() {
        binding.etUrl.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                loadInput(binding.etUrl.text.toString())
                hideKeyboard()
                true
            } else {
                false
            }
        }

        binding.btnVpn.setOnClickListener {
            VpnBottomSheet { enable ->
                if (enable) requestAndStartVpn() else stopVpnService()
            }.show(supportFragmentManager, "vpn_sheet")
        }

        binding.btnAdShield.setOnClickListener {
            adBlockEnabled = !adBlockEnabled
            val state = if (adBlockEnabled) "ON" else "OFF"
            Toast.makeText(this, "Ad & Popup Blocker: $state", Toast.LENGTH_SHORT).show()
            val color = if (adBlockEnabled) R.color.oreo_green else R.color.oreo_text_muted
            binding.tvBlockedCount.setTextColor(ContextCompat.getColor(this, color))
        }

        binding.btnRefresh.setOnClickListener { currentWebView()?.reload() }
        binding.btnBack.setOnClickListener {
            currentWebView()?.let { if (it.canGoBack()) it.goBack() }
        }
        binding.btnForward.setOnClickListener {
            currentWebView()?.let { if (it.canGoForward()) it.goForward() }
        }
        binding.btnHome.setOnClickListener { currentWebView()?.loadUrl(HOME_URL) }
        binding.btnTabs.setOnClickListener { showTabsDialog() }
        binding.btnMore.setOnClickListener { showMoreMenu(it) }

        updateVpnButtonColor()
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = currentWebView()
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else if (tabs.size > 1) {
                    closeTab(activeTabIndex)
                } else {
                    finish()
                }
            }
        })
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createNewTab(url: String) {
        val webView = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                // Strict Popup Blocking
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                safeBrowsingEnabled = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()
                    if (adBlockEnabled && AdBlocker.isAdHost(reqUrl)) {
                        runOnUiThread {
                            blockedCount++
                            binding.tvBlockedCount.text = blockedCount.toString()
                        }
                        return AdBlocker.createEmptyResponse()
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val target = request?.url?.toString() ?: return false
                    if (adBlockEnabled && AdBlocker.isAdHost(target)) {
                        blockedCount++
                        binding.tvBlockedCount.text = blockedCount.toString()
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
                    if (view == currentWebView() && url != null) {
                        binding.etUrl.setText(url)
                        binding.etUrl.setSelection(0)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (adBlockEnabled) {
                        view?.evaluateJavascript(AdBlocker.ANTI_POPUP_AND_COSMETIC_JS, null)
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (view != currentWebView()) return
                    if (newProgress < 100) {
                        binding.progressBar.visibility = View.VISIBLE
                        binding.progressBar.progress = newProgress
                    } else {
                        binding.progressBar.visibility = View.GONE
                    }
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?
                ): Boolean {
                    // Block all popup windows
                    blockedCount++
                    binding.tvBlockedCount.text = blockedCount.toString()
                    return false
                }
            }
        }

        tabs.add(webView)
        switchToTab(tabs.lastIndex)
        webView.loadUrl(url)
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeTabIndex = index
        binding.webViewContainer.removeAllViews()
        val wv = tabs[index]
        binding.webViewContainer.addView(wv)
        binding.etUrl.setText(wv.url ?: "")
        binding.tvTabCount.text = tabs.size.toString()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val wv = tabs.removeAt(index)
        wv.destroy()
        if (tabs.isEmpty()) {
            createNewTab(HOME_URL)
        } else {
            switchToTab(minOf(index, tabs.lastIndex))
        }
    }

    private fun currentWebView(): WebView? = tabs.getOrNull(activeTabIndex)

    private fun loadInput(raw: String) {
        val input = raw.trim()
        if (input.isEmpty()) return
        val targetUrl = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> {
                val encoded = URLEncoder.encode(input, "UTF-8")
                // Google Search with no SafeSearch filter
                "https://www.google.com/search?q=$encoded&safe=off"
            }
        }
        currentWebView()?.loadUrl(targetUrl)
    }

    private fun showTabsDialog() {
        val titles = tabs.mapIndexed { idx, wv ->
            val title = wv.title?.takeIf { it.isNotBlank() } ?: wv.url ?: "New Tab"
            "${idx + 1}. $title"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(titles) { _, which -> switchToTab(which) }
            .setPositiveButton("+ New Tab") { _, _ -> createNewTab(HOME_URL) }
            .setNeutralButton("Close Current") { _, _ -> closeTab(activeTabIndex) }
            .show()
    }

    private fun showMoreMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "New Tab")
        popup.menu.add(0, 2, 1, if (desktopMode) "Mobile Site" else "Desktop Site")
        popup.menu.add(0, 3, 2, "Clear Cache & Cookies")
        popup.menu.add(0, 4, 3, "OreoX VPN & Servers")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> createNewTab(HOME_URL)
                2 -> toggleDesktopMode()
                3 -> clearBrowserData()
                4 -> binding.btnVpn.performClick()
            }
            true
        }
        popup.show()
    }

    private fun toggleDesktopMode() {
        desktopMode = !desktopMode
        currentWebView()?.let { wv ->
            wv.settings.userAgentString = if (desktopMode) DESKTOP_UA else null
            wv.reload()
        }
        Toast.makeText(
            this,
            if (desktopMode) "Desktop Mode ON" else "Mobile Mode ON",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun clearBrowserData() {
        currentWebView()?.clearCache(true)
        currentWebView()?.clearHistory()
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        Toast.makeText(this, "Cache, cookies & history cleared", Toast.LENGTH_SHORT).show()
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
        binding.btnVpn.postDelayed({ updateVpnButtonColor() }, 300)
    }

    private fun stopVpnService() {
        val intent = Intent(this, OreoXVpnService::class.java).apply {
            action = OreoXVpnService.ACTION_DISCONNECT
        }
        startService(intent)
        binding.btnVpn.postDelayed({ updateVpnButtonColor() }, 300)
    }

    private fun updateVpnButtonColor() {
        val colorRes = if (OreoXVpnService.isRunning) R.color.oreo_green else R.color.oreo_text_muted
        binding.btnVpn.setColorFilter(ContextCompat.getColor(this, colorRes))
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etUrl.windowToken, 0)
    }

    companion object {
        // Google with SafeSearch off (no filter)
        private const val HOME_URL = "https://www.google.com/?safe=off"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36"
    }
}
