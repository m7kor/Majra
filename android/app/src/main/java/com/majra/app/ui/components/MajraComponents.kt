package com.majra.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.majra.app.BuildConfig
import com.majra.app.data.ToastKind
import com.majra.app.data.ToastMessage
import com.majra.app.ui.theme.MajraTheme

@Composable
fun LtrText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.5.sp,
    fontWeight: FontWeight = FontWeight.Medium,
    modifier: Modifier = Modifier,
    maxLines: Int = 1
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = MajraTheme.monoFamily,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
    }
}

@Composable
fun DottedBackground(modifier: Modifier = Modifier) {
    val p = MajraTheme.palette
    Canvas(modifier = modifier.fillMaxSize()) {
        val step = 26.dp.toPx()
        val radius = 0.85.dp.toPx()
        val dotColor = p.line.copy(alpha = 0.25f)
        var y = step / 2f
        while (y < size.height) {
            var x = step / 2f
            while (x < size.width) {
                drawCircle(color = dotColor, radius = radius, center = Offset(x, y))
                x += step
            }
            y += step
        }
    }
}

@Composable
fun MajraTopBar(
    activeCount: Int,
    queuedCount: Int,
    isDark: Boolean,
    isEnglish: Boolean = false,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit = {},
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    val isBusy = activeCount > 0
    val statusText = when {
        activeCount > 0 -> if (isEnglish) "Active · $activeCount" else "يعمل · $activeCount"
        queuedCount > 0 -> if (isEnglish) "Queued · $queuedCount" else "منتظر · $queuedCount"
        else -> if (isEnglish) "Ready" else "جاهز"
    }

    val pulse = rememberInfiniteTransition(label = "pulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseScale"
    )
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.8f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseAlpha"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(p.bg.copy(alpha = 0.92f))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Brand (Matches majra_mobile_app.html & majra_desktop_studio.html)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Brush.linearGradient(listOf(p.accent, p.accent2))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    text = if (isEnglish) "Majra" else "مَجْرَى",
                    color = p.text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(7.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.surfaceHigh)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    LtrText(
                        text = "v${BuildConfig.VERSION_NAME.substringBefore('-')}",
                        color = p.text2,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Actions: Ready pill, EN/عربي toggle, theme toggle, settings
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Status pill (emerald container when ready, crimson tint when busy)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isBusy) p.accentDim else p.okBg)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(8.dp)) {
                        if (isBusy) {
                            Box(
                                modifier = Modifier
                                    .size((7f * pulseScale).dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, p.accent.copy(alpha = pulseAlpha), CircleShape)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isBusy) p.accent else p.ok)
                        )
                    }
                    Text(
                        text = statusText,
                        color = if (isBusy) p.accentText else p.okText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }

                // Language toggle button
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surface)
                        .border(1.dp, p.line, RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleLanguage)
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isEnglish) "عربي" else "EN",
                        color = p.text,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = if (isEnglish) MajraTheme.sansFamily else MajraTheme.monoFamily
                    )
                }

                MajraIconButton(
                    icon = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (isEnglish) "Toggle theme" else "تبديل المظهر",
                    onClick = onToggleTheme,
                    size = 34.dp
                )
                MajraIconButton(
                    icon = Icons.Rounded.Tune,
                    contentDescription = if (isEnglish) "Settings" else "الإعدادات",
                    onClick = onOpenSettings,
                    size = 34.dp
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(p.line)
        )
    }
}

@Composable
fun MajraIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tint: Color? = null
) {
    val p = MajraTheme.palette
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: p.text2,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun SectionHeader(
    number: String,
    title: String,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LtrText(
            text = number,
            color = p.accent,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = title,
            color = p.text,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(p.line)
        )
    }
}

@Composable
fun MajraChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) p.accentDim else Color.Transparent)
            .border(1.dp, if (selected) p.accent else p.line, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) p.accent else p.text2,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun MajraSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) (-17).dp else 0.dp, // RTL: start is right
        animationSpec = tween(180),
        label = "swThumb"
    )
    Box(
        modifier = modifier
            .width(38.dp)
            .height(21.dp)
            .clip(CircleShape)
            .background(if (checked) p.accent else p.line2)
            .clickable { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(15.dp)
                .clip(CircleShape)
                .background(p.bg)
        )
    }
}

@Composable
fun CelledProgressBar(
    percent: Float,
    indeterminate: Boolean,
    modifier: Modifier = Modifier,
    doneColor: Color? = null
) {
    val p = MajraTheme.palette
    val fill = doneColor ?: p.accent
    val anim = rememberInfiniteTransition(label = "indet")
    val indetOffset by anim.animateFloat(
        initialValue = 0f,
        targetValue = 0.66f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "indetOffset"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(9.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(p.bg2)
            .border(1.dp, p.line, RoundedCornerShape(99.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val gradient = Brush.horizontalGradient(colors = listOf(p.accent2, p.accent), startX = 0f, endX = w)
            if (indeterminate) {
                val segW = w * 0.34f
                val startX = w * indetOffset
                drawRect(brush = gradient, topLeft = Offset(startX, 0f), size = androidx.compose.ui.geometry.Size(segW, h))
            } else {
                val frac = (percent / 100f).coerceIn(0f, 1f)
                val fillW = w * frac
                if (fillW > 0f) {
                    if (doneColor != null) {
                        drawRect(color = fill, topLeft = Offset(w - fillW, 0f), size = androidx.compose.ui.geometry.Size(fillW, h))
                    } else {
                        drawRect(brush = Brush.horizontalGradient(colors = listOf(p.accent2, p.accent), startX = w - fillW, endX = w), topLeft = Offset(w - fillW, 0f), size = androidx.compose.ui.geometry.Size(fillW, h))
                    }
                }
            }

            // Segmented celled dividers (matches .pbar.celled)
            val step = 11.dp.toPx()
            val gap = 2.dp.toPx()
            var x = step
            while (x < w) {
                drawRect(
                    color = p.bg,
                    topLeft = Offset(x - gap, 0f),
                    size = androidx.compose.ui.geometry.Size(gap, h)
                )
                x += step
            }
        }
    }
}

@Composable
fun SparklineCanvas(
    data: List<Float>,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    Canvas(modifier = modifier.fillMaxWidth().height(64.dp)) {
        val w = size.width
        val h = size.height
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
        drawLine(
            color = p.line,
            start = Offset(0f, h * 0.33f),
            end = Offset(w, h * 0.33f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = dash
        )
        drawLine(
            color = p.line,
            start = Offset(0f, h * 0.66f),
            end = Offset(w, h * 0.66f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = dash
        )

        if (data.isEmpty()) return@Canvas
        val maxVal = maxOf(0.4f, data.maxOrNull() ?: 0.4f) * 1.18f
        val stepX = if (data.size > 1) w / (data.size - 1) else w

        val linePath = Path()
        val fillPath = Path()
        data.forEachIndexed { idx, v ->
            val px = w - idx * stepX
            val py = h - 2.dp.toPx() - (v / maxVal) * (h - 6.dp.toPx())
            if (idx == 0) {
                linePath.moveTo(px, py)
                fillPath.moveTo(px, h)
                fillPath.lineTo(px, py)
            } else {
                linePath.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
        }
        val lastX = w - (data.size - 1) * stepX
        fillPath.lineTo(lastX, h)
        fillPath.close()

        if (data.size > 1) {
            drawPath(path = fillPath, color = p.accentDim)
        }
        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(colors = listOf(p.accent2, p.accent), startX = 0f, endX = w),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun ToastHost(
    toast: ToastMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = MajraTheme.palette
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn(tween(220)) + slideInVertically { it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        toast?.let { msg ->
            val accentColor = when (msg.kind) {
                ToastKind.OK -> p.ok
                ToastKind.WARN -> p.warn
                ToastKind.ERR -> p.accent
                ToastKind.INFO -> p.text2
            }
            val icon = when (msg.kind) {
                ToastKind.OK -> Icons.Rounded.Check
                ToastKind.WARN -> Icons.Rounded.WarningAmber
                ToastKind.ERR -> Icons.Rounded.ErrorOutline
                ToastKind.INFO -> Icons.Rounded.Info
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.surface)
                    .border(1.dp, p.line2, RoundedCornerShape(18.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(48.dp)
                        .background(accentColor)
                )
                Spacer(Modifier.width(12.dp))
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(
                        text = msg.title,
                        color = p.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (msg.message.isNotEmpty()) {
                        Text(
                            text = msg.message,
                            color = p.text2,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (msg.actionLabel != null && msg.onAction != null) {
                    Box(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(7.dp))
                            .clickable {
                                msg.onAction.invoke()
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = msg.actionLabel,
                            color = accentColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "إغلاق",
                    tint = p.text3,
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(12.dp)
                        .size(16.dp)
                )
            }
        }
    }
}
