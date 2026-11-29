package com.orbit.browser

import android.content.Context
import org.json.JSONObject

/**
 * BRAVE PARITY (v2.0.0) — Orbit Shields engine.
 *
 * Brave ke shields panel ka behavior WebView par port karta hai:
 *   • global defaults + per-site overrides (site choice hamesha global se upar)
 *   • Ads & trackers: Allow / Standard (third-party) / Aggressive (bhi)
 *   • HTTPS upgrade: Off / Standard (try https, http par fall back) / Strict
 *   • Scripts, Fingerprinting, Cookies (cross-site / all blocked), AutoShred
 *   • lifetime privacy stats + last-60 blocked resource details
 *
 * Sab kuch [LocalStore] (device ke andar JSON) me rehta hai — koi phone-home nahi.
 * Settings cache LocalStore me hai, isliye har subresource request par disk read nahi hoti.
 */
object Shields {

    const val ADS_ALLOW = 0
    const val ADS_STANDARD = 1
    const val ADS_AGGRESSIVE = 2

    const val HTTPS_OFF = 0
    const val HTTPS_STANDARD = 1
    const val HTTPS_STRICT = 2

    const val COOKIES_ALL = 0
    const val COOKIES_CROSS_SITE = 1
    const val COOKIES_NONE = 2

    const val SHRED_NEVER = 0
    const val SHRED_LAST_TAB = 1
    const val SHRED_APP_EXIT = 2

    data class Config(
        var enabled: Boolean = true,
        var ads: Int = ADS_STANDARD,
        var https: Int = HTTPS_STANDARD,
        var scriptsBlocked: Boolean = false,
        var fingerprinting: Boolean = true,
        var cookies: Int = COOKIES_CROSS_SITE,
        var autoShred: Int = SHRED_NEVER,
        var overridden: Boolean = false,
    )

    data class Block(val category: String, val url: String, val host: String, val site: String)

    /** Brave jaisa estimate — "bandwidth saved" approximate hota hai, exact nahi. */
    data class Stats(
        var ads: Int = 0,
        var trackers: Int = 0,
        var https: Int = 0,
        var scripts: Int = 0,
        var bytes: Long = 0L,
    ) {
        val total: Int get() = ads + trackers + https + scripts
        val savedLabel: String get() = when {
            bytes >= 1_000_000L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)
            bytes >= 1_000L -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1_000.0)
            else -> "$bytes B"
        }
    }

    private const val KEY_SITES = "shields.sites"
    private const val KEY_STATS = "shields.stats"
    private const val MAX_RECENT = 60

    @Volatile
    private var cachedStats: Stats? = null
    private val recentBlocks = mutableListOf<Block>()

    // ------------------------------------------------------------------ config

    private fun intSetting(ctx: Context, key: String, def: Int): Int =
        LocalStore.getSetting(ctx, key, def.toString()).toIntOrNull() ?: def

    fun global(ctx: Context): Config = Config(
        enabled = LocalStore.getSetting(ctx, "shields", "on") != "off",
        ads = intSetting(ctx, "shields.ads", ADS_STANDARD).coerceIn(ADS_ALLOW, ADS_AGGRESSIVE),
        https = intSetting(ctx, "shields.https", HTTPS_STANDARD).coerceIn(HTTPS_OFF, HTTPS_STRICT),
        scriptsBlocked = LocalStore.getSetting(ctx, "shields.scripts", "off") == "on",
        fingerprinting = LocalStore.getSetting(ctx, "antiFp", "on") != "off",
        cookies = intSetting(ctx, "shields.cookies", COOKIES_CROSS_SITE).coerceIn(COOKIES_ALL, COOKIES_NONE),
        autoShred = intSetting(ctx, "shields.shred", SHRED_NEVER).coerceIn(SHRED_NEVER, SHRED_APP_EXIT),
    )

    fun saveGlobal(ctx: Context, c: Config) {
        LocalStore.setSetting(ctx, "shields", if (c.enabled) "on" else "off")
        LocalStore.setSetting(ctx, "shields.ads", c.ads.toString())
        LocalStore.setSetting(ctx, "shields.https", c.https.toString())
        LocalStore.setSetting(ctx, "shields.scripts", if (c.scriptsBlocked) "on" else "off")
        LocalStore.setSetting(ctx, "antiFp", if (c.fingerprinting) "on" else "off")
        LocalStore.setSetting(ctx, "shields.cookies", c.cookies.toString())
        LocalStore.setSetting(ctx, "shields.shred", c.autoShred.toString())
    }

    private fun sites(ctx: Context): MutableMap<String, Config> {
        val out = mutableMapOf<String, Config>()
        val raw = LocalStore.getSetting(ctx, KEY_SITES, "")
        if (raw.isBlank()) return out
        runCatching {
            val o = JSONObject(raw)
            val keys = o.keys()
            while (keys.hasNext()) {
                val host = keys.next()
                val j = o.optJSONObject(host) ?: continue
                out[host] = Config(
                    enabled = j.optBoolean("enabled", true),
                    ads = j.optInt("ads", ADS_STANDARD).coerceIn(ADS_ALLOW, ADS_AGGRESSIVE),
                    https = j.optInt("https", HTTPS_STANDARD).coerceIn(HTTPS_OFF, HTTPS_STRICT),
                    scriptsBlocked = j.optBoolean("scripts", false),
                    fingerprinting = j.optBoolean("fp", true),
                    cookies = j.optInt("cookies", COOKIES_CROSS_SITE).coerceIn(COOKIES_ALL, COOKIES_NONE),
                    autoShred = j.optInt("shred", SHRED_NEVER).coerceIn(SHRED_NEVER, SHRED_APP_EXIT),
                    overridden = true,
                )
            }
        }
        return out
    }

    fun site(ctx: Context, host: String): Config? = sites(ctx)[normalizeHost(host)]

    fun settingsFor(ctx: Context, host: String): Config {
        if (host.isBlank()) return global(ctx)
        return sites(ctx)[normalizeHost(host)] ?: global(ctx)
    }

    fun saveSite(ctx: Context, host: String, c: Config) {
        val key = normalizeHost(host)
        if (key.isBlank()) return
        val all = sites(ctx)
        all[key] = c.copy(overridden = true)
        val o = JSONObject()
        all.forEach { (h, cfg) ->
            o.put(h, JSONObject()
                .put("enabled", cfg.enabled)
                .put("ads", cfg.ads)
                .put("https", cfg.https)
                .put("scripts", cfg.scriptsBlocked)
                .put("fp", cfg.fingerprinting)
                .put("cookies", cfg.cookies)
                .put("shred", cfg.autoShred))
        }
        LocalStore.setSetting(ctx, KEY_SITES, o.toString())
    }

    fun clearSite(ctx: Context, host: String) {
        val all = sites(ctx)
        if (all.remove(normalizeHost(host)) == null) return
        val o = JSONObject()
        all.forEach { (h, cfg) ->
            o.put(h, JSONObject()
                .put("enabled", cfg.enabled)
                .put("ads", cfg.ads)
                .put("https", cfg.https)
                .put("scripts", cfg.scriptsBlocked)
                .put("fp", cfg.fingerprinting)
                .put("cookies", cfg.cookies)
                .put("shred", cfg.autoShred))
        }
        LocalStore.setSetting(ctx, KEY_SITES, o.toString())
    }

    fun clearAllSites(ctx: Context) = LocalStore.setSetting(ctx, KEY_SITES, "")

    // ----------------------------------------------------------------- actions

    /** sirf http(s) public hosts par upgrade — localhost/IP/LAN todo nahi. */
    fun upgradeUrl(url: String, mode: Int): String? {
        if (mode == HTTPS_OFF || !url.startsWith("http://", ignoreCase = true)) return null
        val host = hostOf(url) ?: return null
        if (host == "localhost" || host == "::1" || host.endsWith(".local") ||
            host.matches(Regex("\\d+\\.\\d+\\.\\d+\\.\\d+"))
        ) return null
        return "https://" + url.removePrefix("http://")
    }

    /** WebViewClient.shouldInterceptRequest se pehle call hota hai. */
    fun shouldBlock(ctx: Context, url: String, pageUrl: String, cfg: Config): Block? {
        if (!cfg.enabled || cfg.ads == ADS_ALLOW || url.startsWith("about:") || url.startsWith("data:")) return null
        val host = hostOf(url) ?: return null
        if (host.isBlank()) return null
        val site = registrable(hostOf(pageUrl).orEmpty())
        val thirdParty = site.isBlank() || registrable(host) != site
        val aggressive = cfg.ads == ADS_AGGRESSIVE
        val category = AdBlocker.match(url, aggressive, thirdParty) ?: run {
            if (cfg.scriptsBlocked && thirdParty && isScriptUrl(url)) "Script" else null
        } ?: return null
        return Block(category, url, host, site)
    }

    private fun isScriptUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#')
        return path.endsWith(".js", ignoreCase = true) || url.contains(".js?", ignoreCase = true)
    }

    // ------------------------------------------------------------------- stats

    @Synchronized
    fun record(b: Block) {
        val s = statsForMemory()
        when (b.category) {
            "Tracker" -> s.trackers++
            "HTTPS" -> s.https++
            "Script" -> s.scripts++
            else -> s.ads++
        }
        // Brave jaisa rough bandwidth estimate (exact byte count intercept par nahi hota).
        s.bytes += when (b.category) {
            "Tracker" -> 2_000L
            "Script" -> 18_000L
            else -> 12_000L
        }
        recentBlocks.add(0, b)
        while (recentBlocks.size > MAX_RECENT) recentBlocks.removeAt(recentBlocks.size - 1)
    }

    @Synchronized
    fun stats(ctx: Context): Stats {
        val cached = cachedStats
        if (cached != null) return cached
        val s = Stats()
        runCatching {
            val o = JSONObject(LocalStore.getSetting(ctx, KEY_STATS, "{}"))
            s.ads = o.optInt("ads", 0)
            s.trackers = o.optInt("trackers", 0)
            s.https = o.optInt("https", 0)
            s.scripts = o.optInt("scripts", 0)
            s.bytes = o.optLong("bytes", 0L)
        }
        cachedStats = s
        return s
    }

    private fun statsForMemory(): Stats = cachedStats ?: Stats().also { cachedStats = it }

    @Synchronized
    fun flushStats(ctx: Context) {
        val s = statsForMemory()
        LocalStore.setSetting(ctx, KEY_STATS, JSONObject()
            .put("ads", s.ads).put("trackers", s.trackers).put("https", s.https)
            .put("scripts", s.scripts).put("bytes", s.bytes).toString())
    }

    @Synchronized
    fun resetStats(ctx: Context) {
        cachedStats = Stats()
        recentBlocks.clear()
        LocalStore.setSetting(ctx, KEY_STATS, "{}")
    }

    @Synchronized
    fun recent(): List<Block> = recentBlocks.toList()

    // ------------------------------------------------------------------ helpers

    fun normalizeHost(raw: String): String =
        raw.trim().lowercase().removePrefix("www.").removeSuffix(".")

    private fun hostOf(url: String): String? = runCatching {
        java.net.URI(url).host?.lowercase()?.removeSuffix(".")
    }.getOrNull()

    /** eTLD+1 approximation (public-suffix list WebView me nahi hota). */
    fun registrable(rawHost: String): String {
        val host = normalizeHost(rawHost)
        val parts = host.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return parts.joinToString(".")
        val two = parts.takeLast(2).joinToString(".")
        val second = parts[parts.size - 2]
        if (second in setOf("co", "com", "org", "net", "gov", "ac") && parts.last().length == 2) {
            return parts.takeLast(3).joinToString(".")
        }
        return two
    }
}
