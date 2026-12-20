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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.majra.app.ui.components.CelledProgressBar
import com.majra.app.ui.components.LtrText
import com.majra.app.ui.components.MajraChip
import com.majra.app.ui.components.MajraIconButton
import com.majra.app.ui.components.SectionHeader
import com.majra.app.ui.components.SparklineCanvas
import com.majra.app.ui.theme.MajraTheme

@Composable
fun ActiveJobsSection(
    jobs: List<DownloadJobState>,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(number = "03", title = "التحميلات النشطة")

        if (jobs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 34.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = p.text3.copy(alpha = 0.55f),
                    modifier = Modifier.size(38.dp)
                )
                Text(
                    text = "لا توجد تحميلات نشطة\nالصق رابطًا في الأعلى — أو شاركه مباشرة من التطبيقات",
                    color = p.text3,
                    fontSize = 13.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(
                modifier = Modifier.animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                jobs.forEach { job ->
                    ActiveJobCard(job = job, onCancel = { onCancel(job.id) })
                }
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
    val indeterminate = job.status == JobStatus.QUEUED ||
        job.status == JobStatus.META ||
        job.status == JobStatus.MERGING

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(13.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            AsyncImage(
                model = job.thumb,
                contentDescription = job.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(86.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(7.dp))
                    .background(p.bg2)
                    .border(1.dp, p.line, RoundedCornerShape(7.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = job.title,
                    color = p.text,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LtrText(
                    text = job.filename,
                    color = p.text3,
                    fontSize = 11.sp
                )
            }
            MajraIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "إلغاء التحميل",
                onClick = onCancel,
                size = 32.dp,
                tint = p.accent
            )
        }

        Spacer(Modifier.height(12.dp))
        CelledProgressBar(percent = job.percent, indeterminate = indeterminate)
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            JobMetric(label = "المرحلة", value = job.stageText, isMono = false)
            JobMetric(label = "السرعة", value = Formatters.fmtSpeed(job.speedBytesPerSec), isMono = true)
            JobMetric(
                label = "المحمّل",
                value = if (job.totalBytes > 0) "${Formatters.fmtBytes(job.downloadedBytes)} / ${Formatters.fmtBytes(job.totalBytes)}"
                else Formatters.fmtBytes(job.downloadedBytes),
                isMono = true
            )
            JobMetric(
                label = "المتبقي",
                value = if (job.etaSeconds > 0) Formatters.fmtDur(job.etaSeconds) else "—",
                isMono = true
            )
        }
    }
}

@Composable
private fun JobMetric(label: String, value: String, isMono: Boolean) {
    val p = MajraTheme.palette
    Column {
        Text(text = label, color = p.text3, fontSize = 10.sp)
        if (isMono) {
            LtrText(text = value, color = p.text, fontSize = 11.5.sp)
        } else {
            Text(
                text = value,
                color = p.text2,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
    onFilterChange: (HistoryFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenFile: (HistoryItem) -> Unit,
    onShareFile: (HistoryItem) -> Unit,
    onCopyUrl: (HistoryItem) -> Unit,
    onRedo: (HistoryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(18.dp))
    ) {
        // Monitor section
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = p.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(text = "لوحة المراقبة", color = p.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Text(text = "سرعة التحميل الإجمالية الآن", color = p.text3, fontSize = 11.sp)
            LtrText(
                text = Formatters.fmtSpeed(stats.totalSpeedBytesPerSec),
                color = p.text,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            SparklineCanvas(data = stats.speedHistoryMb)
            Spacer(Modifier.height(10.dp))

            val freeBytes = remember {
                runCatching {
                    val stat = StatFs(Environment.getDataDirectory().path)
                    stat.availableBlocksLong * stat.blockSizeLong
                }.getOrDefault(0L)
            }
            StatRow("نشطة الآن", stats.active.toString(), highlight = true)
            StatRow("في الانتظار", stats.queued.toString())
            StatRow("مكتملة هذه الجلسة", stats.done.toString())
            StatRow("حجم ما نُزّل", Formatters.fmtBytes(stats.sessionBytes), last = freeBytes <= 0L)
            if (freeBytes > 0L) {
                StatRow("المساحة المتاحة", Formatters.fmtBytes(freeBytes), last = true)
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(p.surface2)
                    .border(1.dp, p.line2, RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenDownloads)
                    .padding(vertical = 10.dp),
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
                    text = "فتح مجلد التحميلات",
                    color = p.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.line))

        // History section
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(text = "سجل التحميل", color = p.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    HistoryFilter.entries.forEach { f ->
                        MajraChip(
                            text = f.labelAr,
                            selected = filter == f,
                            onClick = { onFilterChange(f) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Search box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(p.bg2)
                    .border(1.dp, p.line, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = p.text3,
                    modifier = Modifier.size(15.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(text = "ابحث في السجل…", color = p.text3, fontSize = 12.5.sp)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = p.text, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(p.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "مسح البحث",
                        tint = p.text3,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onQueryChange("") }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            if (history.isEmpty()) {
                Text(
                    text = "لا يوجد شيء في السجل بعد",
                    color = p.text3,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp)
                )
            } else if (filtered.isEmpty()) {
                Text(
                    text = "لا نتائج مطابقة لبحثك",
                    color = p.text3,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp)
                )
            } else {
                filtered.take(30).forEachIndexed { idx, item ->
                    HistoryRow(
                        item = item,
                        onOpen = { onOpenFile(item) },
                        onShare = { onShareFile(item) },
                        onCopy = { onCopyUrl(item) },
                        onRedo = { onRedo(item) }
                    )
                    if (idx < minOf(filtered.size, 30) - 1) {
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.line))
                    }
                }
            }
        }
    }
}

@Composable
private fun StatRow(
    label: String,
    value: String,
    highlight: Boolean = false,
    last: Boolean = false
) {
    val p = MajraTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = p.text2, fontSize = 12.5.sp)
        LtrText(
            text = value,
            color = if (highlight) p.accent else p.text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
    if (!last) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.line.copy(alpha = 0.55f)))
    }
}

@Composable
private fun HistoryRow(
    item: HistoryItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onRedo: () -> Unit
) {
    val p = MajraTheme.palette
    val dotColor = when (item.status) {
        JobStatus.DONE -> p.ok
        JobStatus.ERROR -> p.accent
        else -> p.text3
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (item.status == JobStatus.DONE) onOpen() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
        AsyncImage(
            model = item.thumb,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(52.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(5.dp))
                .background(p.bg2)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = p.text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (item.qualityLabel.isNotEmpty() && item.status == JobStatus.DONE) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(p.accentDim)
                            .border(0.5.dp, p.accent.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        LtrText(text = item.qualityLabel, color = p.accent, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                LtrText(
                    text = "${item.error.ifEmpty { item.filename }} · ${Formatters.fmtBytes(item.sizeBytes)} · ${Formatters.formatHourMinute(item.timestampMs)}",
                    color = if (item.status == JobStatus.ERROR) p.accent else p.text3,
                    fontSize = 10.sp
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (item.status == JobStatus.DONE) {
                SmallActionIcon(Icons.Rounded.PlayArrow, "تشغيل", onOpen)
                SmallActionIcon(Icons.Rounded.Share, "مشاركة", onShare)
            }
            SmallActionIcon(Icons.Rounded.ContentCopy, "نسخ الرابط", onCopy)
            SmallActionIcon(Icons.Rounded.Refresh, "إعادة", onRedo)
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
            tint = p.text3,
            modifier = Modifier.size(15.dp)
        )
    }
}
