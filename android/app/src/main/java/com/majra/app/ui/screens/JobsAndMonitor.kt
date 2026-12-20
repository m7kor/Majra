package com.majra.app.ui.screens

import android.os.Environment
import android.os.StatFs
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.majra.app.data.DownloadJobState
import com.majra.app.data.Formatters
import com.majra.app.data.HistoryItem
import com.majra.app.data.JobStatus
import com.majra.app.data.MonitorStats
import com.majra.app.ui.HistoryFilter
import com.majra.app.ui.components.LtrText
import com.majra.app.ui.components.MajraIconButton
import com.majra.app.ui.components.SparklineCanvas
import com.majra.app.ui.theme.MajraTheme

@Composable
fun ActiveJobsSection(
    jobs: List<DownloadJobState>,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (jobs.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (en) "Active Downloads" else "التحميلات النشطة",
                    color = p.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                LtrText(
                    text = "${jobs.size}",
                    color = p.text2,
                    fontSize = 12.sp
                )
            }
            Column(
                modifier = Modifier.animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                jobs.forEach { job ->
                    ActiveJobCard(job = job, onCancel = { onCancel(job.id) })
                }
            }
        } else {
            // Subtle empty state matching new studio design
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.surface)
                    .border(1.dp, p.line, RoundedCornerShape(16.dp))
                    .padding(vertical = 22.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = p.text3.copy(alpha = 0.6f),
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = if (en) "No active downloads" else "لا توجد تحميلات نشطة",
                    color = p.text2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (en) "Paste a link above or share from any app"
                    else "الصق رابطًا في الأعلى أو شاركه مباشرة من التطبيقات",
                    color = p.text3,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ActiveJobCard(
    job: DownloadJobState,
    onCancel: () -> Unit
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    val pct = (job.percent / 100f).coerceIn(0f, 1f)
    val indeterminate = job.status == JobStatus.QUEUED ||
        job.status == JobStatus.META ||
        job.status == JobStatus.MERGING

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsyncImage(
                model = job.thumb,
                contentDescription = job.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(p.bg2)
            )
            Text(
                text = job.title,
                color = p.text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            LtrText(
                text = if (indeterminate) job.stageText else "${job.percent.toInt()}%",
                color = p.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            MajraIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = if (en) "Cancel" else "إلغاء",
                onClick = onCancel,
                size = 28.dp,
                tint = p.text2
            )
        }

        // Sleek linear crimson progress bar (matches majra_mobile_app.html)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape)
                .background(p.surfaceHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(if (indeterminate) 0.35f else pct)
                    .clip(CircleShape)
                    .background(p.accent)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LtrText(
                text = if (job.totalBytes > 0) {
                    "${Formatters.fmtSpeed(job.speedBytesPerSec)} · ${Formatters.fmtBytes(job.downloadedBytes)} / ${Formatters.fmtBytes(job.totalBytes)}"
                } else {
                    Formatters.fmtSpeed(job.speedBytesPerSec)
                },
                color = p.text2,
                fontSize = 11.5.sp
            )
            Text(
                text = if (job.etaSeconds > 0) {
                    if (en) "${Formatters.fmtDur(job.etaSeconds)} left" else "متبقي ${Formatters.fmtDur(job.etaSeconds)}"
                } else {
                    job.stageText
                },
                color = p.text2,
                fontSize = 11.5.sp,
                fontFamily = MajraTheme.monoFamily
            )
        }
    }
}

@Composable
fun MonitorAndHistoryPanel(
    stats: MonitorStats,
    history: List<HistoryItem>,
    filter: HistoryFilter,
    query: String,
    tabbed: Boolean = true,
    onFilterChange: (HistoryFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenFile: (HistoryItem) -> Unit,
    onShareFile: (HistoryItem) -> Unit,
    onCopyUrl: (HistoryItem) -> Unit,
    onRedo: (HistoryItem) -> Unit,
    onRetryAllFailed: () -> Unit = {},
    onShowError: (HistoryItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Monitor, 1 = History

    val q = query.trim().lowercase()
    val filtered = history.filter { item ->
        val matchesFilter = when (filter) {
            HistoryFilter.ALL -> true
            HistoryFilter.DONE -> item.status == JobStatus.DONE
            HistoryFilter.CANCELLED -> item.status == JobStatus.CANCELLED || item.status == JobStatus.ERROR
        }
        val matchesQuery = q.isEmpty() ||
            item.title.lowercase().contains(q) ||
            item.filename.lowercase().contains(q)
        matchesFilter && matchesQuery
    }

    if (tabbed) {
        // Mobile layout: single card with segmented tabs switching Monitor & History
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.surface)
                .border(1.dp, p.line, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Segmented tab bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surface2)
                    .border(1.dp, p.line, RoundedCornerShape(10.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SegmentedTabButton(
                    text = if (en) "Monitor" else "لوحة المراقبة",
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                SegmentedTabButton(
                    text = if (en) "History (${history.size})" else "سجل التحميل (${history.size})",
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    modifier = Modifier.weight(1f)
                )
            }

            if (activeTab == 0) {
                MonitorContent(
                    stats = stats,
                    compactGrid = true,
                    onOpenDownloads = onOpenDownloads
                )
            } else {
                HistoryContent(
                    history = history,
                    filtered = filtered,
                    filter = filter,
                    query = query,
                    onFilterChange = onFilterChange,
                    onQueryChange = onQueryChange,
                    onOpenFile = onOpenFile,
                    onShareFile = onShareFile,
                    onCopyUrl = onCopyUrl,
                    onRedo = onRedo,
                    onRetryAllFailed = onRetryAllFailed,
                    onShowError = onShowError
                )
            }
        }
    } else {
        // Wide / Desktop studio layout: two stacked sidebar cards
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.surface)
                    .border(1.dp, p.line, RoundedCornerShape(16.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (en) "Speed Monitor" else "لوحة المراقبة",
                        color = p.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = p.accentText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                MonitorContent(
                    stats = stats,
                    compactGrid = false,
                    onOpenDownloads = onOpenDownloads
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.surface)
                    .border(1.dp, p.line, RoundedCornerShape(16.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (en) "Download History" else "سجل التحميل",
                        color = p.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = p.text2,
                        modifier = Modifier.size(18.dp)
                    )
                }
                HistoryContent(
                    history = history,
                    filtered = filtered,
                    filter = filter,
                    query = query,
                    onFilterChange = onFilterChange,
                    onQueryChange = onQueryChange,
                    onOpenFile = onOpenFile,
                    onShareFile = onShareFile,
                    onCopyUrl = onCopyUrl,
                    onRedo = onRedo,
                    onRetryAllFailed = onRetryAllFailed,
                    onShowError = onShowError
                )
            }
        }
    }
}

@Composable
private fun SegmentedTabButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) p.accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) Color.White else p.text2,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MonitorContent(
    stats: MonitorStats,
    compactGrid: Boolean,
    onOpenDownloads: () -> Unit
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish

    val freeBytes = remember {
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBlocksLong * stat.blockSizeLong
        }.getOrDefault(0L)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (compactGrid) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (en) "Total Speed" else "السرعة الإجمالية",
                    color = p.text2,
                    fontSize = 12.5.sp
                )
                LtrText(
                    text = Formatters.fmtSpeed(stats.totalSpeedBytesPerSec),
                    color = p.text,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (en) "Total Transfer Speed" else "سرعة التحميل الإجمالية",
                    color = p.text2,
                    fontSize = 12.sp
                )
                LtrText(
                    text = Formatters.fmtSpeed(stats.totalSpeedBytesPerSec),
                    color = p.text,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.bg2)
                    .border(1.dp, p.line, RoundedCornerShape(10.dp))
                    .padding(6.dp)
            ) {
                SparklineCanvas(data = stats.speedHistoryMb)
            }
        }

        if (compactGrid) {
            // 3-column mobile stat tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatTile(
                    label = if (en) "Active" else "نشطة",
                    value = stats.active.toString(),
                    valueColor = p.accentText,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = if (en) "Done" else "مكتملة",
                    value = stats.done.toString(),
                    valueColor = p.ok,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = if (en) "Size" else "الحجم",
                    value = Formatters.fmtBytes(stats.sessionBytes),
                    valueColor = p.text,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            // 2x2 desktop stat grid
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    label = if (en) "Active" else "نشطة الآن",
                    value = stats.active.toString(),
                    valueColor = p.accentText,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = if (en) "Queued" else "في الانتظار",
                    value = stats.queued.toString(),
                    valueColor = p.text,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    label = if (en) "Completed" else "مكتملة",
                    value = stats.done.toString(),
                    valueColor = p.ok,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = if (en) "Session Size" else "حجم الجلسة",
                    value = Formatters.fmtBytes(stats.sessionBytes),
                    valueColor = p.text,
                    modifier = Modifier.weight(1f)
                )
            }
            if (freeBytes > 0L) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (en) "Free Storage" else "المساحة المتاحة",
                        color = p.text3,
                        fontSize = 11.5.sp
                    )
                    LtrText(text = Formatters.fmtBytes(freeBytes), color = p.text2, fontSize = 11.5.sp)
                }
            }
        }

        // Open Downloads/Majra folder button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(p.surfaceHigh)
                .border(1.dp, p.line, RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenDownloads)
                .padding(vertical = 10.dp, horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = p.text,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = if (en) "Open Downloads/Majra" else "فتح مجلد Downloads/Majra",
                color = p.text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(p.surface2)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = p.text2,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        LtrText(
            text = value,
            color = valueColor,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun HistoryContent(
    history: List<HistoryItem>,
    filtered: List<HistoryItem>,
    filter: HistoryFilter,
    query: String,
    onFilterChange: (HistoryFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenFile: (HistoryItem) -> Unit,
    onShareFile: (HistoryItem) -> Unit,
    onCopyUrl: (HistoryItem) -> Unit,
    onRedo: (HistoryItem) -> Unit,
    onRetryAllFailed: () -> Unit = {},
    onShowError: (HistoryItem) -> Unit = {}
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    val failedCount = history.count { it.status == JobStatus.ERROR }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (failedCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(p.accentDim)
                    .border(1.dp, p.accent.copy(alpha = 0.4f), RoundedCornerShape(9.dp))
                    .clickable(onClick = onRetryAllFailed)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (en) "$failedCount failed download(s)" else "$failedCount تحميلات فاشلة",
                    color = p.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = p.accentText,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (en) "Retry all" else "إعادة الكل",
                        color = p.accentText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        // Filter segmented row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(p.surface2)
                .border(1.dp, p.line, RoundedCornerShape(10.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            HistoryFilter.entries.forEach { f ->
                val label = when (f) {
                    HistoryFilter.ALL -> if (en) "All" else "الكل"
                    HistoryFilter.DONE -> if (en) "Done" else "مكتمل"
                    HistoryFilter.CANCELLED -> if (en) "Cancelled" else "ملغى"
                }
                SegmentedTabButton(
                    text = label,
                    selected = filter == f,
                    onClick = { onFilterChange(f) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Search input
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(p.bg2)
                .border(1.dp, p.line, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = p.text3,
                modifier = Modifier.size(16.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = if (en) "Search history…" else "ابحث في السجل…",
                        color = p.text3,
                        fontSize = 12.sp
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = p.text, fontSize = 12.sp),
                    cursorBrush = SolidColor(p.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = if (en) "Clear" else "مسح",
                    tint = p.text3,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { onQueryChange("") }
                )
            }
        }

        if (history.isEmpty()) {
            Text(
                text = if (en) "No downloads yet" else "لا يوجد شيء في السجل بعد",
                color = p.text3,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp)
            )
        } else if (filtered.isEmpty()) {
            Text(
                text = if (en) "No matching results" else "لا نتائج مطابقة لبحثك",
                color = p.text3,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filtered.take(30).forEach { item ->
                    HistoryRow(
                        item = item,
                        onOpen = { onOpenFile(item) },
                        onShare = { onShareFile(item) },
                        onCopy = { onCopyUrl(item) },
                        onRedo = { onRedo(item) },
                        onShowError = { onShowError(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    item: HistoryItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onRedo: () -> Unit,
    onShowError: () -> Unit = {}
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(p.surface2)
            .clickable {
                when (item.status) {
                    JobStatus.DONE -> onOpen()
                    JobStatus.ERROR -> onShowError()
                    else -> Unit
                }
            }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (item.status == JobStatus.DONE) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (item.status == JobStatus.DONE) p.ok else p.accentText,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                color = p.text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            LtrText(
                text = buildString {
                    if (item.qualityLabel.isNotEmpty() && item.status == JobStatus.DONE) {
                        append(item.qualityLabel)
                        append(" • ")
                    }
                    if (item.status == JobStatus.ERROR && item.error.isNotEmpty()) {
                        append(item.error)
                    } else {
                        append(Formatters.fmtBytes(item.sizeBytes))
                    }
                },
                color = if (item.status == JobStatus.ERROR) p.accentText else p.text2,
                fontSize = 11.sp
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (item.status == JobStatus.DONE) {
                SmallActionIcon(Icons.Rounded.PlayArrow, if (en) "Play" else "تشغيل", onOpen)
                SmallActionIcon(Icons.Rounded.Share, if (en) "Share" else "مشاركة", onShare)
            }
            SmallActionIcon(Icons.Rounded.ContentCopy, if (en) "Copy link" else "نسخ الرابط", onCopy)
            SmallActionIcon(Icons.Rounded.Refresh, if (en) "Retry" else "إعادة", onRedo)
        }
    }
}

@Composable
private fun SmallActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val p = MajraTheme.palette
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = p.text2,
            modifier = Modifier.size(15.dp)
        )
    }
}
