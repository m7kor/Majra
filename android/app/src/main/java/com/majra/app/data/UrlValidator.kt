package com.majra.app.data

import java.net.URI

/**
 * Majra URL validator:
 * - Default mode (allowAll = false): strictly allows YouTube, TikTok, Instagram, and X (Twitter).
 * - Extended mode (allowAll = true): allows all 1,700+ public yt-dlp sites with strict SSRF protection
 *   (blocks localhost, private LAN, link-local, metadata endpoints, raw IPs, and non-HTTP schemes).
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
    private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    fun extractFirstUrl(text: String, allowAll: Boolean = false): String? {
        return extractAllUrls(text, allowAll).firstOrNull()
    }

    /**
     * Extracts all unique valid supported URLs from pasted/shared text (Parabolic BatchFileEntry pattern).
     */
    fun extractAllUrls(text: String, allowAll: Boolean = false): List<String> {
        val trimmed = text.trim()
        val direct = tryValidate(trimmed, allowAll)
        if (direct != null) return listOf(direct)
        return URL_REGEX.findAll(trimmed)
            .map { it.value.trimEnd('.', ',', ')', ']', '،') }
            .mapNotNull { tryValidate(it, allowAll) }
            .distinct()
            .toList()
    }

    fun tryValidate(url: String, allowAll: Boolean = false): String? {
        return try {
            validate(url, allowAll)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun isUnsafeHost(host: String): Boolean {
        val h = host.lowercase().trimEnd('.').removePrefix("[").removeSuffix("]")
        if (h.isEmpty() || !h.contains('.')) return true
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal")) return true
        if (h.contains(':')) return true
        if (IPV4_REGEX.matches(h)) return true
        return false
    }

    fun validate(raw: String, allowAll: Boolean = false): String {
        val url = raw.trim()
        if (url.isEmpty()) {
            throw IllegalArgumentException(
                if (allowAll) "يرجى إدخال رابط فيديو أو صوت صالح"
                else "يرجى إدخال رابط فيديو من يوتيوب أو تيك توك أو إنستغرام أو X (تويتر)"
            )
        }
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            throw IllegalArgumentException("أدخل رابطًا صالحًا")
        }

        val scheme = uri.scheme?.lowercase() ?: ""
        val host = uri.host?.lowercase()?.trimEnd('.') ?: ""
        val userInfo = uri.userInfo
        val port = uri.port

        val validScheme = scheme == "http" || scheme == "https"
        val validUserInfo = userInfo.isNullOrEmpty()
        val validPort = port == -1 || port == 80 || port == 443
        val validHost = if (allowAll) {
            !isUnsafeHost(host)
        } else {
            ALLOWED_DOMAINS.any { host == it || host.endsWith(".$it") }
        }

        if (!validScheme || !validUserInfo || !validPort || !validHost) {
            throw IllegalArgumentException(
                if (allowAll) "أدخل رابطًا عامًا صالحًا (http/https) من أي منصة مدعومة"
                else "أدخل رابط يوتيوب أو تيك توك أو إنستغرام أو X صالحًا (أو فعّل باقي المنصات من الإعدادات)"
            )
        }
        return url
    }

    fun detectPlatform(url: String): String {
        val host = runCatching {
            URI(url).host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: ""
        }.getOrDefault("")
        return when {
            host.contains("youtube.com") || host == "youtu.be" -> "YouTube"
            host.contains("tiktok.com") -> "TikTok"
            host.contains("instagram.com") -> "Instagram"
            host == "x.com" || host.endsWith(".x.com") || host.contains("twitter.com") ||
                host.contains("fxtwitter.com") || host.contains("vxtwitter.com") || host == "t.co" -> "X (Twitter)"
            host.contains("facebook.com") || host == "fb.watch" || host.contains("fb.com") -> "Facebook"
            host.contains("reddit.com") || host == "redd.it" -> "Reddit"
            host.contains("twitch.tv") -> "Twitch"
            host.contains("kick.com") -> "Kick"
            host.contains("vimeo.com") -> "Vimeo"
            host.contains("dailymotion.com") || host == "dai.ly" -> "Dailymotion"
            host.contains("soundcloud.com") -> "SoundCloud"
            host.contains("snapchat.com") -> "Snapchat"
            host.contains("pinterest.com") || host == "pin.it" -> "Pinterest"
            host.contains("threads.net") -> "Threads"
            host.contains("bilibili.com") || host == "b23.tv" -> "Bilibili"
            host.contains("streamable.com") -> "Streamable"
            host.contains("linkedin.com") -> "LinkedIn"
            host.contains("t.me") || host.contains("telegram.org") -> "Telegram"
            host.contains("rumble.com") -> "Rumble"
            host.contains("bandcamp.com") -> "Bandcamp"
            host.contains("mixcloud.com") -> "Mixcloud"
            host.isNotEmpty() -> host.substringBefore('.').replaceFirstChar { it.uppercase() }
            else -> "Web"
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
