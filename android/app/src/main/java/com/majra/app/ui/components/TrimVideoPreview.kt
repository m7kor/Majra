package com.majra.app.ui.components

import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.majra.app.data.Formatters
import com.majra.app.ui.theme.MajraTheme
import kotlinx.coroutines.delay
import java.io.File

@OptIn(UnstableApi::class)
@Composable
fun TrimVideoPreview(
    localFilePath: String?,
    loading: Boolean,
    error: String?,
    thumbnailUrl: String,
    totalDurationSec: Int,
    fromSec: Double,
    toSec: Double,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    val en = MajraTheme.isEnglish
    val context = LocalContext.current

    val fromMs = (fromSec.coerceAtLeast(0.0) * 1000).toLong()
    val toMs = (toSec.coerceAtLeast(fromSec + 0.5) * 1000).toLong()
    val totalMs = (totalDurationSec.coerceAtLeast(1) * 1000L)

    // State 1: Downloading lightweight local preview OR error
    if (localFilePath.isNullOrBlank()) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.bg2)
                    .border(1.dp, p.line, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xE0111114))
                        .border(1.dp, p.line2, RoundedCornerShape(9.dp))
                        .clickable(enabled = !loading) { onRetry() }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    if (loading) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            CircularProgressIndicator(
                                color = p.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (en) "Preparing preview…" else "جارٍ تحضير المعاينة الخفيفة…",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else if (error != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (en) "Preview failed — tap to retry" else "تعذرت المعاينة — اضغط لإعادة المحاولة",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (en) "Tap to load live preview" else "اضغط لتحضير المعاينة المباشرة",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
            CutTimelineBar(totalMs = totalMs, fromMs = fromMs, toMs = toMs, playheadMs = fromMs)
        }
        return
    }

    // State 2: Local MP4 ready — instant ExoPlayer playback & frame-accurate scrubbing!
    var isPlaying by remember { mutableStateOf(false) }
    var hasStarted by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(fromMs) }
    var playbackError by remember { mutableStateOf(false) }

    if (playbackError) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.bg2)
                    .border(1.dp, p.line, RoundedCornerShape(10.dp))
                    .clickable { onRetry() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (en) "Playback failed — tap to retry" else "تعذر تشغيل المعاينة — اضغط لإعادة المحاولة",
                    color = p.text,
                    fontSize = 12.sp
                )
            }
            CutTimelineBar(totalMs = totalMs, fromMs = fromMs, toMs = toMs, playheadMs = fromMs)
        }
        return
    }

    val player = remember(localFilePath) {
        val uri = Uri.fromFile(File(localFilePath))
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            seekTo(fromMs)
            playWhenReady = false
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) hasStarted = true
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e("TrimPreview", "Local ExoPlayer error (${error.errorCodeName}): ${error.message}", error)
                playbackError = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // Jump immediately to start handle when dragged
    LaunchedEffect(fromMs) {
        if (!isPlaying || currentPosMs < fromMs || currentPosMs >= toMs) {
            player.seekTo(fromMs)
            currentPosMs = fromMs
        }
    }

    // Loop playback strictly inside [fromMs, toMs]
    LaunchedEffect(player, isPlaying, fromMs, toMs) {
        while (isPlaying) {
            val pos = player.currentPosition
            currentPosMs = pos
            if (pos >= toMs) {
                player.seekTo(fromMs)
                currentPosMs = fromMs
            }
            delay(60)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black)
                .border(1.dp, p.line, RoundedCornerShape(10.dp))
                .clickable {
                    if (isPlaying) {
                        player.pause()
                    } else {
                        if (player.currentPosition < fromMs || player.currentPosition >= toMs - 100L) {
                            player.seekTo(fromMs)
                        }
                        player.play()
                    }
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        this.player = player
                    }
                },
                update = { view -> view.player = player },
                modifier = Modifier.fillMaxSize()
            )

            if (!hasStarted) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Center Play/Pause overlay
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xC8111114))
                    .border(1.5.dp, Color.White.copy(alpha = 0.78f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل المعاينة",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }

            // Live timestamp badge
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC0F0E0D))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (isPlaying) p.accent else p.ok)
                )
                LtrText(
                    text = Formatters.fmtDur(currentPosMs / 1000.0),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Selected cut range badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(p.accent.copy(alpha = 0.92f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                LtrText(
                    text = "${Formatters.fmtDur(fromSec)} → ${Formatters.fmtDur(toSec)}",
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Visual LTR timeline bar showing the cut window + moving playhead
        CutTimelineBar(totalMs = totalMs, fromMs = fromMs, toMs = toMs, playheadMs = currentPosMs)
    }
}

@Composable
private fun CutTimelineBar(
    totalMs: Long,
    fromMs: Long,
    toMs: Long,
    playheadMs: Long
) {
    val p = MajraTheme.palette
    val safeTotal = totalMs.coerceAtLeast(1L).toFloat()
    val startFrac = (fromMs / safeTotal).coerceIn(0f, 1f)
    val endFrac = (toMs / safeTotal).coerceIn(startFrac, 1f)
    val headFrac = (playheadMs / safeTotal).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(p.bg2)
            .border(1.dp, p.line, RoundedCornerShape(4.dp))
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val x1 = w * startFrac
            val x2 = w * endFrac
            drawRect(
                color = p.accent.copy(alpha = 0.85f),
                topLeft = androidx.compose.ui.geometry.Offset(x1, 0f),
                size = androidx.compose.ui.geometry.Size((x2 - x1).coerceAtLeast(2f), h)
            )
            val px = (w * headFrac).coerceIn(1f, w - 1f)
            drawRect(
                color = Color.White,
                topLeft = androidx.compose.ui.geometry.Offset(px - 1.5f, 0f),
                size = androidx.compose.ui.geometry.Size(3f, h)
            )
        }
    }
}
