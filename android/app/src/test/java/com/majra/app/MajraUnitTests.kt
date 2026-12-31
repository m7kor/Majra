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
            "https://twitter.com/user/status/1234567890?s=20&t=abc"
        )
        valid.forEach { url ->
            assertEquals(url, UrlValidator.validate(url))
        }
    }

    @Test
    fun urlValidator_rejectsInvalidOrUnsafeUrls() {
        val invalid = listOf(
            "file:///etc/passwd",
            "https://youtube.com.evil.test/a",
            "https://localhost/a",
            "https://user@youtube.com/a",
            "https://example.com/video",
            "https://www.reddit.com/r/videos/comments/abc/test/"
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
            ignore https://example.com/nope
            https://x.com/user/status/1234567890
            https://www.instagram.com/reel/abc/
            https://youtu.be/abc123
        """.trimIndent()
        val urls = UrlValidator.extractAllUrls(text)
        assertEquals(3, urls.size)
        assertEquals("https://youtu.be/abc123", urls[0])
        assertEquals("https://x.com/user/status/1234567890", urls[1])
        assertEquals("https://www.instagram.com/reel/abc/", urls[2])
    }

    @Test
    fun urlValidator_allowAllPlatforms_enforcesSsrfGuard() {
        // Allowed when opt-in extended mode is ON
        assertNotNull(UrlValidator.tryValidate("https://www.reddit.com/r/videos/comments/abc/test/", allowAll = true))
        assertNotNull(UrlValidator.tryValidate("https://vimeo.com/123456789", allowAll = true))
        assertNotNull(UrlValidator.tryValidate("https://www.twitch.tv/videos/123456789", allowAll = true))
        assertEquals("Reddit", UrlValidator.detectPlatform("https://www.reddit.com/r/videos/comments/abc/"))
        assertEquals("Vimeo", UrlValidator.detectPlatform("https://vimeo.com/123456789"))

        // Still strictly blocked even when allowAll = true (SSRF guard)
        assertNull(UrlValidator.tryValidate("https://localhost/a", allowAll = true))
        assertNull(UrlValidator.tryValidate("https://127.0.0.1/video", allowAll = true))
        assertNull(UrlValidator.tryValidate("https://192.168.1.1/video", allowAll = true))
        assertNull(UrlValidator.tryValidate("https://[::1]/video", allowAll = true))
        assertNull(UrlValidator.tryValidate("file:///etc/passwd", allowAll = true))
    }

    @Test
    fun urlValidator_classifiesPublicAndPrivateAddresses() {
        val blocked = listOf(
            "127.0.0.1", "10.0.0.1", "172.16.0.1", "192.168.1.1", "169.254.169.254",
            "100.64.0.1", "0.0.0.0", "224.0.0.1", "255.255.255.255",
            "::1", "::", "fc00::1", "fd12::1", "fe80::1", "ff02::1", "::ffff:127.0.0.1"
        )
        blocked.forEach { ip ->
            assertFalse("Expected blocked: $ip", UrlValidator.isPublicAddress(java.net.InetAddress.getByName(ip)))
        }
        val allowed = listOf("8.8.8.8", "1.1.1.1", "93.184.216.34", "2606:4700:4700::1111")
        allowed.forEach { ip ->
            assertTrue("Expected public: $ip", UrlValidator.isPublicAddress(java.net.InetAddress.getByName(ip)))
        }
    }

    @Test
    fun updateInstaller_sanitizesApkNames() {
        assertEquals("evil.apk", com.majra.app.data.UpdateInstaller.sanitizeApkName("../../evil.apk"))
        assertEquals("x.apk", com.majra.app.data.UpdateInstaller.sanitizeApkName("C:\\temp\\x.apk"))
        assertEquals("Majra-update.apk", com.majra.app.data.UpdateInstaller.sanitizeApkName(".."))
        assertEquals("Majra-update.apk", com.majra.app.data.UpdateInstaller.sanitizeApkName(""))
        assertEquals("foo.apk", com.majra.app.data.UpdateInstaller.sanitizeApkName("foo"))
        assertEquals("Majra_v1_.apk", com.majra.app.data.UpdateInstaller.sanitizeApkName("Majra v1?.apk"))
    }

    @Test
    fun updateVerifier_acceptsSignedManifestAndRejectsTampering() {
        val generator = org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator()
        generator.init(org.bouncycastle.crypto.KeyGenerationParameters(java.security.SecureRandom(), 256))
        val pair = generator.generateKeyPair()
        val publicB64 = com.majra.app.data.MiniBase64.encode((pair.public as org.bouncycastle.crypto.params.Ed25519PublicKeyParameters).encoded)
        val sha = "a".repeat(64)
        val manifest = """{"version":"v9.9.9","asset_name":"Majra-9.9.9-arm64-v8a.apk","sha256":"$sha","size":150000}"""
            .toByteArray(Charsets.UTF_8)
        val signer = org.bouncycastle.crypto.signers.Ed25519Signer()
        signer.init(true, pair.private)
        signer.update(manifest, 0, manifest.size)
        val signatureB64 = com.majra.app.data.MiniBase64.encode(signer.generateSignature())

        val parsed = com.majra.app.data.UpdateVerifier.parseAndVerify(
            manifest, signatureB64, "v9.9.9", "Majra-9.9.9-arm64-v8a.apk", publicB64
        )
        assertEquals(sha, parsed.sha256)
        assertEquals(150000L, parsed.size)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            com.majra.app.data.UpdateVerifier.parseAndVerify(
                manifest, signatureB64, "v9.9.8", "Majra-9.9.9-arm64-v8a.apk", publicB64
            )
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            com.majra.app.data.UpdateVerifier.parseAndVerify(
                manifest, signatureB64, "v9.9.9", "other.apk", publicB64
            )
        }
        val tampered = String(manifest, Charsets.UTF_8).replace("150000", "150001").toByteArray(Charsets.UTF_8)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            com.majra.app.data.UpdateVerifier.parseAndVerify(
                tampered, signatureB64, "v9.9.9", "Majra-9.9.9-arm64-v8a.apk", publicB64
            )
        }
        val badSig = com.majra.app.data.MiniBase64.encode(ByteArray(64))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            com.majra.app.data.UpdateVerifier.parseAndVerify(
                manifest, badSig, "v9.9.9", "Majra-9.9.9-arm64-v8a.apk", publicB64
            )
        }
    }
}
