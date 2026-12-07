package com.example.live

import java.net.URI
import java.util.Locale

/**
 * Pure-Kotlin HTTPS origin, host-allowlist, ad/promo-shield, and live game-key helpers
 * for the Live Arena WebView and `AcasCommLink` JavaScript bridge.
 */
object LiveOriginPolicy {

    /**
     * Exact top-level domains permitted to receive injected A.C.A.S. bridge scripts
     * and invoke `AcasCommLink` callbacks (all 8 [LiveChessSite] platforms).
     * Static asset CDNs (e.g. `lichess1.org`, `chesscomfiles.com`) are deliberately excluded.
     */
    val BRIDGE_TRUSTED_DOMAINS: Set<String> = setOf(
        "lichess.org",
        "chess.com",
        "pychess.org",
        "playstrategy.org",
        "chesstempo.com",
        "chess.org",
        "papergames.io",
        "chess.net"
    )

    /**
     * Explicit origin allowlist rules for [androidx.webkit.WebViewCompat.addWebMessageListener].
     * Per Android WebView security guidance, apex (`https://domain`) and wildcard subdomain
     * (`https://*.domain`) entries are declared separately with no cleartext `http://` rules.
     */
    val ALLOWED_WEB_MESSAGE_ORIGIN_RULES: Set<String> = buildSet {
        for (domain in BRIDGE_TRUSTED_DOMAINS) {
            add("https://$domain")
            add("https://*.$domain")
        }
    }

    /**
     * Chess site + first-party CDN domains recognized by the Memory & Ad Shield.
     * Prevents blocking essential board scripts/WASM/sprites while filtering promo upload paths.
     */
    val CHESS_HOST_ALLOWLIST: Set<String> = BRIDGE_TRUSTED_DOMAINS + setOf(
        "lichess1.org",
        "chesscomfiles.com"
    )

    private val BLOCKED_AD_TRACKER_DOMAINS: List<String> = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googletagservices.com",
        "googleadservices.com",
        "adnxs.com",
        "amazon-adsystem.com",
        "taboola.com",
        "outbrain.com",
        "pubmatic.com",
        "rubiconproject.com",
        "criteo.com",
        "openx.net",
        "casalemedia.com",
        "scorecardresearch.com",
        "moatads.com",
        "adsafeprotected.com",
        "doubleverify.com",
        "33across.com",
        "lijit.com",
        "sharethrough.com",
        "yieldmo.com",
        "triplelift.com",
        "smartadserver.com",
        "adform.net",
        "adsrvr.org"
    )

    private val BLOCKED_LITE_PROMO_PATTERNS: List<String> = listOf(
        "/uploads/v1/news",
        "/uploads/v1/blog",
        "/uploads/v1/article",
        "/uploads/v1/video",
        "/uploads/v1/event",
        "/uploads/v1/promo"
    )

    private val ALLOWED_NAVIGATION_SCHEMES: Set<String> = setOf("https", "http")

    /** Parses scheme + authority + path while tolerating unescaped query/fragment chars in real URLs. */
    private fun parseBaseUri(raw: String): URI? {
        val base = raw.substringBefore('#').substringBefore('?')
        return runCatching { URI(base) }.getOrNull()
    }

    /**
     * Strict DNS boundary match: `host` must equal `domain` or end with `.$domain`.
     * Rejects suffix spoofing such as `evilchess.com` or `chess.com.attacker.example`.
     */
    fun isHostInDomains(host: String?, allowedDomains: Collection<String>): Boolean {
        val h = host?.trim()?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
        if (h.isEmpty() || h.any { it.isWhitespace() || it == '/' || it == '@' || it == '\\' }) {
            return false
        }
        return allowedDomains.any { domain -> h == domain || h.endsWith(".$domain") }
    }

    /**
     * Returns true ONLY when [url] uses `https://`, carries no embedded `user:pass@` authority,
     * and resolves to one of the 8 supported [BRIDGE_TRUSTED_DOMAINS].
     * OAuth pages (`accounts.google.com`, `appleid.apple.com`), `http://`, `file://`,
     * `javascript:`, `data:`, `about:blank`, and arbitrary third-party hosts return false.
     */
    fun isTrustedBridgeUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty() || raw.length > 4096) return false
        val parsed = parseBaseUri(raw) ?: return false
        if (!"https".equals(parsed.scheme, ignoreCase = true)) return false
        if (!parsed.rawUserInfo.isNullOrEmpty()) return false
        return isHostInDomains(parsed.host, BRIDGE_TRUSTED_DOMAINS)
    }

    /**
     * Allows standard web navigation (`https://`, `http://`) — needed so users can sign in
     * via site OAuth providers — while blocking `file://`, `content://`, `javascript:`, `data:`, etc.
     */
    fun isAllowedNavigationUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val scheme = parseBaseUri(raw)?.scheme?.lowercase(Locale.ROOT) ?: return false
        return scheme in ALLOWED_NAVIGATION_SCHEMES
    }

    /**
     * Returns true when a subresource request should be intercepted by the ad/tracker shield.
     * Never blocks core chess site scripts/WASM/sockets/sprites on [CHESS_HOST_ALLOWLIST].
     */
    fun isBlockedHeavyAsset(url: String, liteShieldEnabled: Boolean): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase(Locale.ROOT)
        val host = parseBaseUri(trimmed)?.host?.lowercase(Locale.ROOT).orEmpty()
        if (isHostInDomains(host, BLOCKED_AD_TRACKER_DOMAINS)) return true
        val isChessHost = isHostInDomains(host, CHESS_HOST_ALLOWLIST)
        // Match standalone prebid tracker hosts/scripts without blocking arbitrary chess usernames.
        if (!isChessHost && (host.contains("prebid") || lower.contains("/prebid"))) return true
        if (!liteShieldEnabled) return false
        if (isChessHost) {
            return BLOCKED_LITE_PROMO_PATTERNS.any { lower.contains(it) }
        }
        return false
    }

    /**
     * Computes a normalized `host:path` match key for per-match isolation on URL/SPA navigation.
     * Strips query strings, fragments, trailing slashes, and Lichess/PlayStrategy/Pychess
     * perspective suffixes (`/white`, `/black`) so flipping or query tweaks do not reset a game.
     * Returns null for untrusted origins (e.g. OAuth redirects).
     */
    fun extractLiveGameKey(url: String?): String? {
        if (!isTrustedBridgeUrl(url)) return null
        val parsed = parseBaseUri(url!!.trim()) ?: return null
        val host = parsed.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
        var path = (parsed.path ?: "/").lowercase(Locale.ROOT).trimEnd('/').ifEmpty { "/" }
        if (isHostInDomains(host, listOf("lichess.org", "playstrategy.org", "pychess.org"))) {
            if (path.endsWith("/white") && path.length > "/white".length) {
                path = path.removeSuffix("/white")
            } else if (path.endsWith("/black") && path.length > "/black".length) {
                path = path.removeSuffix("/black")
            }
        }
        return "$host:$path"
    }
}
