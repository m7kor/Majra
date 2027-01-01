package com.majra.app.engine

import android.content.Context
import android.net.Uri
import android.util.Log
import com.majra.app.data.AppSettings
import com.majra.app.data.DownloadJobState
import com.majra.app.data.DownloadMode
import com.majra.app.data.DownloadRequest
import com.majra.app.data.Formatters
import com.majra.app.data.HistoryItem
import com.majra.app.data.HistoryRepository
import com.majra.app.data.JobStatus
import com.majra.app.data.MonitorStats
import com.majra.app.data.PersistedDownload
import com.majra.app.data.SubtitleOption
import com.majra.app.data.UrlValidator
import com.majra.app.data.VideoCodecMode
import com.majra.app.data.VideoMetadata
import com.majra.app.data.VideoQuality
import com.majra.app.service.MajraDownloadService
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

class MajraEngine(
    private val context: Context,
    private val historyRepo: HistoryRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    private val queueMutex = Mutex()

    private val workRoot = File(context.cacheDir, "majra_jobs").apply { mkdirs() }
    private val previewRoot = File(context.cacheDir, "majra_preview").apply { mkdirs() }
    // Session cookies and queue state live in noBackupFilesDir so they are never
    // included in Android Auto Backup / device-to-device transfer.
    val cookiesFile: File = File(context.noBackupFilesDir, "cookies.txt")
    private val ytdlpStampFile: File = File(context.noBackupFilesDir, "ytdlp_last_update.txt")
    private val queueStateFile: File = File(context.noBackupFilesDir, "queue_state.json")
    private val legacyCookiesFile: File = File(context.filesDir, "cookies.txt")
    private val legacyPendingQueueFile: File = File(context.filesDir, "pending_queue.json")
    private val queueJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    private val _initialized = MutableStateFlow(false)
    val initialized: StateFlow<Boolean> = _initialized.asStateFlow()

    private val _initError = MutableStateFlow<String?>(null)
    val initError: StateFlow<String?> = _initError.asStateFlow()

    private val _activeJobs = MutableStateFlow<List<DownloadJobState>>(emptyList())
    val activeJobs: StateFlow<List<DownloadJobState>> = _activeJobs.asStateFlow()

    private val _monitorStats = MutableStateFlow(MonitorStats())
    val monitorStats: StateFlow<MonitorStats> = _monitorStats.asStateFlow()

    private val _completionEvents = MutableSharedFlow<HistoryItem>(extraBufferCapacity = 32)
    val completionEvents: SharedFlow<HistoryItem> = _completionEvents.asSharedFlow()

    private val pendingQueue = ArrayDeque<Pair<String, DownloadRequest>>()
    private val runningIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()
    private val timedOutJobs = ConcurrentHashMap.newKeySet<String>()
    /** Durable source of truth for every QUEUED or RUNNING job (survives process death). */
    private val jobRequests = LinkedHashMap<String, PersistedDownload>()
    private val speedHistory = ArrayDeque<Float>()
    private var sessionDoneBytes = 0L

    @Volatile
    private var foregroundStopped = false

    init {
        migrateLegacyState()
        // Periodic monitor ticker (matches Majra desktop 800ms live monitor + sparkline)
        scope.launch {
            while (isActive) {
                delay(800)
                refreshStats()
            }
        }
        // Auto-check yt-dlp update periodically (stamp-limited to once per 24h) so extractors stay fresh
        scope.launch {
            delay(4000)
            while (isActive) {
                maybeAutoUpdateYtDlp()
                delay(6L * 60L * 60L * 1000L)
            }
        }
        // Recover interrupted/pending downloads from last session (Parabolic RecoverableDownload pattern)
        scope.launch {
            delay(1500)
            recoverPendingQueue()
        }
    }

    private fun migrateLegacyState() {
        runCatching {
            if (legacyCookiesFile.exists() && !cookiesFile.exists()) {
                cookiesFile.parentFile?.mkdirs()
                legacyCookiesFile.copyTo(cookiesFile, overwrite = true)
                legacyCookiesFile.delete()
            }
        }
        runCatching {
            if (!legacyPendingQueueFile.exists()) return@runCatching
            val old = queueJson.decodeFromString<List<DownloadRequest>>(legacyPendingQueueFile.readText(Charsets.UTF_8))
            val existing = readPersistedQueue()
            val converted = old.mapIndexed { idx, req ->
                PersistedDownload("j-legacy-$idx-${System.currentTimeMillis() / 1000}", req, PersistedDownload.QUEUE_STATE_QUEUED)
            }
            val merged = (existing + converted).distinctBy { it.id }
            writePersistedQueue(merged)
            legacyPendingQueueFile.delete()
        }
    }

    private fun readPersistedQueue(): List<PersistedDownload> {
        if (!queueStateFile.exists()) return emptyList()
        return runCatching {
            val raw = queueStateFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else queueJson.decodeFromString<List<PersistedDownload>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun writePersistedQueue(items: List<PersistedDownload>) {
        runCatching {
            if (items.isEmpty()) {
                queueStateFile.delete()
                return
            }
            val encoded = queueJson.encodeToString(items)
            val tmp = File(queueStateFile.parentFile, "${queueStateFile.name}.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(queueStateFile)) {
                queueStateFile.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    /** Caller MUST hold queueMutex. Persists every queued and running job. */
    private fun persistQueueLocked() {
        writePersistedQueue(jobRequests.values.toList())
    }

    /** Caller MUST hold queueMutex. Re-queues durable entries left behind by a timeout/service restart. */
    private fun requeuePersistedLocked() {
        for (entry in jobRequests.values.toList()) {
            if (entry.state != PersistedDownload.QUEUE_STATE_QUEUED) continue
            if (runningIds.contains(entry.id)) continue
            if (pendingQueue.any { it.first == entry.id }) continue
            if (jobRequests.size > MAX_QUEUE_SIZE) break
            pendingQueue.addLast(entry.id to entry.request)
            if (_activeJobs.value.none { it.id == entry.id }) {
                _activeJobs.value = _activeJobs.value + DownloadJobState(
                    id = entry.id,
                    videoId = entry.request.videoId,
                    url = entry.request.url,
                    title = entry.request.title,
                    channel = entry.request.channel,
                    thumb = entry.request.thumb,
                    filename = entry.request.filename,
                    status = JobStatus.QUEUED,
                    stageText = "في الانتظار"
                )
            }
        }
    }

    private suspend fun recoverPendingQueue() {
        val recovered = readPersistedQueue()
        // Remove stale working directories whose jobs are no longer tracked.
        runCatching {
            val keep = recovered.map { it.id }.toSet()
            workRoot.listFiles()?.forEach { dir ->
                if (dir.isDirectory && dir.name !in keep && !runningIds.contains(dir.name)) {
                    dir.deleteRecursively()
                }
            }
        }
        if (recovered.isEmpty()) return
        Log.i(TAG, "Recovering ${recovered.size} pending download(s) from previous session")
        var restored = 0
        queueMutex.withLock {
            for (entry in recovered) {
                if (jobRequests.containsKey(entry.id)) continue
                if (jobRequests.size >= MAX_QUEUE_SIZE) break
                val validUrl = runCatching {
                    UrlValidator.validate(entry.request.url, currentSettings.allowAllPlatforms)
                }.getOrNull() ?: continue
                val req = entry.request.copy(url = validUrl)
                jobRequests[entry.id] = PersistedDownload(entry.id, req, PersistedDownload.QUEUE_STATE_QUEUED)
                pendingQueue.addLast(entry.id to req)
                _activeJobs.value = _activeJobs.value + DownloadJobState(
                    id = entry.id,
                    videoId = req.videoId,
                    url = req.url,
                    title = req.title,
                    channel = req.channel,
                    thumb = req.thumb,
                    filename = req.filename,
                    status = JobStatus.QUEUED,
                    stageText = "استئناف بعد إعادة التشغيل"
                )
                restored++
            }
            persistQueueLocked()
        }
        if (restored > 0) {
            foregroundStopped = false
            MajraDownloadService.start(context)
            pumpQueue()
        }
    }

    /**
     * Called from Service.onTimeout() on Android 15+ when the dataSync foreground
     * budget is exhausted. All queued AND running jobs stay in the durable store so
     * they are resumed on the next app start; the service must stop immediately.
     */
    suspend fun onForegroundServiceTimeout() {
        foregroundStopped = true
        val activeIds = mutableListOf<String>()
        queueMutex.withLock {
            activeIds.addAll(runningIds)
            for (id in activeIds) timedOutJobs.add(id)
            for ((id, entry) in jobRequests.toList()) {
                jobRequests[id] = entry.copy(state = PersistedDownload.QUEUE_STATE_QUEUED)
            }
            _activeJobs.value = emptyList()
            persistQueueLocked()
        }
        for (id in activeIds) {
            runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
        }
    }

    private suspend fun maybeAutoUpdateYtDlp() {
        val last = runCatching { ytdlpStampFile.readText().trim().toLong() }.getOrDefault(0L)
        val oneDayMs = 24L * 60L * 60L * 1000L
        if (System.currentTimeMillis() - last < oneDayMs) return
        val res = updateYtDlp()
        if (res.isSuccess) {
            runCatching { ytdlpStampFile.writeText(System.currentTimeMillis().toString()) }
            Log.i(TAG, "Auto-updated yt-dlp: ${res.getOrNull()}")
        }
    }

    fun applySettings(settings: AppSettings) {
        currentSettings = settings
    }

    suspend fun ensureInitialized(): Boolean = initMutex.withLock {
        if (_initialized.value) return true
        return withContext(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(context)
                FFmpeg.getInstance().init(context)
                runCatching { Aria2c.getInstance().init(context) }
                _initError.value = null
                _initialized.value = true
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize yt-dlp/ffmpeg", e)
                _initError.value = e.message ?: "تعذر تهيئة محرك yt-dlp"
                false
            }
        }
    }

    suspend fun updateYtDlp(): Result<String> = withContext(Dispatchers.IO) {
        if (!ensureInitialized()) {
            return@withContext Result.failure(IllegalStateException(_initError.value ?: "المحرك غير جاهز"))
        }
        runCatching {
            val status = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            when (status) {
                YoutubeDL.UpdateStatus.DONE -> "تم تحديث محرك yt-dlp بنجاح"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "محرك yt-dlp محدّث بالفعل"
                else -> "حالة التحديث: ${status?.name ?: "غير معروفة"}"
            }
        }
    }

    fun hasCookies(): Boolean = cookiesFile.exists() && cookiesFile.length() > 0L

    suspend fun importCookies(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                cookiesFile.outputStream().use { out -> input.copyTo(out) }
            } ?: throw IllegalStateException("تعذر قراءة ملف الكوكيز")
            Unit
        }
    }

    fun clearCookies() {
        runCatching { cookiesFile.delete() }
    }

    /**
     * Downloads a lightweight local preview video (360p-480p MP4) so ExoPlayer can play
     * and scrub trim boundaries reliably across YouTube, TikTok, and Instagram with zero 403s.
     */
    suspend fun preparePreviewVideo(rawUrl: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val allowAll = currentSettings.allowAllPlatforms
            val url = UrlValidator.cleanUrl(UrlValidator.validateResolved(UrlValidator.validate(rawUrl, allowAll), allowAll))
            if (!ensureInitialized()) {
                throw IllegalStateException(_initError.value ?: "تعذر تهيئة المحرك")
            }
            val key = url.hashCode().toUInt().toString(16)
            val existing = previewRoot.listFiles()?.firstOrNull {
                it.name.startsWith("prev_${key}.") && it.isFile && it.length() > 10_000L
            }
            if (existing != null) return@runCatching existing

            clearPreviewCache()
            val outTemplate = File(previewRoot, "prev_${key}.%(ext)s").absolutePath
            val processId = "preview-$key"

            var lastErr: Exception? = null
            for (attempt in 0..2) {
                try {
                    val req = YoutubeDLRequest(url).apply {
                        addOption("-o", outTemplate)
                        addOption("-f", "best[height<=480][ext=mp4]/best[height<=480]/worst[ext=mp4]/worst")
                        addOption("--no-warnings")
                        applyBaseResilienceOptions(this, url, attempt)
                    }
                    YoutubeDL.getInstance().execute(req, processId = processId)
                    lastErr = null
                    break
                } catch (e: Exception) {
                    lastErr = e
                    if (!shouldRetryWithFallback(e.message.orEmpty(), attempt)) throw e
                }
            }
            if (lastErr != null) {
                if (UrlValidator.detectPlatform(url) == "X (Twitter)") {
                    val fx = fetchFxTwitterMedia(url)
                    if (fx != null) {
                        val dest = File(previewRoot, "prev_${key}.mp4")
                        downloadDirectHttpFile(fx.directMp4Url, dest, "preview-$key")
                        return@runCatching dest
                    }
                }
                throw lastErr
            }

            val outFile = previewRoot.listFiles()
                ?.filter { it.isFile && it.length() > 10_000L }
                ?.maxByOrNull { it.length() }
                ?: throw IllegalStateException("تعذر تجهيز ملف المعاينة")
            outFile
        }
    }

    fun clearPreviewCache() {
        runCatching {
            previewRoot.listFiles()?.forEach { it.delete() }
        }
    }

    /**
     * Converts Android CookieManager cookie header string for a domain into Netscape cookies.txt format,
     * preserving existing cookies for other domains.
     */
    suspend fun saveCookiesFromHeader(domain: String, cookieHeader: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanDomain = if (domain.startsWith(".")) domain else ".$domain"
            val existingLines = if (cookiesFile.exists()) {
                cookiesFile.readLines(Charsets.UTF_8)
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .filterNot { line ->
                        val cols = line.split('\t')
                        cols.isNotEmpty() && cols[0].equals(cleanDomain, ignoreCase = true)
                    }
            } else {
                emptyList()
            }

            val expiry = (System.currentTimeMillis() / 1000L) + 365L * 24L * 3600L
            val newLines = mutableListOf<String>()
            cookieHeader.split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    val name = part.substring(0, idx).trim()
                    val value = part.substring(idx + 1).trim()
                    if (name.isNotEmpty() && value.isNotEmpty()) {
                        newLines.add("$cleanDomain\tTRUE\t/\tTRUE\t$expiry\t$name\t$value")
                    }
                }
            }

            if (newLines.isEmpty()) {
                throw IllegalStateException("لم يتم العثور على جلسة تسجيل دخول صالحة بعد")
            }

            val content = buildString {
                appendLine("# Netscape HTTP Cookie File")
                appendLine("# Generated by Majra Android")
                existingLines.forEach { appendLine(it) }
                newLines.forEach { appendLine(it) }
            }
            cookiesFile.writeText(content, Charsets.UTF_8)
            newLines.size
        }
    }

    private fun applyBaseResilienceOptions(req: YoutubeDLRequest, url: String, attempt: Int) {
        val platform = UrlValidator.detectPlatform(url)
        req.addOption("--no-playlist")
        req.addOption("--no-warnings")
        req.addOption("--socket-timeout", "25")
        req.addOption("--retries", "3")

        if (hasCookies()) {
            req.addOption("--cookies", cookiesFile.absolutePath)
        }

        // ArcDLP-inspired optional proxy (HTTP/HTTPS/SOCKS)
        val proxy = currentSettings.proxyUrl.trim()
        if (proxy.isNotEmpty() && (proxy.startsWith("http://") || proxy.startsWith("https://") || proxy.startsWith("socks"))) {
            req.addOption("--proxy", proxy)
        }

        // Attempt 0 MUST match Windows Majra: use yt-dlp's own native extractor defaults
        // (custom mobile UA or forced player_client causes Instagram login walls & YouTube 403!).
        if (attempt == 0) return

        req.addOption("--no-check-certificates")
        req.addOption("--geo-bypass")
        req.addOption("--fragment-retries", "5")

        when (platform) {
            "YouTube" -> {
                val clientArg = when (attempt) {
                    1 -> "youtube:player_client=ios,android,web"
                    2 -> "youtube:player_client=mweb,tv_embedded,android_vr"
                    else -> "youtube:player_client=tv,web_embedded,ios"
                }
                req.addOption("--extractor-args", clientArg)
            }
            "Instagram" -> {
                req.addOption(
                    "--user-agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
                )
            }
            "TikTok" -> {
                req.addOption(
                    "--user-agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
                )
            }
            "X (Twitter)" -> {
                val apiArg = when (attempt) {
                    1 -> "twitter:api=syndication"
                    else -> "twitter:api=legacy"
                }
                req.addOption("--extractor-args", apiArg)
            }
        }
    }

    private fun shouldRetryWithFallback(errorMsg: String, attempt: Int): Boolean {
        if (attempt >= 2) return false
        val low = errorMsg.lowercase()
        return low.contains("403") ||
            low.contains("404") ||
            low.contains("429") ||
            low.contains("forbidden") ||
            low.contains("sign in") ||
            low.contains("login") ||
            low.contains("rate-limit") ||
            low.contains("not available") ||
            low.contains("bot") ||
            low.contains("nsig") ||
            low.contains("signature") ||
            low.contains("player") ||
            low.contains("unable to extract") ||
            low.contains("requested format") ||
            low.contains("format is not available") ||
            low.contains("guest token") ||
            low.contains("querying api") ||
            low.contains("twitter") ||
            low.contains("nsfw") ||
            low.contains("no video could be found") ||
            low.contains("aria2") ||
            low.contains("ffmpeg") ||
            low.contains("timed out") ||
            low.contains("connection reset") ||
            low.contains("http error") ||
            low.contains("ssl")
    }

    /**
     * Follows t.co short links manually (no automatic redirects) and re-validates
     * EVERY hop against the platform allowlist and the public-DNS SSRF policy.
     */
    private fun resolveRedirectIfShort(url: String, allowAll: Boolean): String {
        var current = url
        var hops = 0
        while (UrlValidator.isShortRedirectHost(current)) {
            if (hops++ >= 4) throw IllegalArgumentException("عدد إعادات التوجيه أكبر من المسموح")
            val conn = (java.net.URL(current).openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "HEAD"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "Majra-Android/${com.majra.app.BuildConfig.VERSION_NAME}")
            }
            var next: String? = null
            try {
                val code = conn.responseCode
                val loc = if (code in 300..399) conn.getHeaderField("Location") else null
                if (loc.isNullOrBlank()) {
                    if (code in 200..299) return current
                    throw IllegalArgumentException("تعذر تتبع رابط t.co")
                }
                val resolved = java.net.URL(java.net.URL(current), loc).toString()
                val validated = UrlValidator.validate(resolved, allowAll)
                next = UrlValidator.validateResolved(validated, allowAll)
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: Exception) {
                throw IllegalArgumentException("تعذر تتبع رابط t.co", e)
            } finally {
                conn.disconnect()
            }
            current = next ?: throw IllegalArgumentException("تعذر تتبع رابط t.co")
        }
        return current
    }

    private data class FxTwitterMedia(
        val meta: VideoMetadata,
        val directMp4Url: String
    )

    /**
     * Anonymous, login-free fallback for X (Twitter) using api.fxtwitter.com.
     * Works for public videos, quote tweets, and GIFs with zero cookies required.
     */
    private fun fetchFxTwitterMedia(url: String): FxTwitterMedia? {
        val statusId = UrlValidator.extractTwitterStatusId(url) ?: return null
        return runCatching {
            val apiUrl = "https://api.fxtwitter.com/status/$statusId"
            val conn = (java.net.URL(apiUrl).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", "Majra-Android/${com.majra.app.BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = JSONObject(body)
                val tweet = root.optJSONObject("tweet") ?: return@runCatching null
                val media = tweet.optJSONObject("media") ?: return@runCatching null
                val videos = media.optJSONArray("videos") ?: return@runCatching null
                if (videos.length() == 0) return@runCatching null
                val video = videos.optJSONObject(0) ?: return@runCatching null
                val rawMp4Url = video.optString("url", "")
                val mp4Url = UrlValidator.tryValidateResolved(rawMp4Url, allowAll = true)
                    ?: return@runCatching null

                val author = tweet.optJSONObject("author")
                val channel = author?.optString("name")?.ifEmpty { author.optString("screen_name", "X") } ?: "X"
                val text = tweet.optString("text", "").replace(Regex("""https?://\S+"""), "").trim()
                val title = text.ifEmpty { "X Video $statusId" }.take(120)
                val w = video.optInt("width", 1280)
                val h = video.optInt("height", 720)
                val dur = video.optDouble("duration", 0.0).roundToInt().coerceAtLeast(0)
                val thumb = video.optString("thumbnail_url", "")
                val views = tweet.optLong("views", 0L).coerceAtLeast(0L)
                val res = maxOf(h, 360)
                val resName = when {
                    res >= 1080 -> "Full HD"
                    res >= 720 -> "HD"
                    else -> "SD"
                }

                val qualities = mutableListOf(
                    VideoQuality(
                        id = "${res}p30",
                        res = res,
                        label = "${res}p",
                        name = resName,
                        fps = 30,
                        codec = "H.264",
                        mbps = 3.5,
                        compat = true
                    )
                )

                val variants = video.optJSONArray("variants")
                var bestMp4Url = mp4Url
                if (variants != null && variants.length() > 0) {
                    val parsed = mutableListOf<Pair<Int, String>>()
                    for (i in 0 until variants.length()) {
                        val v = variants.optJSONObject(i) ?: continue
                        val ct = v.optString("content_type", "")
                        val vu = v.optString("url", "")
                        val br = v.optInt("bitrate", 0)
                        val safeVu = if (ct.contains("mp4")) UrlValidator.tryValidateResolved(vu, allowAll = true) else null
                        if (safeVu != null) {
                            parsed.add(br to safeVu)
                        }
                    }
                    if (parsed.isNotEmpty()) {
                        parsed.sortByDescending { it.first }
                        bestMp4Url = parsed.first().second
                    }
                }

                FxTwitterMedia(
                    meta = VideoMetadata(
                        id = statusId,
                        url = "https://x.com/i/status/$statusId",
                        platform = "X (Twitter)",
                        title = title,
                        channel = channel,
                        duration = dur,
                        views = views,
                        age = "حديثًا",
                        thumb = thumb,
                        videoQualities = qualities,
                        previewStreamUrl = bestMp4Url
                    ),
                    directMp4Url = bestMp4Url
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun downloadDirectHttpFile(
        fileUrl: String,
        destFile: File,
        jobId: String
    ) {
        // Manual redirect handling: every hop must stay on a public HTTP(S) destination.
        var current = UrlValidator.validateResolved(fileUrl, allowAll = true)
        var hops = 0
        var activeConn: java.net.HttpURLConnection? = null
        while (true) {
            val conn = (java.net.URL(current).openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank() || ++hops > 5) {
                    throw IllegalStateException("إعادة توجيه غير صالحة لرابط الوسائط")
                }
                val next = java.net.URL(java.net.URL(current), loc).toString()
                current = UrlValidator.validateResolved(next, allowAll = true)
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("فشل تنزيل الفيديو ($code)")
            }
            activeConn = conn
            break
        }
        val conn = activeConn ?: throw IllegalStateException("فشل الاتصال بمصدر الفيديو")
        destFile.parentFile?.mkdirs()
        try {
            val total = conn.contentLengthLong
            if (total > MAX_DIRECT_DOWNLOAD_BYTES) {
                throw IllegalStateException("حجم الفيديو يتجاوز الحد الأقصى المسموح به")
            }
            var downloaded = 0L
            var lastTick = System.currentTimeMillis()
            var lastBytes = 0L
            conn.inputStream.use { input ->
                destFile.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelledIds.contains(jobId)) throw CancellationException("cancelled")
                        val read = input.read(buf)
                        if (read == -1) break
                        downloaded += read
                        if (downloaded > MAX_DIRECT_DOWNLOAD_BYTES) {
                            throw IllegalStateException("حجم الفيديو يتجاوز الحد الأقصى المسموح به")
                        }
                        out.write(buf, 0, read)
                        val now = System.currentTimeMillis()
                        if (now - lastTick >= 250L) {
                            val dt = ((now - lastTick) / 1000.0).coerceAtLeast(0.05)
                            val speed = (downloaded - lastBytes) / dt
                            val pct = if (total > 0L) ((downloaded.toDouble() / total) * 100.0).toFloat().coerceIn(0f, 99f) else 0f
                            lastTick = now
                            lastBytes = downloaded
                            updateJob(jobId) {
                                it.copy(
                                    status = JobStatus.DOWNLOADING,
                                    percent = pct,
                                    downloadedBytes = downloaded,
                                    totalBytes = total.coerceAtLeast(0L),
                                    speedBytesPerSec = speed,
                                    stageText = "جاري التحميل · ${String.format(java.util.Locale.US, "%.1f", pct)}%"
                                )
                            }
                        }
                    }
                }
            }
            if (destFile.length() < 10_000L) {
                throw IllegalStateException("ملف الفيديو غير مكتمل")
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun analyzeUrl(rawUrl: String): VideoMetadata = withContext(Dispatchers.IO) {
        val allowAll = currentSettings.allowAllPlatforms
        val validated = UrlValidator.validate(rawUrl, allowAll)
        val resolved = resolveRedirectIfShort(validated, allowAll)
        val url = UrlValidator.cleanUrl(UrlValidator.validateResolved(resolved, allowAll))
        val isTwitter = UrlValidator.detectPlatform(url) == "X (Twitter)"
        if (!ensureInitialized()) {
            if (isTwitter) {
                fetchFxTwitterMedia(url)?.let { return@withContext it.meta }
            }
            throw IllegalStateException(_initError.value ?: "تعذر تهيئة محرك التحليل")
        }

        var lastError: Exception? = null
        var out = ""
        for (attempt in 0..2) {
            try {
                val request = YoutubeDLRequest(url).apply {
                    addOption("--dump-single-json")
                    addOption("--skip-download")
                    applyBaseResilienceOptions(this, url, attempt)
                }
                val response = YoutubeDL.getInstance().execute(request)
                out = response.out.trim()
                if (out.isNotEmpty()) {
                    lastError = null
                    break
                }
            } catch (e: Exception) {
                lastError = e
                val msg = e.message.orEmpty()
                if (!shouldRetryWithFallback(msg, attempt)) {
                    break
                }
                Log.w(TAG, "Analyze attempt $attempt failed, retrying with fallback client: $msg")
            }
        }
        if (lastError != null || out.isEmpty()) {
            // Login-free X (Twitter) fallback via api.fxtwitter.com
            if (isTwitter) {
                fetchFxTwitterMedia(url)?.let { return@withContext it.meta }
            }
            if (lastError != null) {
                throw IllegalStateException(localizeErrorAr(lastError.message.orEmpty()), lastError)
            }
            throw IllegalStateException("لم نتمكن من جلب معلومات هذا الرابط")
        }

        val info = JSONObject(out)
        if (info.has("entries") && !info.isNull("entries")) {
            throw IllegalArgumentException(
                "هذا الرابط يحتوي عدة عناصر. استخدم رابط فيديو أو ريل واحد؛ الألبومات وقوائم التشغيل غير مدعومة حاليًا."
            )
        }
        if (info.optBoolean("is_live", false)) {
            throw IllegalArgumentException("البث المباشر غير مدعوم؛ انتظر انتهاء البث.")
        }

        val webpageUrl = UrlValidator.tryValidate(info.optString("webpage_url", url)) ?: url
        val platform = UrlValidator.detectPlatform(webpageUrl)
        val duration = info.optInt("duration", 0).coerceAtLeast(0)
        val views = info.optLong("view_count", 0L).coerceAtLeast(0L)
        val uploadDate = info.optString("upload_date", "")

        var thumbUrl = info.optString("thumbnail", "")
        val thumbs = info.optJSONArray("thumbnails")
        if (thumbs != null && thumbs.length() > 0) {
            var bestW = -1
            for (i in 0 until thumbs.length()) {
                val t = thumbs.optJSONObject(i) ?: continue
                val w = t.optInt("width", 0)
                val u = t.optString("url", "")
                if (u.isNotEmpty() && w >= bestW) {
                    bestW = w
                    thumbUrl = u
                }
            }
        }

        val validByH = linkedMapOf<Int, MutableList<JSONObject>>()
        val formats = info.optJSONArray("formats")
        if (formats != null) {
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val h = f.optInt("height", 0)
                val vcodec = f.optString("vcodec", "none")
                if (h < 144 || vcodec == "none") continue
                validByH.getOrPut(h) { mutableListOf() }.add(f)
            }
        }

        val qualities = validByH.keys.sortedDescending().map { h ->
            val list = validByH[h]!!
            val best = list.maxWithOrNull(
                compareBy<JSONObject>({ it.optDouble("fps", 0.0) }, { it.optDouble("tbr", 0.0) })
            ) ?: list.first()
            val fps = best.optDouble("fps", 30.0).roundToInt().coerceAtLeast(1)
            val codecRaw = best.optString("vcodec", "")
            val codec = when {
                codecRaw.contains("av01", ignoreCase = true) -> "AV1"
                codecRaw.contains("vp9", ignoreCase = true) -> "VP9"
                else -> "H.264"
            }
            val name = when {
                h >= 4320 -> "8K فائقة الوضوح"
                h >= 2160 -> "4K فائقة الوضوح"
                h >= 1440 -> "QHD"
                h >= 1080 -> "Full HD"
                h >= 720 -> "HD"
                else -> "SD"
            }

            val sizeBytes = best.optLong("filesize", 0L)
                .takeIf { it > 0L } ?: best.optLong("filesize_approx", 0L)
            val tbr = best.optDouble("tbr", 0.0)
            var mbps = 0.0
            if (duration > 0 && sizeBytes > 0) {
                mbps = (sizeBytes * 8.0) / (duration * 1_000_000.0)
            } else if (tbr > 0) {
                mbps = tbr / 1000.0
            }
            if (mbps <= 0.0) {
                mbps = when {
                    h >= 2160 -> 20.0
                    h >= 1080 -> 8.0
                    h >= 720 -> 2.5
                    else -> 1.0
                }
            }

            VideoQuality(
                id = "${h}p$fps",
                res = h,
                label = "${h}p",
                name = name,
                fps = fps,
                codec = codec,
                mbps = (mbps * 100).roundToInt() / 100.0,
                hdr = best.optString("format_note", "").contains("hdr", ignoreCase = true),
                best = h >= 2160,
                compat = (h == 1080 && fps <= 30) || (h == 720 && fps <= 30)
            )
        }.ifEmpty {
            listOf(
                VideoQuality(
                    id = "best",
                    res = 0,
                    label = "أفضل جودة",
                    name = "الدقة غير معلنة",
                    fps = 0,
                    codec = "المصدر",
                    mbps = 0.0
                )
            )
        }

        // Pick a direct playable stream URL (video + audio) + its exact HTTP headers for ExoPlayer.
        val (previewStreamUrl, previewHeaders) = run {
            var bestCombinedUrl = ""
            var bestCombinedScore = -1
            var bestCombinedHeaders = emptyMap<String, String>()
            var fallbackVideoUrl = ""
            var fallbackVideoHeaders = emptyMap<String, String>()

            fun extractHeaders(obj: JSONObject?): Map<String, String> {
                val map = linkedMapOf<String, String>()
                val hdrs = obj?.optJSONObject("http_headers") ?: return map
                val keys = hdrs.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = hdrs.optString(k, "")
                    if (k.isNotBlank() && v.isNotBlank()) map[k] = v
                }
                return map
            }

            val topHeaders = extractHeaders(info)
            if (formats != null) {
                for (i in 0 until formats.length()) {
                    val f = formats.optJSONObject(i) ?: continue
                    val u = f.optString("url", "")
                    if (!u.startsWith("http")) continue
                    val vc = f.optString("vcodec", "none")
                    val ac = f.optString("acodec", "none")
                    val ext = f.optString("ext", "")
                    val proto = f.optString("protocol", "")
                    val h = f.optInt("height", 0)
                    val isDirectHttp = proto.startsWith("http") && !proto.contains("dash") && !proto.contains("m3u8")
                    val hdrs = extractHeaders(f).ifEmpty { topHeaders }
                    if (vc != "none" && ac != "none" && isDirectHttp) {
                        val score = (if (ext == "mp4") 1000 else 0) + (if (h in 360..720) 500 + h else h.coerceAtMost(480))
                        if (score > bestCombinedScore) {
                            bestCombinedScore = score
                            bestCombinedUrl = u
                            bestCombinedHeaders = hdrs
                        }
                    } else if (fallbackVideoUrl.isEmpty() && vc != "none" && isDirectHttp && ext == "mp4") {
                        fallbackVideoUrl = u
                        fallbackVideoHeaders = hdrs
                    }
                }
            }
            val finalUrl = bestCombinedUrl.ifEmpty {
                info.optString("url", "").takeIf { it.startsWith("http") } ?: fallbackVideoUrl
            }
            val finalHeaders = when {
                bestCombinedUrl.isNotEmpty() -> bestCombinedHeaders
                finalUrl == fallbackVideoUrl -> fallbackVideoHeaders
                else -> topHeaders
            }
            finalUrl to finalHeaders
        }

        VideoMetadata(
            id = info.optString("id", ""),
            url = webpageUrl,
            platform = platform,
            title = info.optString("title", "فيديو بدون عنوان"),
            channel = info.optString("uploader").ifEmpty { info.optString("channel", platform) },
            duration = duration,
            views = views,
            age = Formatters.relativeAgeAr(uploadDate),
            thumb = thumbUrl,
            videoQualities = qualities,
            previewStreamUrl = previewStreamUrl,
            previewHeaders = previewHeaders
        )
    }

    suspend fun enqueueJob(req: DownloadRequest): DownloadJobState {
        val allowAll = currentSettings.allowAllPlatforms
        val validUrl = withContext(Dispatchers.IO) {
            UrlValidator.validateResolved(UrlValidator.validate(req.url, allowAll), allowAll)
        }
        if (req.trim) {
            if (!req.fromSeconds.isFinite() || !req.toSeconds.isFinite() ||
                req.fromSeconds < 0.0 || req.toSeconds <= req.fromSeconds ||
                (req.duration > 0 && req.toSeconds > req.duration + 1.0)
            ) {
                throw IllegalArgumentException("أوقات القص غير صالحة")
            }
        }
        // Refuse to start when free internal storage is critically low (working copies use cacheDir).
        runCatching {
            val stat = android.os.StatFs(context.filesDir.absolutePath)
            if (stat.availableBytes < MIN_FREE_DISK_BYTES) {
                throw IllegalStateException("المساحة الحرة على الجهاز غير كافية لبدء التحميل")
            }
        }.onFailure { if (it is IllegalStateException) throw it }

        val jobId = "j-${System.currentTimeMillis() / 1000}-${UUID.randomUUID().toString().take(6)}"
        val ext = if (req.mode == DownloadMode.AUDIO_ONLY) req.audio.ext else req.container.id
        val safeName = req.filename.trim()
            .takeIf { it.isNotEmpty() }
            ?.let { Formatters.sanitizeName(it.substringBeforeLast('.', it)) + ".$ext" }
            ?: "${Formatters.sanitizeName(req.title)}.$ext"

        val jobState = DownloadJobState(
            id = jobId,
            videoId = req.videoId,
            url = validUrl,
            title = req.title,
            channel = req.channel,
            thumb = req.thumb,
            filename = safeName,
            status = JobStatus.QUEUED,
            stageText = "في الانتظار"
        )
        val storedReq = req.copy(url = validUrl, filename = safeName)

        queueMutex.withLock {
            if (jobRequests.size >= MAX_QUEUE_SIZE) {
                throw IllegalStateException("قائمة الانتظار ممتلئة (الحد الأقصى $MAX_QUEUE_SIZE مهمة)")
            }
            foregroundStopped = false
            requeuePersistedLocked()
            _activeJobs.value = listOf(jobState) + _activeJobs.value
            pendingQueue.addLast(jobId to storedReq)
            jobRequests[jobId] = PersistedDownload(jobId, storedReq, PersistedDownload.QUEUE_STATE_QUEUED)
            persistQueueLocked()
        }

        MajraDownloadService.start(context)
        pumpQueue()
        refreshStats()
        return jobState
    }

    suspend fun cancelJob(jobId: String) {
        cancelledIds.add(jobId)
        runCatching { YoutubeDL.getInstance().destroyProcessById(jobId) }

        val target = queueMutex.withLock {
            pendingQueue.removeAll { it.first == jobId }
            jobRequests.remove(jobId)
            persistQueueLocked()
            val existing = _activeJobs.value.firstOrNull { it.id == jobId }
            _activeJobs.value = _activeJobs.value.filterNot { it.id == jobId }
            existing
        }

        if (target != null && target.status != JobStatus.DONE) {
            val item = HistoryItem(
                id = target.id,
                videoId = target.videoId,
                url = target.url,
                title = target.title,
                channel = target.channel,
                thumb = target.thumb,
                filename = target.filename,
                status = JobStatus.CANCELLED,
                sizeBytes = target.downloadedBytes
            )
            historyRepo.record(item)
        }
        refreshStats()
    }

    private suspend fun pumpQueue() {
        if (foregroundStopped) return
        queueMutex.withLock {
            if (foregroundStopped) return
            val maxSlots = currentSettings.maxConcurrent.coerceIn(1, 6)
            while (runningIds.size < maxSlots && pendingQueue.isNotEmpty()) {
                val (jobId, req) = pendingQueue.removeFirst()
                if (cancelledIds.contains(jobId) || !jobRequests.containsKey(jobId)) {
                    persistQueueLocked()
                    continue
                }
                jobRequests[jobId] = PersistedDownload(jobId, req, PersistedDownload.QUEUE_STATE_RUNNING)
                persistQueueLocked()
                runningIds.add(jobId)
                updateJob(jobId) {
                    it.copy(status = JobStatus.META, stageText = "جلب معلومات الفيديو…")
                }
                scope.launch {
                    executeJob(jobId, req)
                }
            }
        }
    }

    private suspend fun executeJob(jobId: String, req: DownloadRequest) {
        val jobDir = File(workRoot, jobId).apply { mkdirs() }
        try {
            if (!ensureInitialized()) {
                throw IllegalStateException(_initError.value ?: "تعذر تهيئة المحرك")
            }
            if (cancelledIds.contains(jobId)) throw CancellationException("cancelled")

            updateJob(jobId) { it.copy(status = JobStatus.DOWNLOADING, stageText = "بدء التحميل…") }

            val cleanTargetUrl = UrlValidator.cleanUrl(req.url)
            val baseName = Formatters.sanitizeName(req.filename.substringBeforeLast('.', req.filename))
            val outTemplate = File(jobDir, "$baseName.%(ext)s").absolutePath

            fun buildDownloadRequest(attempt: Int): YoutubeDLRequest = YoutubeDLRequest(cleanTargetUrl).apply {
                addOption("-o", outTemplate)
                addOption("--newline")
                addOption("--continue")
                applyBaseResilienceOptions(this, cleanTargetUrl, attempt)

                // Speed limit distributed across maxConcurrent
                if (currentSettings.speedLimitMb > 0) {
                    val perJobBytes = (currentSettings.speedLimitMb * 1024L * 1024L) /
                        currentSettings.maxConcurrent.coerceAtLeast(1)
                    addOption("--limit-rate", "${perJobBytes}B")
                }

                // Optional aria2c accelerator for large files (disabled on fallback retry)
                if (currentSettings.useAria2c && !req.trim && attempt == 0) {
                    addOption("--downloader", "libaria2c.so")
                    addOption("--downloader-args", "aria2c:'-c -x 8 -s 8 -k 1M'")
                }

                // Parabolic-inspired SponsorBlock (remove sponsor/selfpromo/intro/outro on YouTube)
                if (req.sponsorBlock && attempt == 0 && UrlValidator.detectPlatform(cleanTargetUrl) == "YouTube") {
                    addOption("--sponsorblock-remove", "sponsor,selfpromo,intro,outro")
                }

                // Parabolic-inspired Split Chapters for podcasts/courses
                if (req.splitChapters && !req.trim) {
                    addOption("--split-chapters")
                } else if (req.embedChapters) {
                    // ArcDLP-inspired embedded chapter markers
                    addOption("--embed-chapters")
                }

                // Trim is performed LOCALLY via bundled ffmpeg after download so it NEVER fails
                // with yt-dlp --download-sections network/403/aria2c errors and works on X/IG/TT/YT.
                // (No --download-sections passed here intentionally.)

                when (req.mode) {
                    DownloadMode.AUDIO_ONLY -> {
                        val codec = req.audio.ext
                        val quality = if (codec == "opus") {
                            req.audio.kbps.coerceAtMost(256).toString() + "K"
                        } else {
                            req.audio.kbps.toString() + "K"
                        }
                        addOption("-f", "bestaudio/best")
                        addOption("-x")
                        addOption("--audio-format", codec)
                        addOption("--audio-quality", quality)
                        if (req.metaOn) addOption("--embed-metadata")
                        if (req.thumbOn && codec in listOf("mp3", "m4a", "flac")) {
                            addOption("--embed-thumbnail")
                        }
                    }

                    DownloadMode.VIDEO_ONLY -> {
                        val res = req.quality?.res ?: 0
                        val compatMp4 = req.container.id == "mp4" && req.codecMode == VideoCodecMode.COMPAT_H264
                        addOption("-f", buildFormatSelector(req.mode, req.container.id, res, relaxed = attempt > 0))
                        if (compatMp4 && attempt == 0) {
                            addOption("-S", "vcodec:h264,ext:mp4")
                        }
                        addOption("--postprocessor-args", "ffmpeg:-an")
                        if (req.container.id == "webm") {
                            addOption("--recode-video", "webm")
                        } else {
                            addOption("--merge-output-format", req.container.id)
                        }
                        if (req.metaOn) addOption("--embed-metadata")
                        // Skip attached_pic thumbnail inside compat MP4 so Snapchat/TikTok/Instagram decode it cleanly.
                        if (req.thumbOn && req.container.id == "mkv") {
                            addOption("--embed-thumbnail")
                        } else if (req.thumbOn && req.container.id == "mp4" && !compatMp4) {
                            addOption("--embed-thumbnail")
                        }
                    }

                    DownloadMode.AV -> {
                        val res = req.quality?.res ?: 0
                        val compatMp4 = req.container.id == "mp4" && req.codecMode == VideoCodecMode.COMPAT_H264
                        addOption("-f", buildFormatSelector(req.mode, req.container.id, res, relaxed = attempt > 0))
                        if (compatMp4 && attempt == 0) {
                            addOption("-S", "vcodec:h264,acodec:aac,ext:mp4:m4a")
                        }
                        val mergeFmt = if (req.container.id == "webm") "mkv" else req.container.id
                        addOption("--merge-output-format", mergeFmt)
                        if (req.container.id == "webm") {
                            addOption("--recode-video", "webm")
                        }
                        if (req.metaOn) addOption("--embed-metadata")
                        // Skip attached_pic thumbnail inside compat MP4 so Snapchat/TikTok/Instagram decode it cleanly.
                        if (req.thumbOn && req.container.id == "mkv") {
                            addOption("--embed-thumbnail")
                        } else if (req.thumbOn && req.container.id == "mp4" && !compatMp4) {
                            addOption("--embed-thumbnail")
                        }

                        // Subtitles
                        when (req.subs) {
                            SubtitleOption.AR_EMBED -> {
                                addOption("--write-subs")
                                addOption("--write-auto-subs")
                                addOption("--sub-langs", "ar.*")
                                addOption("--convert-subs", "srt")
                                addOption("--embed-subs")
                            }
                            SubtitleOption.AR_SRT -> {
                                addOption("--write-subs")
                                addOption("--write-auto-subs")
                                addOption("--sub-langs", "ar.*")
                                addOption("--convert-subs", "srt")
                            }
                            SubtitleOption.EN_SRT -> {
                                addOption("--write-subs")
                                addOption("--write-auto-subs")
                                addOption("--sub-langs", "en.*")
                                addOption("--convert-subs", "srt")
                            }
                            SubtitleOption.NONE -> Unit
                        }
                    }
                }
            }

            var dlError: Exception? = null
            for (attempt in 0..2) {
                if (cancelledIds.contains(jobId)) throw CancellationException("cancelled")
                if (attempt > 0) {
                    updateJob(jobId) {
                        it.copy(
                            status = JobStatus.DOWNLOADING,
                            stageText = "إعادة المحاولة بطريقة بديلة (${attempt + 1}/3)…"
                        )
                    }
                }
                try {
                    val ydlReq = buildDownloadRequest(attempt)
                    YoutubeDL.getInstance().execute(ydlReq, processId = jobId) { progress, etaInSeconds, line ->
                        if (cancelledIds.contains(jobId)) return@execute
                        val speed = parseSpeedBytesPerSec(line)
                        val total = parseTotalBytes(line)
                        val pct = progress.coerceIn(0f, 100f)
                        val downloaded = if (total > 0L) ((pct / 100f) * total).toLong() else 0L

                        val isPost = line.contains("[Merger]", ignoreCase = true) ||
                            line.contains("[ExtractAudio]", ignoreCase = true) ||
                            line.contains("[VideoRemuxer]", ignoreCase = true) ||
                            line.contains("[VideoConvertor]", ignoreCase = true) ||
                            line.contains("[Metadata]", ignoreCase = true) ||
                            line.contains("[EmbedThumbnail]", ignoreCase = true)

                        updateJob(jobId) { state ->
                            if (isPost) {
                                state.copy(
                                    status = JobStatus.MERGING,
                                    percent = 100f,
                                    speedBytesPerSec = 0.0,
                                    etaSeconds = 0,
                                    stageText = "دمج المسارات ومعالجة الوسائط (FFmpeg)…"
                                )
                            } else {
                                state.copy(
                                    status = JobStatus.DOWNLOADING,
                                    percent = pct,
                                    speedBytesPerSec = if (speed > 0) speed else state.speedBytesPerSec,
                                    etaSeconds = etaInSeconds.toInt().coerceAtLeast(0),
                                    totalBytes = if (total > 0) total else state.totalBytes,
                                    downloadedBytes = if (downloaded > 0) downloaded else state.downloadedBytes,
                                    stageText = "جاري التحميل · ${String.format(java.util.Locale.US, "%.1f", pct)}%"
                                )
                            }
                        }
                    }
                    dlError = null
                    break
                } catch (e: Exception) {
                    dlError = e
                    val msg = e.message.orEmpty()
                    if (cancelledIds.contains(jobId) || !shouldRetryWithFallback(msg, attempt)) {
                        throw e
                    }
                    Log.w(TAG, "Download job $jobId attempt $attempt failed, retrying: $msg")
                }
            }
            if (dlError != null) {
                // Login-free X (Twitter) direct MP4 fallback via api.fxtwitter.com
                if (UrlValidator.detectPlatform(cleanTargetUrl) == "X (Twitter)" && req.mode != DownloadMode.AUDIO_ONLY) {
                    val fx = fetchFxTwitterMedia(cleanTargetUrl)
                    if (fx != null) {
                        val dest = File(jobDir, "$baseName.mp4")
                        downloadDirectHttpFile(fx.directMp4Url, dest, jobId)
                        dlError = null
                    }
                }
            }
            if (dlError != null) throw dlError

            if (cancelledIds.contains(jobId)) throw CancellationException("cancelled")
            if (timedOutJobs.contains(jobId)) throw CancellationException("service timeout")

            val targetExt = if (req.mode == DownloadMode.AUDIO_ONLY) req.audio.ext else req.container.id
            val producedFiles = jobDir.listFiles()?.filter { it.isFile } ?: emptyList()
            var mediaFile = producedFiles.firstOrNull { it.extension.equals(targetExt, ignoreCase = true) }
                ?: producedFiles.maxByOrNull { it.length() }
                ?: throw IllegalStateException("لم يتم العثور على الملف النهائي بعد التنزيل")

            // Frame-accurate LOCAL trim via bundled ffmpeg (works for ALL platforms including X fallback!)
            if (req.trim) {
                trimMediaFileLocally(
                    mediaFile = mediaFile,
                    fromSeconds = req.fromSeconds,
                    toSeconds = req.toSeconds,
                    jobId = jobId,
                    mode = req.mode
                )
            }

            // If user selected MP4 + COMPAT_H264 (and didn't already re-encode during trim), ensure the file
            // is strictly H.264/yuv420p + AAC with NO attached_pic stream. Already-H.264 files are untouched.
            if (!req.trim &&
                req.mode != DownloadMode.AUDIO_ONLY &&
                req.container.id == "mp4" &&
                req.codecMode == VideoCodecMode.COMPAT_H264 &&
                mediaFile.extension.equals("mp4", ignoreCase = true)
            ) {
                ensureMp4CompatibleH264(mediaFile, jobId, req.mode == DownloadMode.VIDEO_ONLY)
            }

            // Save main media file to Downloads/Majra/
            val saved = MediaStoreSaver.saveToDownloads(context, mediaFile, mediaFile.name)

            // If --split-chapters produced extra chapter files, save them all to Downloads/Majra/ too!
            if (req.splitChapters) {
                producedFiles
                    .filter {
                        it.absolutePath != mediaFile.absolutePath &&
                            it.extension.lowercase() in setOf("mp4", "mkv", "webm", "mp3", "m4a", "opus", "flac", "wav") &&
                            it.length() > 10_000L
                    }
                    .forEach { chap ->
                        runCatching { MediaStoreSaver.saveToDownloads(context, chap, chap.name) }
                    }
            }

            // Also save separate SRT subtitle files if generated
            producedFiles
                .filter { it.extension.equals("srt", ignoreCase = true) }
                .forEach { srt ->
                    runCatching { MediaStoreSaver.saveToDownloads(context, srt, srt.name) }
                }

            sessionDoneBytes += saved.sizeBytes

            val qLabel = if (req.mode == DownloadMode.AUDIO_ONLY) {
                "${req.audio.ext.uppercase()} · ${req.audio.res}"
            } else {
                "${req.quality?.label ?: "HD"} · ${req.container.label}"
            }

            val doneItem = HistoryItem(
                id = jobId,
                videoId = req.videoId,
                url = req.url,
                title = req.title,
                channel = req.channel,
                thumb = req.thumb,
                filename = mediaFile.name,
                status = JobStatus.DONE,
                sizeBytes = saved.sizeBytes,
                finalUri = saved.uriString,
                finalPath = saved.path,
                mimeType = saved.mimeType,
                qualityLabel = qLabel
            )

            queueMutex.withLock {
                _activeJobs.value = _activeJobs.value.filterNot { it.id == jobId }
                jobRequests.remove(jobId)
                persistQueueLocked()
            }
            historyRepo.record(doneItem)
            _completionEvents.tryEmit(doneItem)
        } catch (_: CancellationException) {
            // Already recorded in cancelJob (or preserved for recovery after a service timeout)
        } catch (e: Exception) {
            if (!cancelledIds.contains(jobId) && !timedOutJobs.contains(jobId)) {
                Log.e(TAG, "Job $jobId failed", e)
                val msg = localizeErrorAr(e.message.orEmpty())
                val errState = _activeJobs.value.firstOrNull { it.id == jobId }
                queueMutex.withLock {
                    _activeJobs.value = _activeJobs.value.filterNot { it.id == jobId }
                    jobRequests.remove(jobId)
                    persistQueueLocked()
                }
                val item = HistoryItem(
                    id = jobId,
                    videoId = req.videoId,
                    url = req.url,
                    title = req.title,
                    channel = req.channel,
                    thumb = req.thumb,
                    filename = errState?.filename ?: req.filename,
                    status = JobStatus.ERROR,
                    error = msg,
                    sizeBytes = errState?.downloadedBytes ?: 0L
                )
                historyRepo.record(item)
                _completionEvents.tryEmit(item)
            }
        } finally {
            runningIds.remove(jobId)
            cancelledIds.remove(jobId)
            val wasTimedOut = timedOutJobs.remove(jobId)
            if (!wasTimedOut) {
                queueMutex.withLock {
                    // Keep the durable entry when the service timed out; otherwise the job is finished.
                    jobRequests.remove(jobId)
                    persistQueueLocked()
                }
                // Keep partial .part files after a timeout so the resumed job continues from where it stopped.
                runCatching { jobDir.deleteRecursively() }
            }
            if (!foregroundStopped) {
                pumpQueue()
                refreshStats()
                if (_activeJobs.value.isEmpty() && runningIds.isEmpty()) {
                    MajraDownloadService.stopIfIdle(context)
                }
            }
        }
    }

    private fun updateJob(jobId: String, transform: (DownloadJobState) -> DownloadJobState) {
        _activeJobs.value = _activeJobs.value.map {
            if (it.id == jobId) transform(it) else it
        }
    }

    /**
     * Checks an MP4 file's video/pixel format using bundled ffprobe.
     * - If already H.264 (yuv420p) with no extra attached_pic streams, does nothing (0% quality loss).
     * - Otherwise re-encodes with visually transparent quality (CRF 18, yuv420p, AAC 256k, +faststart).
     */
    private fun ensureMp4CompatibleH264(mp4File: File, jobId: String, videoOnly: Boolean) {
        runCatching {
            val nativeLibDir = context.applicationInfo.nativeLibraryDir
            val unpackedDir = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr")
            val ffprobeBin = listOf(
                File(nativeLibDir, "libffprobe.so"),
                File(unpackedDir, "bin/ffprobe")
            ).firstOrNull { it.exists() } ?: return

            val ffmpegBin = listOf(
                File(nativeLibDir, "libffmpeg.so"),
                File(unpackedDir, "bin/ffmpeg")
            ).firstOrNull { it.exists() } ?: return

            val ldPaths = buildList {
                val unpackedLib = File(unpackedDir, "lib")
                if (unpackedLib.exists()) add(unpackedLib.absolutePath)
                add(nativeLibDir)
            }.joinToString(":")

            fun runTool(cmd: List<String>): Pair<Int, String> {
                val pb = ProcessBuilder(cmd).redirectErrorStream(true)
                pb.environment()["LD_LIBRARY_PATH"] = ldPaths
                val proc = pb.start()
                val out = proc.inputStream.bufferedReader().use { it.readText() }
                return proc.waitFor() to out
            }

            val (_, probeOut) = runTool(
                listOf(
                    ffprobeBin.absolutePath,
                    "-v", "error",
                    "-show_entries", "stream=codec_type,codec_name,pix_fmt",
                    "-of", "csv=p=0",
                    mp4File.absolutePath
                )
            )
            val lines = probeOut.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            val videoStreams = lines.filter { l ->
                val cols = l.split(',')
                cols.any { it.equals("video", ignoreCase = true) }
            }
            val hasH264Yuv420 = videoStreams.any { l ->
                val low = l.lowercase()
                (low.contains("h264") || low.contains("avc")) && low.contains("yuv420p")
            }
            val hasMultipleVideo = videoStreams.size > 1
            if (hasH264Yuv420 && !hasMultipleVideo) {
                return // Already optimal & 100% compatible — 0% quality loss!
            }

            updateJob(jobId) {
                it.copy(status = JobStatus.MERGING, stageText = "تحسين توافق MP4 بجودة عالية…")
            }
            val tempOut = File(mp4File.parentFile, mp4File.nameWithoutExtension + ".compat.mp4")
            val args = mutableListOf(
                ffmpegBin.absolutePath, "-y",
                "-i", mp4File.absolutePath,
                "-map", "0:v:0"
            )
            if (videoOnly) {
                args.add("-an")
            } else {
                args.addAll(listOf("-map", "0:a:0?", "-c:a", "aac", "-b:a", "256k"))
            }
            args.addAll(
                listOf(
                    "-c:v", "libx264",
                    "-crf", "18",
                    "-preset", "veryfast",
                    "-pix_fmt", "yuv420p",
                    "-movflags", "+faststart",
                    tempOut.absolutePath
                )
            )
            val (code, _) = runTool(args)
            if (code == 0 && tempOut.exists() && tempOut.length() > 10_000L) {
                val moved = mp4File.delete() && tempOut.renameTo(mp4File)
                if (!moved) tempOut.copyTo(mp4File, overwrite = true)
            }
            runCatching { tempOut.delete() }
        }
    }

    /**
     * Frame-accurate LOCAL trimming via bundled ffmpeg.
     * Runs entirely on the downloaded file so it never hits yt-dlp --download-sections 403/TLS failures
     * and works identically across YouTube, TikTok, Instagram, and X (Twitter).
     */
    private fun trimMediaFileLocally(
        mediaFile: File,
        fromSeconds: Double,
        toSeconds: Double,
        jobId: String,
        mode: DownloadMode
    ) {
        val startSec = fromSeconds.coerceAtLeast(0.0)
        val durationSec = (toSeconds - startSec).coerceAtLeast(0.5)

        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val unpackedDir = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr")
        val ffmpegBin = listOf(
            File(nativeLibDir, "libffmpeg.so"),
            File(unpackedDir, "bin/ffmpeg")
        ).firstOrNull { it.exists() }
            ?: throw IllegalStateException("تعذر العثور على أداة FFmpeg للقص")

        val ldPaths = buildList {
            val unpackedLib = File(unpackedDir, "lib")
            if (unpackedLib.exists()) add(unpackedLib.absolutePath)
            add(nativeLibDir)
        }.joinToString(":")

        updateJob(jobId) {
            it.copy(status = JobStatus.MERGING, stageText = "قص المقطع بدقة عالية (FFmpeg)…")
        }

        val startStr = String.format(java.util.Locale.US, "%.3f", startSec)
        val durStr = String.format(java.util.Locale.US, "%.3f", durationSec)
        val ext = mediaFile.extension.ifEmpty { "mp4" }
        val tempOut = File(mediaFile.parentFile, "${mediaFile.nameWithoutExtension}.trimmed.$ext")

        val args = mutableListOf(
            ffmpegBin.absolutePath, "-y",
            "-ss", startStr,
            "-i", mediaFile.absolutePath,
            "-t", durStr
        )
        when (mode) {
            DownloadMode.AUDIO_ONLY -> {
                args.addAll(listOf("-vn", "-c:a", "copy"))
            }
            DownloadMode.VIDEO_ONLY -> {
                args.addAll(
                    listOf(
                        "-map", "0:v:0",
                        "-an",
                        "-c:v", "libx264",
                        "-crf", "18",
                        "-preset", "veryfast",
                        "-pix_fmt", "yuv420p",
                        "-movflags", "+faststart"
                    )
                )
            }
            DownloadMode.AV -> {
                args.addAll(
                    listOf(
                        "-map", "0:v:0",
                        "-map", "0:a:0?",
                        "-c:v", "libx264",
                        "-crf", "18",
                        "-preset", "veryfast",
                        "-pix_fmt", "yuv420p",
                        "-c:a", "aac",
                        "-b:a", "256k",
                        "-movflags", "+faststart"
                    )
                )
            }
        }
        args.add(tempOut.absolutePath)

        fun execFfmpeg(cmd: List<String>): Pair<Int, String> {
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = ldPaths
            val proc = pb.start()
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            return proc.waitFor() to out
        }

        var (code, out) = execFfmpeg(args)
        // If audio stream-copy failed (e.g. container mismatch), fall back to clean re-encode
        if ((code != 0 || !tempOut.exists() || tempOut.length() < 1_000L) && mode == DownloadMode.AUDIO_ONLY) {
            runCatching { tempOut.delete() }
            val fallbackArgs = mutableListOf(
                ffmpegBin.absolutePath, "-y",
                "-ss", startStr,
                "-i", mediaFile.absolutePath,
                "-t", durStr,
                "-vn",
                tempOut.absolutePath
            )
            val res = execFfmpeg(fallbackArgs)
            code = res.first
            out = res.second
        }

        if (code == 0 && tempOut.exists() && tempOut.length() > 1_000L) {
            val moved = mediaFile.delete() && tempOut.renameTo(mediaFile)
            if (!moved) tempOut.copyTo(mediaFile, overwrite = true)
            runCatching { tempOut.delete() }
        } else {
            runCatching { tempOut.delete() }
            Log.e(TAG, "Local trim failed (code=$code): ${out.takeLast(400)}")
            throw IllegalStateException("تعذر قص المقطع عبر FFmpeg — جرب إلغاء القص أو إعادة المحاولة")
        }
    }

    private fun refreshStats() {
        val jobs = _activeJobs.value
        val active = jobs.count {
            it.status == JobStatus.META || it.status == JobStatus.DOWNLOADING || it.status == JobStatus.MERGING
        }
        val queued = jobs.count { it.status == JobStatus.QUEUED }
        val done = historyRepo.history.value.count { it.status == JobStatus.DONE }
        val totalSpeed = jobs
            .filter { it.status == JobStatus.DOWNLOADING }
            .sumOf { it.speedBytesPerSec }
        val totalSpeedMb = (totalSpeed / (1024.0 * 1024.0)).toFloat()

        synchronized(speedHistory) {
            speedHistory.addLast(totalSpeedMb)
            while (speedHistory.size > 60) speedHistory.removeFirst()
        }

        val activeDownloaded = jobs.sumOf { it.downloadedBytes }
        _monitorStats.value = MonitorStats(
            active = active,
            queued = queued,
            done = done,
            totalSpeedBytesPerSec = totalSpeed,
            sessionBytes = sessionDoneBytes + activeDownloaded,
            speedHistoryMb = synchronized(speedHistory) { speedHistory.toList() }
        )
    }

    private fun parseSpeedBytesPerSec(line: String): Double {
        val match = SPEED_REGEX.find(line) ?: return 0.0
        val value = match.groupValues[1].toDoubleOrNull() ?: return 0.0
        val unit = match.groupValues[2].lowercase()
        return when {
            unit.startsWith("g") -> value * 1024 * 1024 * 1024
            unit.startsWith("m") -> value * 1024 * 1024
            unit.startsWith("k") -> value * 1024
            else -> value
        }
    }

    private fun parseTotalBytes(line: String): Long {
        val match = TOTAL_REGEX.find(line) ?: return 0L
        val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val unit = match.groupValues[2].lowercase()
        val mult = when {
            unit.startsWith("g") -> 1024.0 * 1024.0 * 1024.0
            unit.startsWith("m") -> 1024.0 * 1024.0
            unit.startsWith("k") -> 1024.0
            else -> 1.0
        }
        return (value * mult).toLong()
    }

    companion object {
        private const val TAG = "MajraEngine"
        const val MAX_QUEUE_SIZE = 150
        const val MIN_FREE_DISK_BYTES = 150L * 1024L * 1024L
        const val MAX_DIRECT_DOWNLOAD_BYTES = 2L * 1024L * 1024L * 1024L
        private val SPEED_REGEX = Regex("""at\s+~?(\d+(?:\.\d+)?)(B|KiB|MiB|GiB|KB|MB|GB)/s""", RegexOption.IGNORE_CASE)
        private val TOTAL_REGEX = Regex("""of\s+~?(\d+(?:\.\d+)?)(B|KiB|MiB|GiB|KB|MB|GB)""", RegexOption.IGNORE_CASE)

        fun buildFormatSelector(
            mode: DownloadMode,
            containerId: String,
            maxHeight: Int,
            relaxed: Boolean = false
        ): String {
            val h = if (maxHeight > 0) "[height<=?$maxHeight]" else ""
            if (relaxed) {
                return when (mode) {
                    DownloadMode.AUDIO_ONLY -> "bestaudio/best"
                    DownloadMode.VIDEO_ONLY -> "bestvideo$h/best$h/best"
                    DownloadMode.AV -> "bestvideo$h+bestaudio/best$h/bestvideo+bestaudio/best"
                }
            }
            return when (mode) {
                DownloadMode.AUDIO_ONLY -> "bestaudio/best"
                DownloadMode.VIDEO_ONLY -> if (containerId == "mp4") {
                    "bestvideo[vcodec^=avc1]$h/bestvideo[vcodec^=avc]$h/bestvideo[vcodec^=h264]$h/best[vcodec^=avc]$h/bestvideo$h/best$h/best"
                } else {
                    "bestvideo$h/best$h/best"
                }
                DownloadMode.AV -> if (containerId == "mp4") {
                    "bestvideo[vcodec^=avc1]$h+bestaudio[acodec^=mp4a]/bestvideo[vcodec^=avc]$h+bestaudio[acodec^=mp4a]/bestvideo[vcodec^=h264]$h+bestaudio/best[vcodec^=avc]$h/bestvideo$h+bestaudio/best$h/best"
                } else {
                    "bestvideo$h+bestaudio/best$h/best"
                }
            }
        }

        fun localizeErrorAr(raw: String): String {
            val low = raw.lowercase()
            return when {
                low.contains("instagram") && (low.contains("login") || low.contains("rate-limit") || low.contains("not available") || low.contains("cookies")) ->
                    "إنستغرام يتطلب تسجيل الدخول أو يفرض حد طلبات مؤقت. اضغط «تسجيل الدخول» من الإعدادات أو من زر الكوكيز لإضافة جلستك تلقائيًا."
                low.contains("403") || low.contains("forbidden") ->
                    "رفضت المنصة الاتصال (403 Forbidden). تم تجربة الطرق البديلة — حدّث محرك yt-dlp من الإعدادات أو سجّل الدخول عبر الكوكيز ثم أعد المحاولة."
                low.contains("429") || low.contains("too many requests") ->
                    "تم تجاوز حد الطلبات مؤقتًا من المنصة (429). انتظر قليلاً ثم أعد المحاولة."
                low.contains("sign in to confirm") || low.contains("confirm you're not a bot") || low.contains("not a bot") ->
                    "يطلب يوتيوب التحقق من الحساب (حماية البوت). سجّل الدخول عبر زر الكوكيز في الإعدادات أو حدّث محرك yt-dlp."
                low.contains("private video") || low.contains("this video is private") ->
                    "هذا الفيديو خاص ولا يمكن تنزيله بدون صلاحية أو كوكيز."
                low.contains("video unavailable") || low.contains("has been removed") ->
                    "الفيديو غير متاح أو تم حذفه من المنصة."
                low.contains("age-restricted") || low.contains("confirm your age") ->
                    "هذا الفيديو مقيّد بالعمر ويتطلب تسجيل الدخول عبر الكوكيز."
                low.contains("timed out") || low.contains("network is unreachable") || low.contains("name or service not known") ->
                    "تعذر الاتصال بالخادم — تحقق من اتصال الإنترنت ثم أعد المحاولة."
                else -> raw.lineSequence().firstOrNull { it.isNotBlank() }?.take(160)
                    ?: "حدث خطأ غير متوقع أثناء المعالجة"
            }
        }
    }
}
