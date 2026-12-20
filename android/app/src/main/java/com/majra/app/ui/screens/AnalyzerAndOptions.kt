package com.majra.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.majra.app.data.AUDIO_FORMATS
import com.majra.app.data.ContainerFormat
import com.majra.app.data.DownloadMode
import com.majra.app.data.Formatters
import com.majra.app.data.SubtitleOption
import com.majra.app.data.VideoCodecMode
import com.majra.app.data.VideoMetadata
import com.majra.app.ui.PickerState
import com.majra.app.ui.components.LtrText
import com.majra.app.ui.components.MajraChip
import com.majra.app.ui.components.MajraIconButton
import com.majra.app.ui.components.MajraSwitch
import com.majra.app.ui.components.SectionHeader
import com.majra.app.ui.components.TrimVideoPreview
import com.majra.app.ui.theme.MajraTheme

@Composable
fun AnalyzerSection(
    urlInput: String,
    analyzing: Boolean,
    error: String?,
    clipboardSuggestion: String? = null,
    onAcceptClipboard: (String) -> Unit = {},
    onDismissClipboard: () -> Unit = {},
    onUrlChange: (String) -> Unit,
    onAnalyze: (String) -> Unit,
    onNoClipboardUrl: () -> Unit,
    onOpenCookiesLogin: () -> Unit = {},
    onUpdateYtDlp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.surface)
            .border(1.dp, if (error != null) p.accent else p.line, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card header: title + compact platform list (matches majra_mobile_app.html)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (en) "Extract Clip" else "استخراج المقطع",
                color = p.text,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            LtrText(
                text = "YT · TT · IG · X",
                color = p.text2,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
        }

        // Smart Clipboard Banner (one-tap analyze when user copies a link before opening Majra!)
        if (!clipboardSuggestion.isNullOrBlank() && clipboardSuggestion != urlInput.trim() && !analyzing) {
            val plat = com.majra.app.data.UrlValidator.detectPlatform(clipboardSuggestion)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.accentDim)
                    .border(1.dp, p.accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAcceptClipboard(clipboardSuggestion)
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = null,
                    tint = p.accentText,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (en) "Detected $plat link in clipboard" else "تم اكتشاف رابط $plat في الحافظة",
                        color = p.text,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LtrText(
                        text = clipboardSuggestion,
                        color = p.text2,
                        fontSize = 10.5.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(p.accent)
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (en) "Analyze" else "تحليل",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = if (en) "Dismiss" else "إخفاء",
                    tint = p.text3,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { onDismissClipboard() }
                )
            }
        }

        // URL input container with embedded Paste button
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.bg2)
                    .border(
                        1.dp,
                        if (error != null) p.accent.copy(alpha = 0.7f) else p.line,
                        RoundedCornerShape(12.dp)
                    )
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (urlInput.isEmpty()) {
                        Text(
                            text = if (en) "YouTube / TikTok / Instagram / X" else "رابط يوتيوب / تيك توك / إنستغرام / X",
                            color = p.text3,
                            fontSize = 12.sp,
                            fontFamily = if (en) MajraTheme.monoFamily else MajraTheme.sansFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = urlInput,
                        onValueChange = onUrlChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = p.text,
                            fontSize = 12.5.sp,
                            fontFamily = MajraTheme.monoFamily
                        ),
                        cursorBrush = SolidColor(p.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onAnalyze(urlInput) }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (urlInput.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = if (en) "Clear" else "مسح",
                        tint = p.text3,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onUrlChange("") }
                    )
                }

                // Embedded Paste pill button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(p.surfaceHigh)
                        .clickable {
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.contains("http", ignoreCase = true)) {
                                onUrlChange(clip)
                                onAnalyze(clip)
                            } else {
                                onNoClipboardUrl()
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        tint = p.text,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (en) "Paste" else "لصق",
                        color = p.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Primary crimson Analyze button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (analyzing) p.accent.copy(alpha = 0.72f) else p.accent)
                .clickable(enabled = !analyzing) { onAnalyze(urlInput) }
                .padding(vertical = 13.dp, horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (analyzing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (en) "Analyzing via yt-dlp…" else "جارٍ التحليل عبر yt-dlp…",
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (en) "Analyze Link" else "تحليل الرابط",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (error != null) {
            val needsAuth = error.contains("كوكيز") || error.contains("تسجيل الدخول") || error.contains("403")
            val needsUpdate = error.contains("yt-dlp") || error.contains("403")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.accentDim)
                    .border(1.dp, p.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = p.accentText,
                        modifier = Modifier.padding(top = 2.dp).size(16.dp)
                    )
                    Text(
                        text = error,
                        color = p.text,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
                if (needsAuth || needsUpdate || error.isNotBlank()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (needsAuth) {
                            MajraChip(
                                text = if (en) "Sign in & save cookies" else "تسجيل الدخول وحفظ الكوكيز",
                                selected = true,
                                onClick = onOpenCookiesLogin
                            )
                        }
                        if (needsUpdate) {
                            MajraChip(
                                text = if (en) "Update yt-dlp" else "تحديث yt-dlp",
                                selected = false,
                                onClick = onUpdateYtDlp
                            )
                        }
                        MajraChip(
                            text = if (en) "Copy error" else "نسخ الخطأ",
                            selected = false,
                            onClick = {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(error))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VideoOptionsCard(
    meta: VideoMetadata,
    picker: PickerState,
    effectiveDuration: Double?,
    previewFilePath: String?,
    previewLoading: Boolean,
    previewError: String?,
    onRetryPreview: () -> Unit,
    onPickerChange: ((PickerState) -> PickerState) -> Unit,
    onResetName: () -> Unit,
    onClose: () -> Unit,
    onEnqueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    val haptic = LocalHapticFeedback.current
    val dur = effectiveDuration ?: meta.duration.toDouble()
    var subsMenuExpanded by remember { mutableStateOf(false) }

    val estTotalBytes = if (effectiveDuration == null) {
        0L
    } else if (picker.mode == DownloadMode.AUDIO_ONLY) {
        Formatters.estimateAudioBytes(picker.selectedAudio, dur)
    } else {
        val vBytes = Formatters.estimateVideoBytes(picker.selectedQuality, dur)
        vBytes + if (picker.mode == DownloadMode.AV) Formatters.estimateAudioBytes(AUDIO_FORMATS[1], dur) else 0L
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        // Thumbnail + platform badge + duration badge + close
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.bg2)
                        .border(1.dp, p.line, RoundedCornerShape(12.dp))
                ) {
                    AsyncImage(
                        model = meta.thumb,
                        contentDescription = meta.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    )
                    // Crimson platform badge (matches majra_mobile_app.html)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(p.accent)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        LtrText(
                            text = meta.platform,
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    // Duration badge
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xE00B0B0D))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        LtrText(
                            text = Formatters.fmtDur(meta.duration),
                            color = Color.White,
                            fontSize = 11.sp
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = meta.title,
                        color = p.text,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(meta.channel)
                            if (meta.views > 0) {
                                append(" · ")
                                append(Formatters.fmtViews(meta.views))
                                append(if (en) " views" else " مشاهدة")
                            }
                            if (meta.age.isNotBlank()) {
                                append(" · ")
                                append(meta.age)
                            }
                        },
                        color = p.text2,
                        fontSize = 12.sp
                    )
                }
            }

            MajraIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = if (en) "Close" else "إغلاق",
                onClick = onClose,
                size = 30.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            )
        }

        Spacer(Modifier.height(14.dp))

        // Filename input
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (en) "File" else "اسم الملف",
                color = p.text2,
                fontSize = 12.sp
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.bg2)
                    .border(1.dp, p.line, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                BasicTextField(
                    value = picker.fileName,
                    onValueChange = { v -> onPickerChange { it.copy(fileName = v, nameTouched = true) } },
                    singleLine = true,
                    textStyle = TextStyle(color = p.text, fontSize = 12.5.sp),
                    cursorBrush = SolidColor(p.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            MajraIconButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = if (en) "Reset filename" else "استعادة الاسم التلقائي",
                onClick = onResetName,
                size = 34.dp
            )
        }

        Spacer(Modifier.height(12.dp))

        // Studio Crimson Segmented mode selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(p.surface2)
                .border(1.dp, p.line, RoundedCornerShape(10.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DownloadMode.entries.forEach { mode ->
                val active = picker.mode == mode
                val icon = when (mode) {
                    DownloadMode.AV -> Icons.Rounded.Layers
                    DownloadMode.VIDEO_ONLY -> Icons.Rounded.Videocam
                    DownloadMode.AUDIO_ONLY -> Icons.Rounded.MusicNote
                }
                val label = when (mode) {
                    DownloadMode.AV -> if (en) "Video + Audio" else "فيديو + صوت"
                    DownloadMode.VIDEO_ONLY -> if (en) "Video" else "فيديو فقط"
                    DownloadMode.AUDIO_ONLY -> if (en) "Audio" else "صوت فقط"
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (active) p.accent else Color.Transparent)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPickerChange { it.copy(mode = mode) }
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (active) Color.White else p.text2,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = label,
                        color = if (active) Color.White else p.text2,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

            // One-tap Quick Presets strip (Share / Best / Audio) for effortless zero-friction UX
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = if (en) "Quick:" else "سريع:",
                    color = p.text3,
                    fontSize = 11.5.sp
                )
                val shareQ = meta.videoQualities.firstOrNull { it.res == 720 }
                    ?: meta.videoQualities.firstOrNull { it.res in 480..1080 }
                    ?: meta.videoQualities.firstOrNull()
                MajraChip(
                    text = if (en) "Share (720p)" else "سناب / واتساب",
                    selected = picker.mode == DownloadMode.AV &&
                        picker.container == ContainerFormat.MP4 &&
                        picker.codecMode == VideoCodecMode.COMPAT_H264 &&
                        picker.selectedQuality?.id == shareQ?.id,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPickerChange {
                            it.copy(
                                mode = DownloadMode.AV,
                                selectedQuality = shareQ,
                                container = ContainerFormat.MP4,
                                codecMode = VideoCodecMode.COMPAT_H264,
                                subs = SubtitleOption.NONE
                            )
                        }
                    }
                )
                val bestQ = meta.videoQualities.maxByOrNull { it.res }
                MajraChip(
                    text = if (en) "Best Quality" else "أفضل جودة",
                    selected = picker.mode == DownloadMode.AV &&
                        picker.container == ContainerFormat.MP4 &&
                        picker.selectedQuality?.id == bestQ?.id &&
                        picker.selectedQuality?.id != shareQ?.id,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPickerChange {
                            it.copy(
                                mode = DownloadMode.AV,
                                selectedQuality = bestQ,
                                container = ContainerFormat.MP4,
                                codecMode = VideoCodecMode.COMPAT_H264,
                                embedChapters = true
                            )
                        }
                    }
                )
                val mp3 = AUDIO_FORMATS.firstOrNull { it.id == "mp3320" } ?: AUDIO_FORMATS.first()
                MajraChip(
                    text = if (en) "Audio MP3" else "صوت MP3",
                    selected = picker.mode == DownloadMode.AUDIO_ONLY && picker.selectedAudio.id == mp3.id,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPickerChange {
                            it.copy(
                                mode = DownloadMode.AUDIO_ONLY,
                                selectedAudio = mp3,
                                metaOn = true,
                                thumbOn = true
                            )
                        }
                    }
                )
            }

            Spacer(Modifier.height(10.dp))

            // Quality or Audio list
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .border(1.dp, p.line, RoundedCornerShape(11.dp))
            ) {
                if (picker.mode == DownloadMode.AUDIO_ONLY) {
                    AUDIO_FORMATS.forEachIndexed { idx, a ->
                        val sel = picker.selectedAudio.id == a.id
                        OptionRow(
                            selected = sel,
                            resLabel = a.res,
                            info = "${a.label} · ${a.note}",
                            sizeText = "≈ ${Formatters.fmtBytes(Formatters.estimateAudioBytes(a, dur))}",
                            badge = when (a.id) {
                                "mp3320" -> "توافق واسع"
                                "m4a128" -> "الأصلي"
                                else -> null
                            },
                            badgeHot = a.id == "mp3320",
                            showDivider = idx < AUDIO_FORMATS.lastIndex,
                            onClick = { onPickerChange { it.copy(selectedAudio = a) } }
                        )
                    }
                } else {
                    meta.videoQualities.forEachIndexed { idx, q ->
                        val sel = picker.selectedQuality?.id == q.id
                        val infoText = buildString {
                            append(q.codec)
                            if (q.fps > 0) append(" · ${q.fps}fps")
                            if (q.hdr) append(" · HDR")
                            append(" · ${q.name}")
                        }
                        OptionRow(
                            selected = sel,
                            resLabel = q.label,
                            info = infoText,
                            sizeText = "≈ ${Formatters.fmtBytes(Formatters.estimateVideoBytes(q, dur))}",
                            badge = when {
                                q.best -> "الأعلى دقة"
                                q.compat -> "الأكثر توافقًا"
                                else -> null
                            },
                            badgeHot = q.best,
                            showDivider = idx < meta.videoQualities.lastIndex,
                            onClick = { onPickerChange { it.copy(selectedQuality = q) } }
                        )
                    }
                }
            }

            // Container chips (for video modes)
            if (picker.mode != DownloadMode.AUDIO_ONLY) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(text = if (en) "Container:" else "الحاوية:", color = p.text3, fontSize = 12.5.sp)
                    ContainerFormat.entries.forEach { c ->
                        MajraChip(
                            text = c.label,
                            selected = picker.container == c,
                            onClick = { onPickerChange { it.copy(container = c) } }
                        )
                    }
                }
                if (picker.container == ContainerFormat.MP4) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = if (en) "Codec:" else "الترميز:", color = p.text3, fontSize = 12.5.sp)
                        VideoCodecMode.entries.forEach { m ->
                            MajraChip(
                                text = m.labelAr,
                                selected = picker.codecMode == m,
                                onClick = { onPickerChange { it.copy(codecMode = m) } }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.line))

            // Advanced options
            if (picker.mode == DownloadMode.AV) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = if (en) "Subtitles" else "الترجمة", color = p.text2, fontSize = 13.5.sp)
                    Box {
                        MajraChip(
                            text = picker.subs.labelAr,
                            selected = picker.subs != SubtitleOption.NONE,
                            onClick = { subsMenuExpanded = true }
                        )
                        DropdownMenu(
                            expanded = subsMenuExpanded,
                            onDismissRequest = { subsMenuExpanded = false }
                        ) {
                            SubtitleOption.entries.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.labelAr, fontSize = 13.sp) },
                                    onClick = {
                                        subsMenuExpanded = false
                                        onPickerChange { it.copy(subs = opt) }
                                    }
                                )
                            }
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.line.copy(alpha = 0.6f)))
            }

            ToggleRow(
                label = if (en) "Save thumbnail" else "حفظ الصورة المصغّرة",
                checked = picker.thumbOn,
                onCheckedChange = { v -> onPickerChange { it.copy(thumbOn = v) } }
            )
            ToggleRow(
                label = if (en) "Embed metadata" else "كتابة بيانات الملف (الميتاداتا)",
                checked = picker.metaOn,
                onCheckedChange = { v -> onPickerChange { it.copy(metaOn = v) } }
            )
            if (meta.platform == "YouTube") {
                ToggleRow(
                    label = if (en) "Remove sponsors & intros (SponsorBlock)" else "إزالة الإعلانات والمقدمات (SponsorBlock)",
                    checked = picker.sponsorBlock,
                    onCheckedChange = { v -> onPickerChange { it.copy(sponsorBlock = v) } }
                )
            }
            ToggleRow(
                label = if (en) "Embed chapter markers" else "تضمين علامات الفصول",
                checked = picker.embedChapters,
                onCheckedChange = { v -> onPickerChange { it.copy(embedChapters = v) } }
            )
            ToggleRow(
                label = if (en) "Split chapters into files" else "تقسيم الفصول تلقائيًا",
                checked = picker.splitChapters,
                onCheckedChange = { v -> onPickerChange { it.copy(splitChapters = v, trim = if (v) false else it.trim) } }
            )
            ToggleRow(
                label = if (en) "Trim clip" else "قص المقطع",
                checked = picker.trim,
                onCheckedChange = { v -> onPickerChange { it.copy(trim = v, splitChapters = if (v) false else it.splitChapters) } }
            )

            if (picker.trim) {
                val parsedFrom = (Formatters.parseTime(picker.trimFrom) ?: 0.0).coerceAtLeast(0.0)
                val parsedTo = (Formatters.parseTime(picker.trimTo) ?: meta.duration.toDouble()).coerceAtLeast(parsedFrom + 0.5)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TrimVideoPreview(
                        localFilePath = previewFilePath,
                        loading = previewLoading,
                        error = previewError,
                        thumbnailUrl = meta.thumb,
                        totalDurationSec = meta.duration,
                        fromSec = parsedFrom,
                        toSec = parsedTo,
                        onRetry = onRetryPreview
                    )
                    if (meta.duration > 1) {
                        val maxSec = meta.duration.toFloat()
                        val curFrom = parsedFrom.toFloat().coerceIn(0f, maxSec)
                        val curTo = parsedTo.toFloat().coerceIn(curFrom, maxSec)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            RangeSlider(
                                value = curFrom..curTo,
                                onValueChange = { range ->
                                    val f = range.start.toDouble()
                                    val t = maxOf(range.endInclusive.toDouble(), f + 1.0).coerceAtMost(meta.duration.toDouble())
                                    onPickerChange {
                                        it.copy(
                                            trimFrom = Formatters.fmtDur(f),
                                            trimTo = Formatters.fmtDur(t)
                                        )
                                    }
                                },
                                valueRange = 0f..maxSec,
                                colors = SliderDefaults.colors(
                                    thumbColor = p.accent,
                                    activeTrackColor = p.accent,
                                    inactiveTrackColor = p.line2
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(if (en) "From" else "من", color = p.text2, fontSize = 12.5.sp)
                        TrimField(
                            value = picker.trimFrom,
                            onValueChange = { v -> onPickerChange { it.copy(trimFrom = v) } },
                            modifier = Modifier.width(86.dp)
                        )
                        Text(if (en) "To" else "إلى", color = p.text2, fontSize = 12.5.sp)
                        TrimField(
                            value = picker.trimTo,
                            onValueChange = { v -> onPickerChange { it.copy(trimTo = v) } },
                            modifier = Modifier.width(86.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        val label = effectiveDuration?.let { Formatters.fmtDur(it) } ?: "غير صالح"
                        LtrText(
                            text = label,
                            color = if (effectiveDuration != null) p.text3 else p.accent,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.line))
            Spacer(Modifier.height(12.dp))

            // Summary line
            if (effectiveDuration == null) {
                Text(
                    text = if (en) "Invalid trim range — cannot estimate" else "أوقات القص غير صالحة — لا يمكن الحساب",
                    color = p.accent,
                    fontSize = 12.5.sp
                )
            } else {
                val summary = if (picker.mode == DownloadMode.AUDIO_ONLY) {
                    val a = picker.selectedAudio
                    "${a.label} · ${a.kbps}kbps · ≈ ${Formatters.fmtBytes(Formatters.estimateAudioBytes(a, dur))} · ${Formatters.fmtDur(dur)}"
                } else {
                    val q = picker.selectedQuality
                    val vBytes = Formatters.estimateVideoBytes(q, dur)
                    val total = vBytes + if (picker.mode == DownloadMode.AV) Formatters.estimateAudioBytes(AUDIO_FORMATS[1], dur) else 0L
                    "${q?.label ?: "best"} · ${q?.codec ?: "H.264"} · ${picker.container.label} · ≈ ${Formatters.fmtBytes(total)} · ${Formatters.fmtDur(dur)}"
                }
                LtrText(text = summary, color = p.text2, fontSize = 11.5.sp, maxLines = 2)
            }

            Spacer(Modifier.height(12.dp))

            // Enqueue button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (effectiveDuration != null) p.accent else p.accent.copy(alpha = 0.4f))
                    .clickable(enabled = effectiveDuration != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onEnqueue()
                    }
                    .padding(vertical = 13.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (estTotalBytes > 0L) {
                        if (en) "Download Clip (${Formatters.fmtBytes(estTotalBytes)})"
                        else "بدء التحميل (${Formatters.fmtBytes(estTotalBytes)})"
                    } else {
                        if (en) "Add to Queue" else "أضف إلى قائمة التحميل"
                    },
                    color = Color.White,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

@Composable
private fun OptionRow(
    selected: Boolean,
    resLabel: String,
    info: String,
    sizeText: String,
    badge: String?,
    badgeHot: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit
) {
    val p = MajraTheme.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) p.accentDim else Color.Transparent)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, if (selected) p.accent else p.line2, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(p.accent))
                }
            }
            LtrText(
                text = resLabel,
                color = p.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(62.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = info,
                    color = p.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LtrText(text = sizeText, color = p.text3, fontSize = 11.sp)
            }
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .border(1.dp, if (badgeHot) p.accent else p.line2, RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badge,
                        color = if (badgeHot) p.accent else p.text3,
                        fontSize = 9.5.sp,
                        maxLines = 1
                    )
                }
            }
        }
        if (showDivider) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.line))
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val p = MajraTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = p.text2, fontSize = 13.5.sp)
        MajraSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.line.copy(alpha = 0.5f)))
}

@Composable
private fun TrimField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    val invalid = Formatters.parseTime(value) == null
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (invalid) p.accentDim else p.bg2)
                .border(1.dp, if (invalid) p.accent else p.line, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = p.text,
                    fontSize = 13.sp,
                    fontFamily = MajraTheme.monoFamily
                ),
                cursorBrush = SolidColor(p.accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
