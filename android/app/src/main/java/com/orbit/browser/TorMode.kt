package com.orbit.browser

import android.content.Context
import org.json.JSONObject

/**
 * v2.3.0 — ORBIT "TOR-LIKE" STRICT PRIVACY PROFILE.
 *
 * Orbit WebView ko Tor Browser nahi banata (engine patch / Onion routing /
 * circuit isolation WebView me possible nahi), lekin user ke liye ek REAL,
 * checkable "no tracking" mode deta hai:
 *   • Shields Aggressive + Strict HTTPS + third-party scripts blocked
 *   • anti-fingerprinting ON, all cookies OFF, auto-shred on app exit
 *   • DuckDuckGo forced, site permission prompts denied, no saved forms
 *   • WebRTC/camera/mic leak guard on every page (WebViewClient + document-start)
 *   • relay (VPN) auto-connect for IP hiding
 *
 * Purani settings snapshot me save hoti hain — mode OFF karte hi wapas aati
 * hain. Koi remote config / phone-home nahi.
 */
object TorMode {

    const val KEY = "torMode"
    private const val KEY_PREV = "torMode.prev"

    private val MANAGED_KEYS = listOf(
        "shields", "shields.ads", "shields.https", "shields.scripts",
        "antiFp", "shields.cookies", "shields.shred", "searchEngine",
        "formsPasswords", "blockSiteNotif", "jsEnabled",
    )

    fun isEnabled(ctx: Context): Boolean =
        LocalStore.getSetting(ctx, KEY, "off") == "on"

    /** User-visible action — strict profile apply/restore. */
    fun setEnabled(ctx: Context, on: Boolean) {
        if (on) enable(ctx) else disable(ctx)
    }

    private fun enable(ctx: Context) {
        if (isEnabled(ctx)) {
            apply(ctx)   // stale settings theek karo (e.g. app update ke baad)
            return
        }
        val prev = JSONObject()
        MANAGED_KEYS.forEach { key ->
            runCatching { prev.put(key, LocalStore.getSetting(ctx, key, "")) }
        }
        LocalStore.setSetting(ctx, KEY_PREV, prev.toString())
        LocalStore.setSetting(ctx, "torMode", "on")
        apply(ctx)
    }

    private fun disable(ctx: Context) {
        if (!isEnabled(ctx)) return
        runCatching {
            val prev = JSONObject(LocalStore.getSetting(ctx, KEY_PREV, "{}"))
            val it = prev.keys()
            while (it.hasNext()) {
                val key = it.next()
                val value = prev.optString(key, "")
                when (key) {
                    "shields" -> LocalStore.setSetting(ctx, "shields", value.ifBlank { "on" })
                    "shields.ads" -> LocalStore.setSetting(ctx, "shields.ads", value.ifBlank { "1" })
                    "shields.https" -> LocalStore.setSetting(ctx, "shields.https", value.ifBlank { "1" })
                    "shields.scripts" -> LocalStore.setSetting(ctx, "shields.scripts", value.ifBlank { "off" })
                    "antiFp" -> LocalStore.setSetting(ctx, "antiFp", value.ifBlank { "on" })
                    "shields.cookies" -> LocalStore.setSetting(ctx, "shields.cookies", value.ifBlank { "1" })
                    "shields.shred" -> LocalStore.setSetting(ctx, "shields.shred", value.ifBlank { "0" })
                    "searchEngine" -> LocalStore.setSetting(ctx, "searchEngine", value.ifBlank { "google" })
                    "formsPasswords" -> LocalStore.setSetting(ctx, "formsPasswords", value.ifBlank { "ask" })
                    "blockSiteNotif" -> LocalStore.setSetting(ctx, "blockSiteNotif", value.ifBlank { "on" })
                    "jsEnabled" -> LocalStore.setSetting(ctx, "jsEnabled", value.ifBlank { "on" })
                }
            }
        }
        LocalStore.setSetting(ctx, "torMode", "off")
        LocalStore.setSetting(ctx, "torMode.prev", "")
    }

    /** Har enable par (aur app start par bhi) strict values force. */
    fun apply(ctx: Context) {
        if (!isEnabled(ctx)) return
        LocalStore.setSetting(ctx, "shields", "on")
        LocalStore.setSetting(ctx, "shields.ads", Shields.ADS_AGGRESSIVE.toString())
        LocalStore.setSetting(ctx, "shields.https", Shields.HTTPS_STRICT.toString())
        LocalStore.setSetting(ctx, "shields.scripts", "on")
        LocalStore.setSetting(ctx, "antiFp", "on")
        LocalStore.setSetting(ctx, "shields.cookies", Shields.COOKIES_NONE.toString())
        LocalStore.setSetting(ctx, "shields.shred", Shields.SHRED_APP_EXIT.toString())
        LocalStore.setSetting(ctx, "searchEngine", "ddg")
        LocalStore.setSetting(ctx, "formsPasswords", "never")
        LocalStore.setSetting(ctx, "blockSiteNotif", "on")
        LocalStore.setSetting(ctx, "jsEnabled", "on")
    }
}
