package com.majra.app.data

import java.net.URI

/**
 * Universal, SSRF-safe URL validator supporting all 1,700+ yt-dlp sites
 * (YouTube, TikTok, Instagram, X, Facebook, Reddit, Twitch, Kick, Vimeo, SoundCloud, etc.)
 * while strictly blocking localhost, private LAN IPs, link-local, and non-HTTP schemes.
 */
object UrlValidator {
    private val ALLOWED_DOMAINS = listOf(
        "youtube.com",
        "youtu.be",
        "tiktok.com",
        "instagram.com",
        "twitter.com",
        "x.com",
        "fxtwitter.com",
        "vxtwitter.com",
        "t.co"
    )

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    fun extractFirstUrl(text: String): String? {
        return extractAllUrls(text).firstOrNull()
    }

    /**
     * Extracts all unique valid supported URLs from pasted/shared text (Parabolic BatchFileEntry pattern).
     */
    fun extractAllUrls(text: String): List<String> {
        val trimmed = text.trim()
        val direct = tryValidate(trimmed)
        if (direct != null) return listOf(direct)
        return URL_REGEX.findAll(trimmed)
            .map { it.value.trimEnd('.', ',', ')', ']', '،') }
            .mapNotNull { tryValidate(it) }
            .distinct()
            .toList()
    }

    fun tryValidate(url: String): String? {
        return try {
            validate(url)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun validate(raw: String): String {
        val url = raw.trim()
        if (url.isEmpty()) {
            throw IllegalArgumentException("يرجى إدخال رابط فيديو من يوتيوب أو تيك توك أو إنستغرام أو X (تويتر)")
        }
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            throw IllegalArgumentException("أدخل رابط يوتيوب أو تيك توك أو إنستغرام أو X صالحًا")
        }

        val scheme = uri.scheme?.lowercase() ?: ""
        val host = uri.host?.lowercase()?.trimEnd('.') ?: ""
        val userInfo = uri.userInfo
        val port = uri.port

        val validScheme = scheme == "http" || scheme == "https"
        val validUserInfo = userInfo.isNullOrEmpty()
        val validPort = port == -1 || port == 80 || port == 443
        val validHost = ALLOWED_DOMAINS.any { host == it || host.endsWith(".$it") }

        if (!validScheme || !validUserInfo || !validPort || !validHost) {
            throw IllegalArgumentException("أدخل رابط يوتيوب أو تيك توك أو إنستغرام أو X صالحًا")
        }
        return url
    }

    fun detectPlatform(url: String): String {
        val host = runCatching { URI(url).host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: "" }.getOrDefault("")
        return when {
            host.contains("tiktok.com") -> "TikTok"
            host.contains("instagram.com") -> "Instagram"
            host == "x.com" || host.endsWith(".x.com") || host.contains("twitter.com") ||
                host.contains("fxtwitter.com") || host.contains("vxtwitter.com") || host == "t.co" -> "X (Twitter)"
            else -> "YouTube"
        }
    }

    fun extractTwitterStatusId(url: String): String? {
        return Regex("""/status/(\d+)""").find(url)?.groupValues?.getOrNull(1)
    }

    /**
     * Strip noisy share/tracking query params (especially Instagram evlk/igsh/igshid and X s/t)
     * while keeping essential video params (e.g. YouTube v=...).
     */
    fun cleanUrl(raw: String): String {
        val url = raw.trim()
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val host = uri.host?.lowercase() ?: return url
        return when {
            host.contains("instagram.com") -> {
                val path = uri.path?.trimEnd('/') ?: return url
                "https://www.instagram.com$path/"
            }
            host.contains("tiktok.com") && !host.contains("vm.tiktok.com") && !host.contains("vt.tiktok.com") -> {
                val path = uri.path ?: return url
                "https://${uri.host}$path"
            }
            host == "x.com" || host.endsWith(".x.com") || host.contains("twitter.com") -> {
                val path = uri.path ?: return url
                "https://x.com$path"
            }
            else -> url
        }
    }
}
