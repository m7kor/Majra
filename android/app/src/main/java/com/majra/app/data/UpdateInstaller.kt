package com.majra.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID

object UpdateInstaller {
    private const val MAX_REDIRECTS = 5
    private val SAFE_CHARS = Regex("""[^A-Za-z0-9._-]""")
    private val SHA256_REGEX = Regex("""^[0-9a-fA-F]{64}$""")

    private fun updatesDir(context: Context): File =
        File(context.cacheDir, "updates").apply { mkdirs() }

    /** Reduces any server-supplied asset name to a plain, safe .apk file name. */
    fun sanitizeApkName(raw: String): String {
        val base = raw.replace('\\', '/').trim().substringAfterLast('/').trim()
        if (base.isEmpty() || base == "." || base == ".." || base.startsWith(".")) return "Majra-update.apk"
        val safe = base.replace(SAFE_CHARS, "_")
        if (safe.isEmpty() || safe == "." || safe == "..") return "Majra-update.apk"
        return if (safe.endsWith(".apk", ignoreCase = true)) safe else "$safe.apk"
    }

    private fun validateGithubHttpsUrl(url: String): String {
        val parsed = URL(url)
        val host = parsed.host.lowercase()
        val secure = parsed.protocol == "https" && (parsed.port == -1 || parsed.port == 443)
        val allowedHost = host == "github.com" || host == "githubusercontent.com" || host.endsWith(".githubusercontent.com")
        if (!secure || !allowedHost) {
            throw IllegalStateException("رابط تحديث غير مسموح به")
        }
        return url
    }

    private fun sha256Hex(bytes: ByteArray): String =
        bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        assetName: String,
        expectedSha256: String,
        expectedSize: Long,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching<File> {
            if (!SHA256_REGEX.matches(expectedSha256)) {
                throw IllegalStateException("التحديث لا يحمل بصمة SHA-256 موقّعة")
            }
            if (expectedSize < UpdateVerifier.MIN_APK_BYTES || expectedSize > UpdateVerifier.MAX_APK_BYTES) {
                throw IllegalStateException("حجم التحديث غير مسموح به")
            }
            val dir = updatesDir(context)
            val dirCanonical = dir.canonicalFile
            val safeName = sanitizeApkName(assetName)
            val target = File(dirCanonical, safeName).canonicalFile
            if (target.parentFile?.canonicalPath != dirCanonical.path) {
                throw IllegalStateException("اسم ملف تحديث غير آمن")
            }
            val temp = File(dirCanonical, ".update-${UUID.randomUUID()}.part").canonicalFile
            if (temp.parentFile?.canonicalPath != dirCanonical.path) {
                throw IllegalStateException("مسار مؤقت غير آمن")
            }
            dirCanonical.listFiles()?.filter { it.name != temp.name }?.forEach { it.delete() }

            var current = validateGithubHttpsUrl(downloadUrl.trim())
            var redirects = 0
            var completed = false
            var result: File? = null
            try {
                downloadLoop@ while (true) {
                    val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 20_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "Majra-Android")
                    }
                    try {
                        val code = conn.responseCode
                        if (code in 300..399) {
                            if (++redirects > MAX_REDIRECTS) throw IllegalStateException("عدد إعادات توجيه التحديث كبير")
                            val location = conn.getHeaderField("Location")
                                ?: throw IllegalStateException("إعادة توجيه بدون عنوان")
                            current = validateGithubHttpsUrl(URL(URL(current), location).toString())
                            continue@downloadLoop
                        }
                        if (code !in 200..299) {
                            throw IllegalStateException("فشل تنزيل التحديث ($code)")
                        }
                        val totalBytes = conn.contentLengthLong
                        if (totalBytes > 0L && totalBytes != expectedSize) {
                            throw IllegalStateException("حجم التحديث المعلن لا يطابق البيان الموقّع")
                        }
                        val digest = MessageDigest.getInstance("SHA-256")
                        var downloaded = 0L
                        conn.inputStream.use { input ->
                            temp.outputStream().use { out ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    downloaded += read
                                    if (downloaded > expectedSize || downloaded > UpdateVerifier.MAX_APK_BYTES) {
                                        throw IllegalStateException("ملف التحديث يتجاوز الحجم الموقّع")
                                    }
                                    digest.update(buffer, 0, read)
                                    out.write(buffer, 0, read)
                                    if (totalBytes > 0L) {
                                        onProgress(((downloaded.toDouble() / totalBytes) * 100.0).toFloat().coerceIn(0f, 100f))
                                    }
                                }
                            }
                        }
                        if (downloaded != expectedSize) {
                            throw IllegalStateException("ملف التحديث غير مكتمل")
                        }
                        val actualSha = sha256Hex(digest.digest())
                        if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
                            throw IllegalStateException("بصمة SHA-256 لملف التحديث غير مطابقة للبيان الموقّع")
                        }
                        temp.setReadable(true, false)
                        if (target.exists()) target.delete()
                        if (!temp.renameTo(target)) {
                            temp.copyTo(target, overwrite = true)
                            temp.delete()
                        }
                        completed = true
                        onProgress(100f)
                        result = target
                        break@downloadLoop
                    } finally {
                        conn.disconnect()
                    }
                }
            } finally {
                if (!completed) temp.delete()
            }
            result ?: throw IllegalStateException("فشل تنزيل التحديث")
        }
    }

    fun launchInstaller(context: Context, apkFile: File): Boolean {
        return runCatching {
            val dirCanonical = updatesDir(context).canonicalFile
            val apkCanonical = apkFile.canonicalFile
            if (apkCanonical.parentFile?.canonicalPath != dirCanonical.path) {
                return false
            }
            if (!apkCanonical.name.endsWith(".apk", ignoreCase = true)) return false
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkCanonical
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
