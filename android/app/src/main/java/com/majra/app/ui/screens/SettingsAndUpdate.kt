package com.majra.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.majra.app.BuildConfig
import com.majra.app.data.AppSettings
import com.majra.app.data.NotifyMode
import com.majra.app.data.UpdateInfo
import com.majra.app.ui.components.CelledProgressBar
import com.majra.app.ui.components.LtrText
import com.majra.app.ui.components.MajraChip
import com.majra.app.ui.components.MajraIconButton
import com.majra.app.ui.components.MajraSwitch
import com.majra.app.ui.theme.MajraTheme
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: AppSettings,
    hasCookies: Boolean,
    ytdlpUpdating: Boolean,
    updateChecking: Boolean,
    updateStatusMsg: String,
    onDismiss: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenCookiesLogin: () -> Unit,
    onImportCookies: () -> Unit,
    onClearCookies: () -> Unit,
    onUpdateYtDlp: () -> Unit,
    onCheckUpdate: () -> Unit,
    onClearHistory: () -> Unit,
    onResetSettings: () -> Unit
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var clearArmed by remember { mutableStateOf(false) }

    LaunchedEffect(clearArmed) {
        if (clearArmed) {
            delay(2600)
            clearArmed = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = p.surface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
                    Text(if (en) "Settings" else "الإعدادات", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                MajraIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = if (en) "Close" else "إغلاق",
                    onClick = onDismiss,
                    size = 32.dp
                )
            }

            // Max concurrent
            SettingsField(label = if (en) "Max concurrent downloads" else "الحد الأقصى للتحميلات المتزامنة") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Slider(
                        value = settings.maxConcurrent.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(maxConcurrent = v.toInt().coerceIn(1, 6)) } },
                        valueRange = 1f..6f,
                        steps = 4,
                        colors = SliderDefaults.colors(
                            thumbColor = p.accent,
                            activeTrackColor = p.accent,
                            inactiveTrackColor = p.line2
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    LtrText(
                        text = settings.maxConcurrent.toString(),
                        color = p.accent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Speed limit
            SettingsField(label = if (en) "Total speed limit (split across active)" else "تحديد السرعة الإجمالي (يُقسَّم على النشِطة)") {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    listOf(0 to (if (en) "Unlimited" else "بلا حد"), 2 to "2 MB/s", 5 to "5 MB/s", 10 to "10 MB/s", 20 to "20 MB/s").forEach { (v, label) ->
                        MajraChip(
                            text = label,
                            selected = settings.speedLimitMb == v,
                            onClick = { onUpdateSettings { it.copy(speedLimitMb = v) } }
                        )
                    }
                }
            }

            // Notify mode
            SettingsField(label = if (en) "When download finishes" else "عند اكتمال التحميل") {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    NotifyMode.entries.forEach { mode ->
                        val label = when (mode) {
                            NotifyMode.SOUND -> if (en) "Notify + Sound" else "إشعار + نغمة"
                            NotifyMode.NOTIFY -> if (en) "Notify only" else "إشعار فقط"
                            NotifyMode.SILENT -> if (en) "Silent" else "صامت"
                        }
                        MajraChip(
                            text = label,
                            selected = settings.notifyMode == mode,
                            onClick = { onUpdateSettings { it.copy(notifyMode = mode) } }
                        )
                    }
                }
            }

            // Engine & aria2c
            SettingsField(label = if (en) "Download Engine" else "محرك التحميل") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, p.line, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (en) "aria2c Accelerator" else "مسرّع aria2c", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(if (en) "Multi-connection for large files" else "اتصالات متعددة للملفات الكبيرة", color = p.text3, fontSize = 11.sp)
                        }
                        MajraSwitch(
                            checked = settings.useAria2c,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(useAria2c = v) } }
                        )
                    }

                    // Opt-in +1700 platforms toggle (default OFF: keeps Majra focused on YT, TT, IG, X)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (en) "Other platforms (experimental)" else "باقي المنصات (تجريبي)",
                                color = p.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                if (en) "Allow +1,700 yt-dlp sites (Facebook, Reddit, Twitch…)" else "تفعيل +1700 موقع من yt-dlp (فيسبوك، ريديت، تويتش…)",
                                color = p.text3,
                                fontSize = 11.sp
                            )
                        }
                        MajraSwitch(
                            checked = settings.allowAllPlatforms,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(allowAllPlatforms = v) } }
                        )
                    }

                    // Optional HTTP/SOCKS proxy (ArcDLP pattern)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            if (en) "Proxy (optional — http:// or socks5://)" else "البروكسي (اختياري — http:// أو socks5://)",
                            color = p.text2,
                            fontSize = 11.5.sp
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(p.bg2)
                                    .border(1.dp, p.line, RoundedCornerShape(7.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                if (settings.proxyUrl.isEmpty()) {
                                    Text(
                                        "socks5://127.0.0.1:1080",
                                        color = p.text3,
                                        fontSize = 12.sp,
                                        fontFamily = MajraTheme.monoFamily
                                    )
                                }
                                BasicTextField(
                                    value = settings.proxyUrl,
                                    onValueChange = { v -> onUpdateSettings { it.copy(proxyUrl = v) } },
                                    singleLine = true,
                                    textStyle = TextStyle(color = p.text, fontSize = 12.sp, fontFamily = MajraTheme.monoFamily),
                                    cursorBrush = SolidColor(p.accent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, p.line2, RoundedCornerShape(8.dp))
                            .clickable(enabled = !ytdlpUpdating, onClick = onUpdateYtDlp)
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (ytdlpUpdating) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = p.accent)
                            Spacer(Modifier.width(8.dp))
                            Text(if (en) "Updating yt-dlp…" else "جارٍ تحديث yt-dlp…", color = p.text2, fontSize = 12.5.sp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = p.text2, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (en) "Update yt-dlp engine" else "تحديث محرك yt-dlp", color = p.text2, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    // In-app WebView login (easiest way to get cookies for Instagram/YouTube)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.accentDim)
                            .border(1.dp, p.accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenCookiesLogin)
                            .padding(vertical = 9.dp, horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Cookie,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (en) "Sign in & save cookies (optional)" else "تسجيل الدخول وحفظ الكوكيز تلقائيًا",
                            color = p.accent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Cookies import
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, if (hasCookies) p.ok else p.line, RoundedCornerShape(8.dp))
                                .clickable(onClick = onImportCookies)
                                .padding(vertical = 9.dp, horizontal = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Cookie,
                                contentDescription = null,
                                tint = if (hasCookies) p.ok else p.text2,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (hasCookies) {
                                    if (en) "cookies.txt loaded" else "تم تحميل cookies.txt"
                                } else {
                                    if (en) "Import cookies.txt" else "استيراد cookies.txt"
                                },
                                color = if (hasCookies) p.ok else p.text2,
                                fontSize = 12.sp
                            )
                        }
                        if (hasCookies) {
                            MajraIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = if (en) "Delete cookies" else "حذف الكوكيز",
                                onClick = onClearCookies,
                                size = 38.dp,
                                tint = p.accent
                            )
                        }
                    }
                }
            }

            // GitHub updates
            SettingsField(label = if (en) "App Updates (GitHub)" else "تحديثات التطبيق (GitHub)") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, p.line, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (en) "Current version" else "الإصدار الحالي", color = p.text2, fontSize = 12.5.sp)
                        LtrText(text = "v${BuildConfig.VERSION_NAME}", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(7.dp))
                                .background(p.bg2)
                                .border(1.dp, p.line, RoundedCornerShape(7.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            BasicTextField(
                                value = settings.githubRepo,
                                onValueChange = { v -> onUpdateSettings { it.copy(githubRepo = v) } },
                                singleLine = true,
                                textStyle = TextStyle(color = p.text, fontSize = 12.sp, fontFamily = MajraTheme.monoFamily),
                                cursorBrush = SolidColor(p.accent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Text(
                        text = if (en) {
                            "Updates are only installed when they carry a valid manifest signed with Majra's built-in key, matching this repository and asset name."
                        } else {
                            "لا يُثبَّت أي تحديث إلا إذا حمل بيانًا موقّعًا بالمفتاح الرسمي المضمّن في التطبيق وطابق اسم المستودع والملف."
                        },
                        color = if (settings.githubRepo.trim().equals("m7kor/Majra", ignoreCase = true)) p.text3 else p.warn,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (en) "Auto-check on startup" else "التحقق التلقائي عند التشغيل", color = p.text2, fontSize = 12.sp)
                        MajraSwitch(
                            checked = settings.autoCheckUpdate,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoCheckUpdate = v) } }
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, p.line2, RoundedCornerShape(8.dp))
                            .clickable(enabled = !updateChecking, onClick = onCheckUpdate)
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (updateChecking) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = p.accent)
                            Spacer(Modifier.width(7.dp))
                            Text(if (en) "Checking…" else "جارٍ الفحص…", color = p.text2, fontSize = 12.5.sp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = p.text2, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (en) "Check for updates now" else "التحقق من وجود تحديث الآن", color = p.text2, fontSize = 12.5.sp)
                        }
                    }

                    if (updateStatusMsg.isNotEmpty()) {
                        Text(text = updateStatusMsg, color = p.text3, fontSize = 11.5.sp)
                    }
                }
            }

            // Footer actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (clearArmed) p.accent else Color.Transparent)
                        .border(1.dp, p.accent, RoundedCornerShape(9.dp))
                        .clickable {
                            if (!clearArmed) {
                                clearArmed = true
                            } else {
                                clearArmed = false
                                onClearHistory()
                            }
                        }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = if (clearArmed) Color.White else p.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (clearArmed) {
                            if (en) "Sure? Tap again" else "متأكد؟ اضغط مجددًا"
                        } else {
                            if (en) "Clear history" else "مسح السجل"
                        },
                        color = if (clearArmed) Color.White else p.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .border(1.dp, p.line, RoundedCornerShape(9.dp))
                        .clickable(onClick = onResetSettings)
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = p.text2, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (en) "Reset defaults" else "استعادة الافتراضي", color = p.text2, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SettingsField(
    label: String,
    content: @Composable () -> Unit
) {
    val p = MajraTheme.palette
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = label, color = p.text3, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        content()
    }
}

@Composable
fun UpdateReleaseDialog(
    info: UpdateInfo,
    downloading: Boolean = false,
    downloadProgress: Float = 0f,
    onInstallClick: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        containerColor = p.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(p.accentDim),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text(info.title.ifEmpty { if (en) "New update available!" else "يتوفر تحديث جديد!" }, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    LtrText(text = info.latestVersion, color = p.accent, fontSize = 12.sp)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = info.notes.ifEmpty { "تحسينات وإصلاحات عامة في الأداء والسرعة." },
                    color = p.text2,
                    fontSize = 12.5.sp,
                    lineHeight = 20.sp
                )
                if (downloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(if (en) "Downloading update…" else "جارٍ تنزيل التحديث…", color = p.text, fontSize = 12.sp)
                            LtrText(text = "${downloadProgress.toInt()}%", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        CelledProgressBar(percent = downloadProgress, indeterminate = downloadProgress <= 0f)
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (downloading) p.accent.copy(alpha = 0.55f) else p.accent)
                    .clickable(enabled = !downloading) {
                        if (info.apkDownloadUrl != null) {
                            onInstallClick()
                        } else {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.htmlUrl)))
                            }
                            onDismiss()
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    if (info.apkDownloadUrl != null) Icons.Rounded.ArrowDownward else Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    when {
                        downloading -> if (en) "Downloading…" else "جارٍ التنزيل…"
                        info.apkDownloadUrl != null -> if (en) "Download & install" else "تنزيل وتثبيت التحديث"
                        else -> if (en) "Open release" else "فتح الإصدار"
                    },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            if (!downloading) {
                Text(
                    text = if (en) "Later" else "لاحقًا",
                    color = p.text2,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }
    )
}
