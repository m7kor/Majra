package com.majra.app.data

import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Minimal Base64 codec (works down to API 24, no android.util.Base64 dependency in unit tests). */
internal object MiniBase64 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    fun decode(input: String): ByteArray? {
        val s = input.filterNot { it.isWhitespace() }
        if (s.isEmpty() || s.length % 4 == 1) return null
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (ch in s) {
            if (ch == '=') break
            val v = ALPHABET.indexOf(ch)
            if (v < 0) return null
            buffer = ((buffer shl 6) or v) and 0xFFFFFF
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    fun encode(bytes: ByteArray): String {
        val sb = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else 0
            sb.append(ALPHABET[b0 shr 2])
            sb.append(ALPHABET[((b0 and 0x03) shl 4) or (b1 shr 4)])
            sb.append(if (i + 1 < bytes.size) ALPHABET[((b1 and 0x0F) shl 2) or (b2 shr 6)] else '=')
            sb.append(if (i + 2 < bytes.size) ALPHABET[b2 and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }
}

data class UpdateManifest(
    val version: String,
    val assetName: String,
    val sha256: String,
    val size: Long
)

/**
 * Verifies signed release manifests (Ed25519) with the public key embedded in the app.
 * This is the same trust anchor used by the Windows updater (backend/update_security.py).
 */
object UpdateVerifier {
    const val PUBLIC_KEY_B64 = "n66U6lJ7g+M50qL5YhP26/7RLEx9YOOZ14dM+3ZAUyI="

    const val MANIFEST_SUFFIX = ".manifest.json"
    const val SIGNATURE_SUFFIX = ".manifest.json.sig"
    const val MAX_MANIFEST_BYTES = 64 * 1024
    const val MIN_APK_BYTES = 100_000L
    const val MAX_APK_BYTES = 300L * 1024L * 1024L

    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun normalizeVersion(version: String): String = version.trim().trimStart('v', 'V')

    fun manifestAssetName(assetName: String): String = "$assetName$MANIFEST_SUFFIX"

    fun signatureAssetName(assetName: String): String = "$assetName$SIGNATURE_SUFFIX"

    fun parseAndVerify(
        manifestBytes: ByteArray,
        signatureBase64: String,
        expectedVersion: String,
        expectedAssetName: String,
        publicKeyB64: String = PUBLIC_KEY_B64
    ): UpdateManifest {
        if (manifestBytes.isEmpty() || manifestBytes.size > MAX_MANIFEST_BYTES) {
            throw IllegalArgumentException("حجم بيان التحديث غير صالح")
        }
        val signature = MiniBase64.decode(signatureBase64)
            ?: throw IllegalArgumentException("ترميز توقيع التحديث غير صالح")
        if (signature.size != 64) {
            throw IllegalArgumentException("طول توقيع التحديث غير صالح")
        }
        val keyBytes = MiniBase64.decode(publicKeyB64)
            ?: throw IllegalArgumentException("المفتاح العام للتحديث غير صالح")
        if (keyBytes.size != 32) {
            throw IllegalArgumentException("المفتاح العام للتحديث غير صالح")
        }
        val verifier = Ed25519Signer()
        verifier.init(false, Ed25519PublicKeyParameters(keyBytes, 0))
        verifier.update(manifestBytes, 0, manifestBytes.size)
        if (!verifier.verifySignature(signature)) {
            throw IllegalArgumentException("توقيع بيان التحديث غير صالح")
        }
        val manifest = parseManifest(JSONObject(String(manifestBytes, Charsets.UTF_8)))
        if (normalizeVersion(manifest.version) != normalizeVersion(expectedVersion)) {
            throw IllegalArgumentException("إصدار بيان التحديث لا يطابق الإصدار المنشور")
        }
        if (manifest.assetName != expectedAssetName) {
            throw IllegalArgumentException("اسم ملف التحديث لا يطابق البيان الموقّع")
        }
        return manifest
    }

    fun parseManifest(json: JSONObject): UpdateManifest {
        val version = json.optString("version", "").trim()
        val assetName = json.optString("asset_name", "").trim()
        val sha256 = json.optString("sha256", "").trim().lowercase()
        val size = json.optLong("size", -1L)
        if (version.isEmpty()) throw IllegalArgumentException("رقم إصدار التحديث مفقود")
        if (assetName.isEmpty() || assetName.contains('/') || assetName.contains('\\')) {
            throw IllegalArgumentException("اسم ملف التحديث غير صالح")
        }
        if (!SHA256_REGEX.matches(sha256)) throw IllegalArgumentException("بصمة SHA-256 غير صالحة")
        if (size < MIN_APK_BYTES || size > MAX_APK_BYTES) {
            throw IllegalArgumentException("حجم التحديث غير مسموح به")
        }
        return UpdateManifest(version, assetName, sha256, size)
    }
}
