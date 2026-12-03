package com.oreox.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Lightweight, thread-safe Ad, Tracker, Popup & Cosmetic Blocker for OreoX.
 */
object AdBlocker {

    enum class BlockCategory {
        NONE,
        AD,
        TRACKER
    }

    private val adHosts: HashSet<String> = hashSetOf(
        // Major Ad Networks
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "ads.google.com",
        "admob.com",
        "adnxs.com",
        "adsrvr.org",
        "advertising.com",
        "amazon-adsystem.com",
        "criteo.com",
        "criteo.net",
        "outbrain.com",
        "taboola.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "media.net",
        "revcontent.com",
        "mgid.com",
        "adroll.com",
        "sharethrough.com",
        "triplelift.com",
        "indexexchange.com",
        "33across.com",
        "sovrn.com",
        "inmobi.com",
        "vungle.com",
        "unityads.unity3d.com",
        "applovin.com",
        "ironsrc.com",
        "bidswitch.net",
        "smartadserver.com",
        "yieldmo.com",
        "zedo.com",
        // Popup & Redirect Ad Networks
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adsterra.com",
        "adsterratools.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "clickadu.com",
        "hilltopads.net",
        "admaven.com",
        "adf.ly",
        "ouo.io",
        "bc.vc",
        "ads.twitter.com",
        "ads.yahoo.com"
    )

    private val trackerHosts: HashSet<String> = hashSetOf(
        "googletagmanager.com",
        "googletagservices.com",
        "moatads.com",
        "scorecardresearch.com",
        "quantserve.com",
        "chartbeat.com",
        "hotjar.com",
        "mixpanel.com",
        "segment.io",
        "amplitude.com",
        "appsflyer.com",
        "adjust.com",
        "branch.io",
        "flurry.com",
        "connect.facebook.net",
        "pixel.facebook.com",
        "analytics.twitter.com",
        "analytics.yahoo.com",
        "bat.bing.com",
        "mc.yandex.ru"
    )

    /**
     * Safely parses host and checks exact + parent subdomain matches (case-insensitive).
     */
    fun classifyUrl(url: String?): BlockCategory {
        if (!BlockingPreferences.adBlockerEnabled) return BlockCategory.NONE
        val host = extractHost(url) ?: return BlockCategory.NONE

        var current = host
        while (current.contains('.')) {
            if (adHosts.contains(current)) return BlockCategory.AD
            if (trackerHosts.contains(current)) return BlockCategory.TRACKER
            current = current.substringAfter('.')
        }
        return BlockCategory.NONE
    }

    fun isAdHost(url: String?): Boolean = classifyUrl(url) != BlockCategory.NONE

    private fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            val uri = Uri.parse(url.trim())
            val scheme = uri.scheme?.lowercase(Locale.US)
            if (scheme != null && scheme != "http" && scheme != "https") return null
            uri.host?.lowercase(Locale.US)?.trimEnd('.')
        }.getOrNull()
    }

    /**
     * Always creates a fresh InputStream so a consumed stream is never reused.
     */
    fun createEmptyResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    /**
     * Neutralizes window.open() popups when Popup Blocker is enabled.
     */
    const val POPUP_GUARD_JS = """
        (function() {
            if (window.__oreoXPopupGuard) return;
            window.__oreoXPopupGuard = true;
            window.open = function() { return null; };
        })();
    """

    /**
     * Lightweight CSS + throttled MutationObserver cosmetic filtering.
     * Targets common ad containers without hiding legitimate content.
     */
    const val COSMETIC_FILTER_JS = """
        (function() {
            if (window.__oreoXCosmeticInjected) return;
            window.__oreoXCosmeticInjected = true;

            const selectors = [
                'ins.adsbygoogle',
                '[id^="google_ads_iframe"]',
                '[id^="div-gpt-ad"]',
                '.adsbygoogle',
                '.ad-banner',
                '.ad_banner',
                '.ad-container',
                '.ad-wrapper',
                '.sponsored-ad',
                '#taboola-below-article-thumbnails',
                '[id*="taboola-"]',
                '.OUTBRAIN',
                '[data-widget-id*="outbrain"]',
                '.popup-overlay',
                '.ad-modal-overlay'
            ];

            function injectStyles() {
                if (document.getElementById('oreox-cosmetic-style')) return;
                const style = document.createElement('style');
                style.id = 'oreox-cosmetic-style';
                style.textContent = selectors.join(',') +
                    ' { display: none !important; visibility: hidden !important; height: 0 !important; min-height: 0 !important; }';
                (document.head || document.documentElement).appendChild(style);
            }

            function hideDynamicAds() {
                try {
                    const nodes = document.querySelectorAll(selectors.join(','));
                    for (let i = 0; i < nodes.length; i++) {
                        nodes[i].style.setProperty('display', 'none', 'important');
                    }
                } catch (e) {}
            }

            injectStyles();
            hideDynamicAds();

            let scheduled = false;
            if (typeof MutationObserver !== 'undefined' && document.documentElement) {
                const observer = new MutationObserver(function() {
                    if (scheduled) return;
                    scheduled = true;
                    requestAnimationFrame(function() {
                        scheduled = false;
                        hideDynamicAds();
                    });
                });
                observer.observe(document.documentElement, { childList: true, subtree: true });
            }
        })();
    """
}
