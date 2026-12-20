package com.majra.app.data

import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

object Formatters {
    fun fmtBytes(bytes: Long): String {
        if (bytes < 0) return "0 B"
        val b = bytes.toDouble()
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1_048_576L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
            bytes < 1_073_741_824L -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
            else -> String.format(Locale.US, "%.2f GB", b / 1_073_741_824.0)
        }
    }

    fun fmtDur(seconds: Number): String {
        val s = max(0, seconds.toDouble().roundToInt())
        val h = s / 3600
        val m = (s % 3600) / 60
        val x = s % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, x)
        } else {
            String.format(Locale.US, "%d:%02d", m, x)
        }
    }

    fun fmtSpeed(bytesPerSec: Double): String {
        if (bytesPerSec <= 0.0 || bytesPerSec.isNaN()) return "0 KB/s"
        val mb = bytesPerSec / (1024.0 * 1024.0)
        return if (mb < 0.1) {
            val kb = bytesPerSec / 1024.0
            if (kb < 10) String.format(Locale.US, "%.1f KB/s", kb)
            else String.format(Locale.US, "%d KB/s", kb.roundToInt())
        } else {
            if (mb < 10) String.format(Locale.US, "%.2f MB/s", mb)
            else String.format(Locale.US, "%.1f MB/s", mb)
        }
    }

    fun fmtViews(views: Long): String {
        return when {
            views >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", views / 1e9)
            views >= 1_000_000L -> String.format(Locale.US, "%.1fM", views / 1e6)
            views >= 1_000L -> "${(views / 1e3).roundToInt()}K"
            else -> views.toString()
        }
    }

    fun parseTime(input: String?): Double? {
        if (input == null) return null
        val s = input.trim()
        if (s.isEmpty()) return null
        val parts = s.split(":")
        if (parts.isEmpty() || parts.size > 3) return null
        val nums = parts.map { it.toDoubleOrNull() ?: return null }
        if (nums.any { !it.isFinite() || it < 0 }) return null
        return when (nums.size) {
            1 -> nums[0]
            2 -> nums[0] * 60.0 + nums[1]
            else -> nums[0] * 3600.0 + nums[1] * 60.0 + nums[2]
        }
    }

    /**
     * Sanitizes media filenames and enforces a safe UTF-8 byte ceiling (Parabolic EnsurePathSize pattern)
     * so long Arabic/emoji titles never exceed Android/Linux's 255-byte filename limit.
     */
    fun sanitizeName(raw: String, maxLen: Int = 70, maxBytes: Int = 180): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "-")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', ' ')
            .take(maxLen)
            .ifEmpty { "majra_media" }

        val bytes = cleaned.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return cleaned

        val sb = StringBuilder()
        var used = 0
        var i = 0
        while (i < cleaned.length) {
            val cp = cleaned.codePointAt(i)
            val charCount = Character.charCount(cp)
            val piece = cleaned.substring(i, i + charCount)
            val pieceBytes = piece.toByteArray(Charsets.UTF_8).size
            if (used + pieceBytes > maxBytes) break
            sb.append(piece)
            used += pieceBytes
            i += charCount
        }
        return sb.toString().trim().trimEnd('.', ' ').ifEmpty { "majra_media" }
    }

    fun formatHourMinute(timestampMs: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        return String.format(
            Locale.US,
            "%02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE)
        )
    }

    fun estimateVideoBytes(quality: VideoQuality?, durationSec: Double): Long {
        val mbps = (quality?.mbps ?: 4.0).coerceAtLeast(0.5)
        return ((mbps * 1_000_000.0 / 8.0) * durationSec.coerceAtLeast(0.0)).toLong()
    }

    fun estimateAudioBytes(audio: AudioFormatOption?, durationSec: Double): Long {
        val kbps = (audio?.kbps ?: 320).toDouble()
        return ((kbps * 1000.0 / 8.0) * durationSec.coerceAtLeast(0.0)).toLong()
    }

    fun relativeAgeAr(uploadDateYyyymmdd: String?): String {
        if (uploadDateYyyymmdd == null || uploadDateYyyymmdd.length != 8) return "حديثًا"
        return try {
            val y = uploadDateYyyymmdd.substring(0, 4).toInt()
            val m = uploadDateYyyymmdd.substring(4, 6).toInt() - 1
            val d = uploadDateYyyymmdd.substring(6, 8).toInt()
            val uploaded = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0) }
            val diffDays = ((System.currentTimeMillis() - uploaded.timeInMillis) / 86_400_000L).coerceAtLeast(0)
            when {
                diffDays < 7 -> "هذا الأسبوع"
                diffDays < 30 -> "قبل ${diffDays / 7} أسابيع"
                diffDays < 365 -> "قبل ${diffDays / 30} أشهر"
                else -> "قبل ${diffDays / 365} سنوات"
            }
        } catch (_: Exception) {
            "حديثًا"
        }
    }
}
