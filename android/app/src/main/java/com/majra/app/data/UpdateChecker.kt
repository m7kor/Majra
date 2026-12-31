package com.majra.app.data

import com.majra.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private val REPO_REGEX = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")
    private const val MAX_REDIRECTS = 5

    fun normalizeRepo(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
        if (!REPO_REGEX.matches(cleaned)) {
            throw IllegalArgumentException("صيغة المستودع غير صحيحة. يجب أن تكون username/repo")
        }
        return cleaned
    }

    fun parseSemver(version: String): List<Int> {
        val core = version.trim().trimStart('v', 'V').substringBefore('-')
        val nums = core.split('.').map { it.toIntOrNull() ?: 0 }.toMutableList()
        while (nums.size < 3) nums.add(0)
        return nums.take(3)
    }

    fun isNewer(latest: String, current: String): Boolean {
        val a = parseSemver(latest)
        val b = parseSemver(current)
        for (i in 0 until 3) {
            if (a[i] != b[i]) return a[i] > b[i]
        }
        return false
    }

    private fun validateReleaseAssetUrl(url: String, repo: String): String {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://github.com/$repo/releases/download/")) {
            throw IllegalArgumentException("رابط أصل الإصدار لا ينتمي إلى المستودع المعتمد")
        }
        return trimmed
    }

    private fun validateCdnRedirect(url: String): String {
        val parsed = URL(url)
        val host = parsed.host.lowercase()
        val secure = parsed.protocol == "https" && (parsed.port == -1 || parsed.port == 443)
        val allowedHost = host == "github.com" || host == "githubusercontent.com" || host.endsWith(".githubusercontent.com")
        if (!secure || !allowedHost) {
            throw IllegalArgumentException("إعادة توجيه غير مسموحة أثناء تنزيل التحديث")
        }
        return url
    }

    /** Downloads a small GitHub release asset with manual, validated redirects and a hard size cap. */
    private fun fetchSmallAsset(assetUrl: String, repo: String, maxBytes: Int): ByteArray {
        var current = validateReleaseAssetUrl(assetUrl, repo)
        var redirects = 0
        while (true) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", "Majra-Android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/octet-stream")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    if (++redirects > MAX_REDIRECTS) throw IllegalStateException("عدد إعادات توجيه التحديث كبير")
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("إعادة توجيه بدون عنوان")
                    current = validateCdnRedirect(URL(URL(current), location).toString())
                    continue
                }
                if (code != 200) {
                    throw IllegalStateException("فشل جلب بيان التحديث (${code})")
                }
                val declared = conn.contentLengthLong
                if (declared > maxBytes) throw IllegalStateException("حجم بيان التحديث يتجاوز الحد المسموح")
                val out = ByteArrayOutputStream()
                conn.inputStream.use { input ->
                    val buffer = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > maxBytes) throw IllegalStateException("حجم بيان التحديث يتجاوز الحد المسموح")
                        out.write(buffer, 0, read)
                    }
                }
                return out.toByteArray()
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun checkLatestRelease(repoRaw: String): UpdateInfo = withContext(Dispatchers.IO) {
        val repo = normalizeRepo(repoRaw)
        val currentVer = "v${BuildConfig.VERSION_NAME.substringBefore('-').trimStart('v')}"
        val url = URL("https://api.github.com/repos/$repo/releases/latest")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "Majra-Android/${BuildConfig.VERSION_NAME}")
            setRequestProperty("Accept", "application/vnd.github.v3+json")
        }

        try {
            val code = conn.responseCode
            if (code == 404) {
                return@withContext UpdateInfo(
                    hasUpdate = false,
                    currentVersion = currentVer,
                    latestVersion = currentVer,
                    message = "لا توجد إصدارات منشورة؛ تعذر تحديد أحدث إصدار."
                )
            }
            if (code == 403) {
                throw IllegalStateException("تجاوزت حد طلبات GitHub المؤقت، يرجى المحاولة لاحقًا.")
            }
            if (code != 200) {
                throw IllegalStateException("خطأ من GitHub ($code)")
            }

            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            val hasUpdate = tag.isNotEmpty() && isNewer(tag, currentVer)

            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize = 0L
            val assets = json.optJSONArray("assets")
            val assetsByName = HashMap<String, JSONObject>()
            val abi = android.os.Build.SUPPORTED_ABIS?.firstOrNull()?.lowercase().orEmpty()
            var fallbackUniversalUrl: String? = null
            var fallbackUniversalName: String? = null
            var fallbackUniversalSize = 0L
            var firstApkUrl: String? = null
            var firstApkName: String? = null
            var firstApkSize = 0L

            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.isNotEmpty()) assetsByName[name] = asset
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    val dlUrl = asset.optString("browser_download_url", "")
                    if (dlUrl.isEmpty()) continue
                    val sz = asset.optLong("size", 0L)
                    if (firstApkUrl == null) {
                        firstApkUrl = dlUrl; firstApkName = name; firstApkSize = sz
                    }
                    if (abi.isNotEmpty() && name.contains(abi, ignoreCase = true)) {
                        // Keep scanning: manifest/signature assets are listed after their APK.
                        apkUrl = dlUrl; apkName = name; apkSize = sz
                    }
                    if (name.contains("universal", ignoreCase = true)) {
                        fallbackUniversalUrl = dlUrl; fallbackUniversalName = name; fallbackUniversalSize = sz
                    }
                }
                if (apkUrl == null) {
                    apkUrl = fallbackUniversalUrl ?: firstApkUrl
                    apkName = fallbackUniversalName ?: firstApkName
                    apkSize = if (fallbackUniversalUrl != null) fallbackUniversalSize else firstApkSize
                }
            }

            // Only offer an in-app install when the APK is bound to a valid Ed25519-signed manifest.
            var verifiedUrl: String? = null
            var verifiedSha: String? = null
            var verifiedSize = 0L
            var statusMessage = ""
            if (hasUpdate) {
                val selectedName = apkName
                val selectedUrl = apkUrl
                if (selectedName != null && selectedUrl != null) {
                    val manifestAsset = assetsByName[UpdateVerifier.manifestAssetName(selectedName)]
                    val signatureAsset = assetsByName[UpdateVerifier.signatureAssetName(selectedName)]
                    if (manifestAsset == null || signatureAsset == null) {
                        statusMessage = "الإصدار الجديد لا يتضمن بيانًا موقّعًا؛ لن يُثبَّت تلقائيًا. نزّله يدويًا من صفحة الإصدارات."
                    } else {
                        try {
                            val sigBytes = fetchSmallAsset(
                                signatureAsset.optString("browser_download_url", ""),
                                repo,
                                UpdateVerifier.MAX_MANIFEST_BYTES
                            )
                            val manifestBytes = fetchSmallAsset(
                                manifestAsset.optString("browser_download_url", ""),
                                repo,
                                UpdateVerifier.MAX_MANIFEST_BYTES
                            )
                            val manifest = UpdateVerifier.parseAndVerify(
                                manifestBytes,
                                String(sigBytes, Charsets.UTF_8),
                                tag,
                                selectedName
                            )
                            validateReleaseAssetUrl(selectedUrl, repo)
                            verifiedUrl = selectedUrl
                            verifiedSha = manifest.sha256
                            verifiedSize = manifest.size
                        } catch (e: Exception) {
                            statusMessage = "فشل التحقق من توقيع التحديث: ${e.message ?: "بيان غير صالح"}"
                        }
                    }
                }
            }

            UpdateInfo(
                hasUpdate = hasUpdate,
                currentVersion = currentVer,
                latestVersion = tag.ifEmpty { currentVer },
                title = json.optString("name", tag),
                notes = json.optString("body", ""),
                htmlUrl = json.optString("html_url", "https://github.com/$repo/releases"),
                apkDownloadUrl = verifiedUrl,
                apkAssetName = if (verifiedUrl != null) apkName else null,
                apkAssetSize = verifiedSize,
                apkSha256 = verifiedSha,
                message = statusMessage
            )
        } finally {
            conn.disconnect()
        }
    }
}
