package com.majra.app

import com.majra.app.data.Formatters
import com.majra.app.data.UpdateChecker
import com.majra.app.data.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MajraUnitTests {

    @Test
    fun urlValidator_acceptsValidPlatformUrls() {
        val valid = listOf(
            "https://youtu.be/abc",
            "https://vm.tiktok.com/abc/",
            "https://www.instagram.com/reel/abc/",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://x.com/user/status/1234567890",
            "https://twitter.com/user/status/1234567890?s=20&t=abc",
            "https://www.reddit.com/r/videos/comments/abc/test/",
            "https://vimeo.com/123456789",
            "https://www.twitch.tv/videos/123456789",
            "https://soundcloud.com/artist/track"
        )
        valid.forEach { url ->
            assertEquals(url, UrlValidator.validate(url))
        }
    }

    @Test
    fun urlValidator_rejectsInvalidOrUnsafeUrls() {
        val invalid = listOf(
            "file:///etc/passwd",
            "https://localhost/a",
            "https://127.0.0.1/video",
            "https://192.168.1.1/video",
            "https://169.254.169.254/latest/meta-data/",
            "https://[::1]/video",
            "https://user@youtube.com/a",
            "https://intranet/video"
        )
        invalid.forEach { url ->
            assertNull("Expected invalid: $url", UrlValidator.tryValidate(url))
        }
    }

    @Test
    fun urlValidator_extractsUrlFromSharedText() {
        val shared = "شاهد هذا المقطع الرائع https://youtu.be/abc123 الآن!"
        assertEquals("https://youtu.be/abc123", UrlValidator.extractFirstUrl(shared))
    }

    @Test
    fun urlValidator_detectsPlatform() {
        assertEquals("TikTok", UrlValidator.detectPlatform("https://www.tiktok.com/@demo/video/123"))
        assertEquals("Instagram", UrlValidator.detectPlatform("https://www.instagram.com/reel/abc/"))
        assertEquals("YouTube", UrlValidator.detectPlatform("https://www.youtube.com/watch?v=abc"))
        assertEquals("X (Twitter)", UrlValidator.detectPlatform("https://x.com/user/status/123"))
        assertEquals("X (Twitter)", UrlValidator.detectPlatform("https://twitter.com/user/status/123"))
    }

    @Test
    fun formatters_parseTimeAndFormatDuration() {
        assertEquals(90.0, Formatters.parseTime("1:30")!!, 0.001)
        assertEquals(3661.0, Formatters.parseTime("1:01:01")!!, 0.001)
        assertNull(Formatters.parseTime("bad"))
        assertEquals("1:30", Formatters.fmtDur(90))
        assertEquals("1:01:01", Formatters.fmtDur(3661))
    }

    @Test
    fun formatters_sanitizeName() {
        assertEquals("hello-world- test-", Formatters.sanitizeName("hello/world:  test?"))
        assertNotNull(Formatters.sanitizeName(""))
    }

    @Test
    fun updateChecker_comparesSemver() {
        assertTrue(UpdateChecker.isNewer("v2.6.0", "v2.5.0"))
        assertTrue(UpdateChecker.isNewer("2.5.1", "2.5.0"))
        assertFalse(UpdateChecker.isNewer("v2.5.0", "2.5.0"))
        assertFalse(UpdateChecker.isNewer("v2.4.9", "2.5.0"))
    }

    @Test
    fun urlValidator_cleansInstagramTrackingParams() {
        assertEquals(
            "https://www.instagram.com/reel/DhIvE3OoLQD/",
            UrlValidator.cleanUrl("https://www.instagram.com/reel/DhIvE3OoLQD/?evlk=abc123&igsh=xyz")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            UrlValidator.cleanUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        )
        assertEquals(
            "https://x.com/user/status/1234567890",
            UrlValidator.cleanUrl("https://twitter.com/user/status/1234567890?s=20&t=abc")
        )
    }

    @Test
    fun engine_localizesCommonErrorsInArabic() {
        val ig = com.majra.app.engine.MajraEngine.localizeErrorAr(
            "ERROR: [Instagram] DhIvE3OoLQD: Requested content is not available, rate-limit reached or login required."
        )
        assertTrue(ig.contains("إنستغرام"))

        val yt403 = com.majra.app.engine.MajraEngine.localizeErrorAr(
            "ERROR: unable to download video data: HTTP Error 403: Forbidden"
        )
        assertTrue(yt403.contains("403"))
    }

    @Test
    fun engine_prefersH264AndAacForMp4() {
        val avMp4 = com.majra.app.engine.MajraEngine.buildFormatSelector(
            com.majra.app.data.DownloadMode.AV, "mp4", 1080
        )
        assertTrue(avMp4.startsWith("bestvideo[vcodec^=avc1][height<=?1080]+bestaudio[acodec^=mp4a]"))

        val vMp4 = com.majra.app.engine.MajraEngine.buildFormatSelector(
            com.majra.app.data.DownloadMode.VIDEO_ONLY, "mp4", 720
        )
        assertTrue(vMp4.startsWith("bestvideo[vcodec^=avc1][height<=?720]"))

        val avMkv = com.majra.app.engine.MajraEngine.buildFormatSelector(
            com.majra.app.data.DownloadMode.AV, "mkv", 2160
        )
        assertEquals("bestvideo[height<=?2160]+bestaudio/best[height<=?2160]/best", avMkv)

        val relaxed = com.majra.app.engine.MajraEngine.buildFormatSelector(
            com.majra.app.data.DownloadMode.AV, "mp4", 1080, relaxed = true
        )
        assertEquals("bestvideo[height<=?1080]+bestaudio/best[height<=?1080]/bestvideo+bestaudio/best", relaxed)
    }

    @Test
    fun formatters_sanitizeName_enforcesUtf8ByteLimit() {
        val longEmoji = "🔥".repeat(80)
        val safe = Formatters.sanitizeName(longEmoji, maxLen = 100, maxBytes = 120)
        assertTrue(safe.toByteArray(Charsets.UTF_8).size <= 120)
        assertTrue(safe.isNotEmpty())
    }

    @Test
    fun urlValidator_extractAllUrls_batchSupport() {
        val text = """
            https://youtu.be/abc123
            ignore https://127.0.0.1/nope
            https://x.com/user/status/1234567890
            https://vimeo.com/987654
            https://youtu.be/abc123
        """.trimIndent()
        val urls = UrlValidator.extractAllUrls(text)
        assertEquals(3, urls.size)
        assertEquals("https://youtu.be/abc123", urls[0])
        assertEquals("https://x.com/user/status/1234567890", urls[1])
        assertEquals("https://vimeo.com/987654", urls[2])
    }
}
