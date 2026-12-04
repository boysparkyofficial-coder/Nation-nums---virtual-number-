package com.nationnums.app

import java.net.URI

/**
 * Converts push destinations into URLs on the existing Nation Nums website.
 * External hosts are never accepted as in-app destinations.
 */
internal object NativeNotificationRoutes {
    private const val SITE = "https://nation-nums.base44.app"
    private const val HOST = "nation-nums.base44.app"

    fun destination(url: String?, type: String?): String {
        val raw = url.orEmpty().trim()
        val parsed = runCatching { URI(raw) }.getOrNull()

        if (parsed != null &&
            parsed.scheme.equals("https", true) &&
            parsed.host.equals(HOST, true) &&
            parsed.userInfo == null
        ) {
            return parsed.toString()
        }

        // Accept same-site relative deep links from admin notifications while
        // rejecting protocol-relative URLs and path traversal-style inputs.
        if (raw.startsWith("/") && !raw.startsWith("//") &&
            !raw.contains('\\') && parsed?.scheme == null && parsed?.rawAuthority == null
        ) {
            return SITE + raw
        }

        val path = when (type?.lowercase()) {
            "sms", "order", "number" -> "/orders"
            "wallet", "deposit", "payment" -> "/wallet"
            "security", "account" -> "/profile"
            else -> "/notifications"
        }
        return SITE + path
    }
}
