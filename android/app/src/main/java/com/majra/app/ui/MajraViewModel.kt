package com.majra.app.ui

import android.app.Application
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.majra.app.MajraApp
import com.majra.app.R
import com.majra.app.data.AUDIO_FORMATS
import com.majra.app.data.AppSettings
import com.majra.app.data.AudioFormatOption
import com.majra.app.data.ContainerFormat
import com.majra.app.data.DownloadJobState
import com.majra.app.data.DownloadMode
import com.majra.app.data.DownloadRequest
import com.majra.app.data.Formatters
import com.majra.app.data.HistoryItem
import com.majra.app.data.JobStatus
import com.majra.app.data.MonitorStats
import com.majra.app.data.NotifyMode
import com.majra.app.data.SubtitleOption
import com.majra.app.data.ToastKind
import com.majra.app.data.ToastMessage
import com.majra.app.data.UpdateChecker
import com.majra.app.data.UpdateInfo
import com.majra.app.data.UpdateInstaller
import com.majra.app.data.UrlValidator
import com.majra.app.data.VideoCodecMode
import com.majra.app.data.VideoMetadata
import com.majra.app.data.VideoQuality
import com.majra.app.engine.MajraEngine
import com.majra.app.engine.MediaStoreSaver
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class PickerState(
    val mode: DownloadMode = DownloadMode.AV,
    val selectedQuality: VideoQuality? = null,
    val selectedAudio: AudioFormatOption = AUDIO_FORMATS.first(),
    val container: ContainerFormat = ContainerFormat.MP4,
    val codecMode: VideoCodecMode = VideoCodecMode.COMPAT_H264,
    val subs: SubtitleOption = SubtitleOption.NONE,
    val thumbOn: Boolean = true,
    val metaOn: Boolean = true,
    val sponsorBlock: Boolean = false,
    val splitChapters: Boolean = false,
    val embedChapters: Boolean = false,
    val trim: Boolean = false,
    val trimFrom: String = "0:00",
    val trimTo: String = "0:00",
    val fileName: String = "",
    val nameTouched: Boolean = false
)

enum class HistoryFilter(val labelAr: String) {
    ALL("الكل"),
    DONE("مكتمل"),
    CANCELLED("ملغى")
}

class MajraViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MajraApp
    private val engine = app.engine
    private val settingsRepo = app.settingsRepo
    private val historyRepo = app.historyRepo

    val activeJobs: StateFlow<List<DownloadJobState>> = engine.activeJobs
    val history: StateFlow<List<HistoryItem>> = historyRepo.history
    val monitorStats: StateFlow<MonitorStats> = engine.monitorStats
    val engineReady: StateFlow<Boolean> = engine.initialized
    val engineInitError: StateFlow<String?> = engine.initError

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _inputError = MutableStateFlow<String?>(null)
    val inputError: StateFlow<String?> = _inputError.asStateFlow()

    private val _analyzing = MutableStateFlow(false)
    val analyzing: StateFlow<Boolean> = _analyzing.asStateFlow()

    private val _currentMeta = MutableStateFlow<VideoMetadata?>(null)
    val currentMeta: StateFlow<VideoMetadata?> = _currentMeta.asStateFlow()

    private val _picker = MutableStateFlow(PickerState())
    val picker: StateFlow<PickerState> = _picker.asStateFlow()

    private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)
    val historyFilter: StateFlow<HistoryFilter> = _historyFilter.asStateFlow()

    private val _historyQuery = MutableStateFlow("")
    val historyQuery: StateFlow<String> = _historyQuery.asStateFlow()

    private val _settingsOpen = MutableStateFlow(false)
    val settingsOpen: StateFlow<Boolean> = _settingsOpen.asStateFlow()

    private val _toast = MutableStateFlow<ToastMessage?>(null)
    val toast: StateFlow<ToastMessage?> = _toast.asStateFlow()

    private val _updateChecking = MutableStateFlow(false)
    val updateChecking: StateFlow<Boolean> = _updateChecking.asStateFlow()

    private val _updateStatusMsg = MutableStateFlow("")
    val updateStatusMsg: StateFlow<String> = _updateStatusMsg.asStateFlow()

    private val _updateInfo = MutableStateFlow<UpdateInfo?>(null)
    val updateInfo: StateFlow<UpdateInfo?> = _updateInfo.asStateFlow()

    private val _updateDownloading = MutableStateFlow(false)
    val updateDownloading: StateFlow<Boolean> = _updateDownloading.asStateFlow()

    private val _updateDownloadProgress = MutableStateFlow(0f)
    val updateDownloadProgress: StateFlow<Float> = _updateDownloadProgress.asStateFlow()

    private val _ytdlpUpdating = MutableStateFlow(false)
    val ytdlpUpdating: StateFlow<Boolean> = _ytdlpUpdating.asStateFlow()

    private val _hasCookies = MutableStateFlow(engine.hasCookies())
    val hasCookies: StateFlow<Boolean> = _hasCookies.asStateFlow()

    private val _cookiesLoginOpen = MutableStateFlow(false)
    val cookiesLoginOpen: StateFlow<Boolean> = _cookiesLoginOpen.asStateFlow()

    private val _previewFilePath = MutableStateFlow<String?>(null)
    val previewFilePath: StateFlow<String?> = _previewFilePath.asStateFlow()

    private val _previewLoading = MutableStateFlow(false)
    val previewLoading: StateFlow<Boolean> = _previewLoading.asStateFlow()

    private val _previewError = MutableStateFlow<String?>(null)
    val previewError: StateFlow<String?> = _previewError.asStateFlow()

    private var previewJob: Job? = null

    private var toastJob: Job? = null
    private var toastCounter = 0L

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow.collectLatest { st ->
                _settings.value = st
            }
        }
        viewModelScope.launch {
            engine.completionEvents.collectLatest { item ->
                when (item.status) {
                    JobStatus.DONE -> {
                        if (_settings.value.notifyMode != NotifyMode.SILENT) {
                            showToast(
                                kind = ToastKind.OK,
                                title = "اكتمل التحميل وحُفظ الملف",
                                message = item.filename,
                                actionLabel = "فتح",
                                onAction = { openFile(item) }
                            )
                            if (_settings.value.systemNotifications) {
                                postCompletionNotification(item)
                            }
                        }
                        if (_settings.value.notifyMode == NotifyMode.SOUND) {
                            playCompletionChime()
                        }
                    }
                    JobStatus.ERROR -> {
                        showToast(ToastKind.ERR, "فشل التحميل", item.error)
                    }
                    else -> Unit
                }
            }
        }
        // Silent automatic GitHub update check on startup
        viewModelScope.launch {
            delay(4500)
            if (_settings.value.autoCheckUpdate) {
                checkForUpdates(manual = false)
            }
        }
    }

    fun showToast(
        kind: ToastKind,
        title: String,
        message: String = "",
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        toastJob?.cancel()
        val id = ++toastCounter
        _toast.value = ToastMessage(id, kind, title, message, actionLabel, onAction)
        toastJob = viewModelScope.launch {
            delay(if (actionLabel != null) 6000L else 4200L)
            if (_toast.value?.id == id) _toast.value = null
        }
    }

    private fun postCompletionNotification(item: HistoryItem) {
        runCatching {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(item.finalUri), item.mimeType.ifEmpty { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val openPending = PendingIntent.getActivity(
                app,
                item.id.hashCode(),
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType.ifEmpty { "*/*" }
                putExtra(Intent.EXTRA_STREAM, Uri.parse(item.finalUri))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val sharePending = PendingIntent.getActivity(
                app,
                item.id.hashCode() + 1,
                Intent.createChooser(shareIntent, "مشاركة الملف").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(app, MajraApp.CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_stat_majra)
                .setContentTitle("اكتمل التحميل")
                .setContentText(item.filename)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .addAction(0, "فتح", openPending)
                .addAction(0, "مشاركة", sharePending)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(item.id.hashCode(), notif)
        }
    }

    fun dismissToast() {
        _toast.value = null
    }

    private fun playCompletionChime() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(app, uri)?.play()
        }
    }

    fun onUrlInputChange(value: String) {
        _urlInput.value = value
        _inputError.value = null
    }

    fun handleSharedText(text: String) {
        val url = UrlValidator.extractFirstUrl(text, _settings.value.allowAllPlatforms) ?: return
        _urlInput.value = url
        showToast(ToastKind.INFO, "تم التقاط الرابط", "جارٍ التحليل…")
        analyze(url)
    }

    fun analyze(rawUrl: String = _urlInput.value) {
        if (_analyzing.value) return
        val allowAll = _settings.value.allowAllPlatforms
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            _inputError.value = if (allowAll) "يرجى إدخال رابط فيديو أو صوت صالح"
            else "يرجى إدخال رابط فيديو من يوتيوب أو تيك توك أو إنستغرام أو X"
            return
        }
        val allUrls = UrlValidator.extractAllUrls(trimmed, allowAll)
        val validUrl = try {
            if (allUrls.isNotEmpty()) allUrls.first() else UrlValidator.validate(trimmed, allowAll)
        } catch (e: IllegalArgumentException) {
            _inputError.value = e.message
            return
        }

        // Batch download support (Parabolic BatchFileEntry pattern): if user pasted 2+ URLs, queue the rest!
        if (allUrls.size > 1) {
            val extras = allUrls.drop(1)
            viewModelScope.launch {
                var added = 0
                extras.take(15).forEach { u ->
                    runCatching {
                        engine.enqueueJob(
                            DownloadRequest(
                                url = u,
                                videoId = u.hashCode().toUInt().toString(16),
                                title = u,
                                channel = UrlValidator.detectPlatform(u),
                                thumb = "",
                                duration = 0
                            )
                        )
                        added++
                    }
                }
                if (added > 0) {
                    showToast(ToastKind.INFO, "تمت إضافة $added روابط إضافية للقائمة")
                }
            }
        }

        _inputError.value = null
        _analyzing.value = true
        viewModelScope.launch {
            try {
                val meta = engine.analyzeUrl(validUrl)
                _currentMeta.value = meta
                val defaultQ = meta.videoQualities.firstOrNull { it.compat }
                    ?: meta.videoQualities.firstOrNull()
                val initial = PickerState(
                    selectedQuality = defaultQ,
                    trimFrom = Formatters.fmtDur(0),
                    trimTo = Formatters.fmtDur(meta.duration)
                )
                _picker.value = syncAutoFilename(meta, initial)
                showToast(ToastKind.OK, "تم جلب بيانات الفيديو بنجاح", meta.title)
            } catch (e: Exception) {
                _inputError.value = e.message ?: "تعذر تحليل الرابط"
            } finally {
                _analyzing.value = false
            }
        }
    }

    fun closeVideoCard() {
        clearPreviewState()
        _currentMeta.value = null
    }

    fun prepareTrimPreview(forceRetry: Boolean = false) {
        val meta = _currentMeta.value ?: return
        if (!forceRetry && (_previewFilePath.value != null || _previewLoading.value)) return
        previewJob?.cancel()
        _previewError.value = null
        _previewLoading.value = true
        previewJob = viewModelScope.launch {
            val res = engine.preparePreviewVideo(meta.url)
            _previewLoading.value = false
            res.onSuccess { file ->
                _previewFilePath.value = file.absolutePath
            }.onFailure { err ->
                _previewError.value = MajraEngine.localizeErrorAr(err.message.orEmpty())
            }
        }
    }

    private fun clearPreviewState() {
        previewJob?.cancel()
        previewJob = null
        _previewFilePath.value = null
        _previewLoading.value = false
        _previewError.value = null
        engine.clearPreviewCache()
    }

    fun updatePicker(transform: (PickerState) -> PickerState) {
        val meta = _currentMeta.value ?: return
        val prevTrim = _picker.value.trim
        val next = transform(_picker.value)
        _picker.value = if (!next.nameTouched) syncAutoFilename(meta, next) else next
        if (!prevTrim && next.trim) {
            prepareTrimPreview()
        }
    }

    fun resetFileName() {
        val meta = _currentMeta.value ?: return
        _picker.value = syncAutoFilename(meta, _picker.value.copy(nameTouched = false))
    }

    private fun syncAutoFilename(meta: VideoMetadata, p: PickerState): PickerState {
        val badge = if (p.mode == DownloadMode.AUDIO_ONLY) p.selectedAudio.res else (p.selectedQuality?.label ?: "1080p")
        val ext = if (p.mode == DownloadMode.AUDIO_ONLY) p.selectedAudio.ext else p.container.id
        val trimTag = if (p.trim) " [مقصوص]" else ""
        val name = "${Formatters.sanitizeName(meta.title)} [$badge]$trimTag.$ext"
        return p.copy(fileName = name)
    }

    fun effectiveDurationSec(): Double? {
        val meta = _currentMeta.value ?: return null
        val p = _picker.value
        if (!p.trim) return meta.duration.toDouble()
        val f = Formatters.parseTime(p.trimFrom) ?: return null
        val t = Formatters.parseTime(p.trimTo) ?: return null
        if (f < 0 || t <= f || (meta.duration > 0 && t > meta.duration + 1.0)) return null
        return t - f
    }

    fun enqueueCurrent() {
        val meta = _currentMeta.value ?: return
        val p = _picker.value
        val dur = effectiveDurationSec()
        if (dur == null) {
            showToast(ToastKind.ERR, "أوقات القص غير صالحة", "صحّح حقلَي «من / إلى» ثم أعد المحاولة")
            return
        }

        val fromSec = if (p.trim) (Formatters.parseTime(p.trimFrom) ?: 0.0) else 0.0
        val toSec = if (p.trim) (Formatters.parseTime(p.trimTo) ?: meta.duration.toDouble()) else meta.duration.toDouble()

        val req = DownloadRequest(
            url = meta.url,
            videoId = meta.id,
            title = meta.title,
            channel = meta.channel,
            thumb = meta.thumb,
            duration = meta.duration,
            mode = p.mode,
            quality = p.selectedQuality ?: meta.videoQualities.firstOrNull(),
            audio = p.selectedAudio,
            container = p.container,
            codecMode = p.codecMode,
            subs = p.subs,
            thumbOn = p.thumbOn,
            metaOn = p.metaOn,
            sponsorBlock = p.sponsorBlock,
            splitChapters = p.splitChapters,
            embedChapters = p.embedChapters,
            trim = p.trim,
            fromSeconds = fromSec,
            toSeconds = toSec,
            filename = p.fileName
        )

        viewModelScope.launch {
            try {
                engine.enqueueJob(req)
                showToast(ToastKind.OK, "بدأ التحميل بنجاح", meta.title)
                clearPreviewState()
                _currentMeta.value = null
                _urlInput.value = ""
            } catch (e: Exception) {
                showToast(ToastKind.ERR, "فشل بدء التحميل", e.message ?: "")
            }
        }
    }

    fun cancelJob(jobId: String) {
        viewModelScope.launch {
            engine.cancelJob(jobId)
            showToast(ToastKind.INFO, "تم طلب إلغاء التحميل")
        }
    }

    fun retryAllFailed() {
        val failedUrls = historyRepo.history.value
            .filter { it.status == JobStatus.ERROR }
            .map { it.url }
            .distinct()
            .take(15)
        if (failedUrls.isEmpty()) return
        val en = _settings.value.language == "en"
        viewModelScope.launch {
            var count = 0
            failedUrls.forEach { url ->
                runCatching {
                    engine.enqueueJob(
                        DownloadRequest(
                            url = url,
                            videoId = url.hashCode().toUInt().toString(16),
                            title = url,
                            channel = UrlValidator.detectPlatform(url),
                            thumb = "",
                            duration = 0
                        )
                    )
                    count++
                }
            }
            if (count > 0) {
                showToast(
                    ToastKind.INFO,
                    if (en) "Re-queued $count failed download(s)" else "تمت إعادة جدولة $count تحميلات فاشلة"
                )
            }
        }
    }

    fun openFile(item: HistoryItem) {
        if (item.finalUri.isEmpty()) {
            showToast(ToastKind.ERR, "الملف غير متوفر")
            return
        }
        val ok = MediaStoreSaver.openMedia(app, item.finalUri, item.mimeType)
        if (!ok) showToast(ToastKind.ERR, "تعذر تشغيل الملف", "تأكد من وجود مشغل وسائط")
    }

    fun shareFile(item: HistoryItem) {
        if (item.finalUri.isEmpty()) {
            showToast(ToastKind.ERR, "الملف غير متوفر")
            return
        }
        val ok = MediaStoreSaver.shareMedia(app, item.finalUri, item.mimeType)
        if (!ok) showToast(ToastKind.ERR, "تعذر مشاركة الملف")
    }

    fun openDownloadsFolder() {
        val ok = MediaStoreSaver.openDownloadsFolder(app)
        if (!ok) showToast(ToastKind.WARN, "مجلد التحميلات", "Downloads/Majra")
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
    }

    fun setHistoryQuery(query: String) {
        _historyQuery.value = query
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyRepo.clear()
            showToast(ToastKind.INFO, "مُسح السجل بالكامل", "لم تُحذف الملفات المحمّلة")
        }
    }

    fun openSettings() {
        _settingsOpen.value = true
    }

    fun closeSettings() {
        _settingsOpen.value = false
    }

    fun toggleTheme() {
        viewModelScope.launch {
            settingsRepo.update { it.copy(darkTheme = !it.darkTheme) }
        }
    }

    fun toggleLanguage() {
        viewModelScope.launch {
            settingsRepo.update {
                it.copy(language = if (it.language == "en") "ar" else "en")
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            settingsRepo.update(transform)
        }
    }

    fun resetSettings() {
        viewModelScope.launch {
            settingsRepo.reset()
            showToast(ToastKind.INFO, "استُعيدت الإعدادات الافتراضية")
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (_updateChecking.value) return
        _updateChecking.value = true
        _updateStatusMsg.value = "جارٍ الاتصال بـ GitHub..."
        viewModelScope.launch {
            try {
                val info = UpdateChecker.checkLatestRelease(_settings.value.githubRepo)
                _updateInfo.value = info
                if (info.hasUpdate) {
                    if (info.apkDownloadUrl == null) {
                        val msg = info.message.ifEmpty {
                            "يتوفر إصدار ${info.latestVersion} لكنه لا يحمل بيانًا موقّعًا صالحًا؛ نزّله يدويًا من صفحة الإصدارات."
                        }
                        _updateStatusMsg.value = msg
                        if (manual) showToast(ToastKind.WARN, "التحديث غير موقّع", msg)
                    } else {
                        _updateStatusMsg.value = "يتوفر تحديث جديد موقّع: ${info.latestVersion}"
                        if (manual) showToast(ToastKind.OK, "يتوفر تحديث جديد (${info.latestVersion})")
                    }
                } else {
                    val msg = info.message.ifEmpty { "أنت على أحدث إصدار بالفعل (${info.currentVersion})" }
                    _updateStatusMsg.value = msg
                    if (manual) showToast(ToastKind.OK, "أحدث إصدار", msg)
                }
            } catch (e: Exception) {
                val err = e.message ?: "تعذر الاتصال بـ GitHub"
                _updateStatusMsg.value = err
                if (manual) showToast(ToastKind.WARN, "تحديثات GitHub", err)
            } finally {
                _updateChecking.value = false
            }
        }
    }

    fun dismissUpdateDialog() {
        if (!_updateDownloading.value) {
            _updateInfo.value = null
            _updateDownloadProgress.value = 0f
        }
    }

    fun downloadAndInstallUpdate(info: UpdateInfo) {
        val url = info.apkDownloadUrl ?: return
        val sha256 = info.apkSha256
        if (sha256.isNullOrBlank()) {
            showToast(ToastKind.ERR, "التحديث غير موقّع", "لا يمكن تثبيت تحديث بدون بصمة موقّعة")
            return
        }
        if (_updateDownloading.value) return
        _updateDownloading.value = true
        _updateDownloadProgress.value = 0f
        viewModelScope.launch {
            val res = UpdateInstaller.downloadApk(
                context = app,
                downloadUrl = url,
                assetName = info.apkAssetName ?: "Majra-${info.latestVersion}.apk",
                expectedSha256 = sha256,
                expectedSize = info.apkAssetSize,
                onProgress = { pct -> _updateDownloadProgress.value = pct }
            )
            _updateDownloading.value = false
            res.onSuccess { apkFile ->
                val ok = UpdateInstaller.launchInstaller(app, apkFile)
                if (!ok) {
                    showToast(ToastKind.ERR, "تعذر فتح مثبّت التطبيقات", "امنح إذن تثبيت التطبيقات من مصادر غير معروفة")
                } else {
                    _updateInfo.value = null
                }
            }.onFailure { err ->
                showToast(ToastKind.ERR, "فشل تنزيل التحديث", err.message ?: "")
            }
        }
    }

    fun updateYtDlpEngine() {
        if (_ytdlpUpdating.value) return
        _ytdlpUpdating.value = true
        viewModelScope.launch {
            val res = engine.updateYtDlp()
            _ytdlpUpdating.value = false
            res.onSuccess { msg ->
                showToast(ToastKind.OK, "محرك yt-dlp", msg)
            }.onFailure { err ->
                showToast(ToastKind.ERR, "فشل تحديث yt-dlp", err.message ?: "")
            }
        }
    }

    fun importCookies(uri: Uri) {
        viewModelScope.launch {
            engine.importCookies(uri).onSuccess {
                _hasCookies.value = engine.hasCookies()
                showToast(ToastKind.OK, "تم استيراد cookies.txt بنجاح")
            }.onFailure { err ->
                showToast(ToastKind.ERR, "تعذر استيراد الكوكيز", err.message ?: "")
            }
        }
    }

    fun openCookiesLogin() {
        _cookiesLoginOpen.value = true
    }

    fun closeCookiesLogin() {
        _cookiesLoginOpen.value = false
    }

    fun saveCookiesFromWebView(domain: String, cookieHeader: String) {
        viewModelScope.launch {
            engine.saveCookiesFromHeader(domain, cookieHeader).onSuccess { count ->
                _hasCookies.value = engine.hasCookies()
                _cookiesLoginOpen.value = false
                showToast(ToastKind.OK, "تم حفظ جلسة تسجيل الدخول", "تم حفظ $count ملف تعريف ارتباط — أعد المحاولة الآن")
            }.onFailure { err ->
                showToast(ToastKind.WARN, "تعذر حفظ الكوكيز", err.message ?: "سجّل الدخول أولًا ثم اضغط حفظ الجلسة")
            }
        }
    }

    fun clearCookies() {
        engine.clearCookies()
        _hasCookies.value = false
        showToast(ToastKind.INFO, "تم حذف ملف الكوكيز")
    }
}
