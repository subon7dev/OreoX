package com.oreox.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Lightweight host-based Ad & Popup Blocker for OreoX.
 */
object AdBlocker {

    private val emptyStream = ByteArrayInputStream(ByteArray(0))

    private val blockedHosts: HashSet<String> = hashSetOf(
        // Major Ad Networks & Trackers
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "googletagmanager.com",
        "googletagservices.com",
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
        "zedo.com",
        "bidswitch.net",
        "smartadserver.com",
        "yieldmo.com",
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
        "facebook.net",
        "connect.facebook.net",
        "pixel.facebook.com",
        "ads.twitter.com",
        "analytics.twitter.com",
        "ads.yahoo.com",
        "analytics.yahoo.com",
        "bat.bing.com",
        "yandex.ru"
    )

    fun isAdHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = Uri.parse(url).host?.lowercase() ?: return false
        var current = host
        while (current.contains('.')) {
            if (blockedHosts.contains(current)) return true
            current = current.substringAfter('.')
        }
        return false
    }

    fun createEmptyResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", emptyStream)
    }

    /**
     * Injected into pages to neutralize window.open popups and hide common ad containers.
     */
    const val ANTI_POPUP_AND_COSMETIC_JS = """
        (function() {
            window.open = function() { return null; };
            const selectors = [
                'ins.adsbygoogle',
                '[id*="google_ads"]',
                '[class*="ad-banner"]',
                '[class*="ad_banner"]',
                '[id*="taboola"]',
                '[id*="outbrain"]',
                '.popup-overlay',
                '.ad-container'
            ];
            try {
                const style = document.createElement('style');
                style.textContent = selectors.join(',') + ' { display: none !important; visibility: hidden !important; }';
                (document.head || document.documentElement).appendChild(style);
            } catch (e) {}
        })();
    """
}
