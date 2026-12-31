package com.majra.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class DownloadMode(val id: String, val labelAr: String) {
    AV("av", "فيديو + صوت"),
    VIDEO_ONLY("v", "فيديو فقط"),
    AUDIO_ONLY("a", "صوت فقط")
}

@Serializable
enum class ContainerFormat(val id: String, val label: String, val noteAr: String) {
    MP4("mp4", "MP4", "الأكثر توافقًا"),
    MKV("mkv", "MKV", "يدعم كل الترميزات"),
    WEBM("webm", "WEBM", "VP9 / Opus")
}

@Serializable
enum class VideoCodecMode(val id: String, val labelAr: String) {
    COMPAT_H264("compat", "توافق كامل (H.264)"),
    ORIGINAL("original", "الأصلي (بدون تحويل)")
}

@Serializable
enum class SubtitleOption(val id: String, val labelAr: String) {
    NONE("none", "بدون ترجمة"),
    AR_EMBED("ar-e", "عربية · مدمجة بالملف"),
    AR_SRT("ar-s", "عربية · ملف SRT منفصل"),
    EN_SRT("en-s", "إنجليزية · ملف SRT منفصل")
}

@Serializable
enum class NotifyMode(val id: String, val labelAr: String) {
    SOUND("sound", "إشعار + نغمة"),
    NOTIFY("notify", "إشعار فقط"),
    SILENT("silent", "صامت")
}

@Serializable
enum class JobStatus {
    QUEUED,
    META,
    DOWNLOADING,
    MERGING,
    DONE,
    CANCELLED,
    ERROR
}

@Serializable
data class VideoQuality(
    val id: String,
    val res: Int,
    val label: String,
    val name: String,
    val fps: Int = 30,
    val codec: String = "H.264",
    val mbps: Double = 0.0,
    val hdr: Boolean = false,
    val best: Boolean = false,
    val compat: Boolean = false
)

@Serializable
data class AudioFormatOption(
    val id: String,
    val res: String,
    val label: String,
    val note: String,
    val ext: String,
    val kbps: Int
)

val AUDIO_FORMATS = listOf(
    AudioFormatOption("opus160", "160k", "Opus", "أعلى جودة متاحة", "opus", 160),
    AudioFormatOption("m4a128", "128k", "M4A · AAC", "صوت AAC متوافق", "m4a", 128),
    AudioFormatOption("mp3320", "320k", "MP3", "توافق واسع مع كل الأجهزة", "mp3", 320),
    AudioFormatOption("mp3192", "192k", "MP3", "حجم أقل بجودة جيدة", "mp3", 192),
    AudioFormatOption("flac", "FLAC", "FLAC", "بدون فقد · تحويل من المصدر", "flac", 850),
    AudioFormatOption("wav", "WAV", "WAV", "صوت غير مضغوط (PCM)", "wav", 1411)
)

@Serializable
data class VideoMetadata(
    val id: String,
    val url: String,
    val platform: String,
    val title: String,
    val channel: String,
    val duration: Int,
    val views: Long,
    val age: String,
    val thumb: String,
    val videoQualities: List<VideoQuality>,
    val previewStreamUrl: String = "",
    val previewHeaders: Map<String, String> = emptyMap()
)

@Serializable
data class DownloadRequest(
    val url: String,
    val videoId: String,
    val title: String,
    val channel: String,
    val thumb: String,
    val duration: Int,
    val mode: DownloadMode = DownloadMode.AV,
    val quality: VideoQuality? = null,
    val audio: AudioFormatOption = AUDIO_FORMATS.first(),
    val container: ContainerFormat = ContainerFormat.MP4,
    val codecMode: VideoCodecMode = VideoCodecMode.COMPAT_H264,
    val subs: SubtitleOption = SubtitleOption.NONE,
    val thumbOn: Boolean = true,
    val metaOn: Boolean = true,
    val sponsorBlock: Boolean = false,
    val splitChapters: Boolean = false,
    val embedChapters: Boolean = false,
    val trim: Boolean = false,
    val fromSeconds: Double = 0.0,
    val toSeconds: Double = 0.0,
    val filename: String = ""
)

@Serializable
data class DownloadJobState(
    val id: String,
    val videoId: String,
    val url: String,
    val title: String,
    val channel: String,
    val thumb: String,
    val filename: String,
    val status: JobStatus = JobStatus.QUEUED,
    val error: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Double = 0.0,
    val etaSeconds: Int = 0,
    val percent: Float = 0f,
    val stageText: String = "في الانتظار",
    val finalUri: String = "",
    val finalPath: String = "",
    val mimeType: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class HistoryItem(
    val id: String,
    val videoId: String = "",
    val url: String,
    val title: String,
    val channel: String = "",
    val thumb: String = "",
    val filename: String,
    val status: JobStatus,
    val error: String = "",
    val sizeBytes: Long = 0L,
    val finalUri: String = "",
    val finalPath: String = "",
    val mimeType: String = "",
    val qualityLabel: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class AppSettings(
    val darkTheme: Boolean = true,
    val language: String = "ar",
    val maxConcurrent: Int = 3,
    val speedLimitMb: Int = 0, // 0 = unlimited
    val notifyMode: NotifyMode = NotifyMode.SOUND,
    val systemNotifications: Boolean = true,
    val githubRepo: String = "m7kor/Majra",
    val autoCheckUpdate: Boolean = true,
    val useAria2c: Boolean = false,
    val allowAllPlatforms: Boolean = false,
    val proxyUrl: String = ""
)

enum class ToastKind { OK, WARN, ERR, INFO }

data class ToastMessage(
    val id: Long,
    val kind: ToastKind,
    val title: String,
    val message: String = "",
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

data class UpdateInfo(
    val hasUpdate: Boolean,
    val currentVersion: String,
    val latestVersion: String,
    val title: String = "",
    val notes: String = "",
    val htmlUrl: String = "",
    val apkDownloadUrl: String? = null,
    val apkAssetName: String? = null,
    val apkAssetSize: Long = 0L,
    val apkSha256: String? = null,
    val message: String = ""
)

@Serializable
data class PersistedDownload(
    val id: String,
    val request: DownloadRequest,
    val state: String = QUEUE_STATE_QUEUED
) {
    companion object {
        const val QUEUE_STATE_QUEUED = "QUEUED"
        const val QUEUE_STATE_RUNNING = "RUNNING"
    }
}

data class MonitorStats(
    val active: Int = 0,
    val queued: Int = 0,
    val done: Int = 0,
    val totalSpeedBytesPerSec: Double = 0.0,
    val sessionBytes: Long = 0L,
    val speedHistoryMb: List<Float> = emptyList()
)
