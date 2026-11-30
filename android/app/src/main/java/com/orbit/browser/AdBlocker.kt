package com.orbit.browser

/**
 * BRAVE MODULE (v1.2.0) — Orbit Shields.
 *
 * Network-level ad/tracker blocker: [shouldBlock] WebView ke request ko
 * server tak jaane se PEHLE drop karta hai (shouldInterceptRequest se).
 *
 * Curated top ad/tracker domains (EasyList-derived core hosts) — sirf pure
 * ad/tracker endpoints, taaki koi legit site na toote. Suffix-match hota hai:
 * "ads.example.doubleclick.net" bhi "doubleclick.net" se block ho jata hai.
 *
 * Privacy: list device me embedded hai — koi list download nahi, koi phone-home.
 */
object AdBlocker {

    private val DOMAINS = setOf(
        // Google ads
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "2mdn.net", "googlecommerce.com",
        // Big ad exchanges / SSPs
        "adnxs.com", "adsrvr.org", "pubmatic.com", "rubiconproject.com",
        "casalemedia.com", "openx.net", "sharethrough.com", "smartadserver.com",
        "bidswitch.net", "spotxchange.com", "teads.tv", "yieldmo.com",
        "yieldlab.net", "improvedigital.com", "indexww.com", "sonobi.com",
        "doubleverify.com", "adsafeprotected.com", "moatads.com", "moatpixel.com",
        // Retargeting / affiliate
        "criteo.com", "criteo.net", "tagular.com", "adroll.com", "outbrain.com",
        "taboola.com", "zergnet.com", "revcontent.com", "mgid.com", "media.net",
        "popads.net", "popcash.net", "propellerads.com", "zedo.com", "adskeeper.com",
        // Analytics / tracking — v2.3.0 expanded for Tor-like "no tracking"
        "google-analytics.com", "analytics.google.com",
        "scorecardresearch.com", "quantserve.com", "imrworldwide.com",
        "nr-data.net", "hotjar.com", "fullstory.com", "clarity.ms",
        "bat.bing.com", "pixel.wp.com", "stats.wp.com", "mc.yandex.ru",
        "heapanalytics.com", "fingerprintjs.com", "deviceatlas.com",
        "mixpanel.com", "amplitude.com", "appsflyer.com", "adjust.com",
        "kochava.com", "branch.io", "crashlytics.com",
        // Social ad pixels (login endpoints NOT blocked — FB/Google login safe)
        "ads-twitter.com", "static.ads-twitter.com", "analytics.twitter.com",
        "ads.linkedin.com", "px.ads.linkedin.com", "ads.pinterest.com",
        // Amazon / misc
        "amazon-adsystem.com", "adsystem.com", "bidr.io", "agkn.com",
        "crwdcntrl.net", "exelator.com", "mathtag.com", "tapad.com",
        "eyeota.net", "bluekai.com", "demdex.net", "omtrdc.net", "everesttech.net",
        "turn.com", "rlcdn.com", "id5-sync.com", "adsco.re", "unityads.unity3d.com",
        "applovin.com", "chartboost.com", "inmobi.com", "mopub.com", "vungle.com",
    )

    /** Trackers alag category — Brave panel me "Ads" aur "Trackers" alag count hote hain. */
    private val TRACKER_DOMAINS = setOf(
        "google-analytics.com", "analytics.google.com",
        "scorecardresearch.com", "quantserve.com", "imrworldwide.com",
        "nr-data.net", "hotjar.com", "fullstory.com", "clarity.ms",
        "bat.bing.com", "pixel.wp.com", "stats.wp.com", "mc.yandex.ru",
        "heapanalytics.com", "fingerprintjs.com", "deviceatlas.com",
        "mixpanel.com", "amplitude.com", "appsflyer.com", "adjust.com",
        "kochava.com", "branch.io", "crashlytics.com", "segment.io", "chartbeat.net",
        "newrelic.com", "moatads.com", "moatpixel.com", "doubleverify.com",
    )

    /** Aggressive level — first-party ad endpoints bhi block (Brave "Aggressive"). */
    private val AGGRESSIVE_DOMAINS = setOf(
        "ads.youtube.com", "adcolony.com", "bannerflow.com", "adform.net",
        "ads-twitter.com", "analytics.twitter.com", "pixel.quantserve.com",
        "googletagmanager.com",  // GTM kaifiyat break kar sakta hai — strict mode me band
    )
    private val AGGRESSIVE_PATHS = listOf(
        "/ads/", "/ad_iframe", "/banner/ads", "/get_ad?", "&ad_unit=",
    )

    // HOT-PATCH channel (RemoteConfig) — ota/hotfix.json se aaye live domains.
    // active set rebuild sirf yahan hota hai — shouldBlock hot path par koi
    // allocation nahi (har WebView request isse guzarta hai).
    @Volatile
    private var activeDomains: Set<String> = DOMAINS

    /** Live shields update — dev ota/hotfix.json push kare, APK ke bina. */
    fun setExtraDomains(domains: List<String>) {
        val extra = domains.filter { it.isNotBlank() }.toSet()
        activeDomains = if (extra.isEmpty()) DOMAINS else DOMAINS + extra
    }

    // v1.7.0 — PATH-LEVEL ad endpoints (host match kaafi nahi hai — YouTube ke ad
    // beacons youtube.com/googlevideo.com ke PATHS par chalte hai). Sirf YE known
    // ad paths block hote hai, main video/content paths kabhi match nahi hote.
    private val PATH_PATTERNS = listOf(
        "/api/stats/ads",      // YouTube ad view beacons
        "/pagead/",            // Google display ads
        "/ptracking",          // YouTube ad/tracking redirect
        "adformat=",           // ad stream variant param (main video me kabhi nahi)
        "/get_ads",            // pre-roll ad fetch
        "youtube.com/api/stats/qoe?el=ad", // ad QoE
    )

    /** host suffix match — "ads.x.doubleclick.net" bhi "doubleclick.net" se match.
     *  Sirf dot-boundary match (naive endsWith "notdoubleclick.net" ko galat block karta).
     *  @return "Ad" / "Tracker" ya null. Brave shields panel me dono alag count hote hain. */
    fun match(url: String, aggressive: Boolean = false, thirdParty: Boolean = true): String? {
        for (p in PATH_PATTERNS) if (url.contains(p)) return "Ad"
        val host = runCatching { java.net.URI(url).host?.lowercase()?.removeSuffix(".") }.getOrNull()
            ?: return null
        if (host.isEmpty()) return null
        for (d in activeDomains) {
            if (host == d || host.endsWith(".$d")) {
                return if (TRACKER_DOMAINS.any { d == it || d.endsWith(".$it") }) "Tracker" else "Ad"
            }
        }
        if (aggressive) {
            for (d in AGGRESSIVE_DOMAINS) {
                if (host == d || host.endsWith(".$d")) return "Ad"
            }
            if (thirdParty && AGGRESSIVE_PATHS.any { url.contains(it) }) return "Ad"
        }
        return null
    }

    /** Purana callers ke liye backward-compatible boolean API. */
    fun shouldBlock(url: String): Boolean = match(url) != null

    /** session-wide total (dialog me dikhane ke liye) */
    @Volatile
    var totalBlocked: Int = 0
        private set

    fun countBlock() {
        totalBlocked++
    }

    fun resetStats() {
        totalBlocked = 0
    }
}
