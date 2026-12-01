package com.prayertimes.aod.aod

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prayertimes.aod.data.DailyPrayerTimes
import com.prayertimes.aod.data.PrayerName
import com.prayertimes.aod.service.ActiveMediaState
import com.prayertimes.aod.service.ActiveNotifIcon
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EmeraldAccent = Color(0xFF6EE7B7)
private val TimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
private val HourFormatter = DateTimeFormatter.ofPattern("HH", Locale.getDefault())
private val MinuteFormatter = DateTimeFormatter.ofPattern("mm", Locale.getDefault())
private val DateFormatter = DateTimeFormatter.ofPattern("EEE MMM d", Locale.getDefault())

// Burn-in protection: shifts the entire AOD layout a few pixels every minute
private val BurnInShifts = listOf(
    IntOffset(0, 0),
    IntOffset(6, -4),
    IntOffset(-5, 6),
    IntOffset(5, 5),
    IntOffset(-6, -3),
    IntOffset(3, -6),
    IntOffset(-4, 4),
    IntOffset(4, 2)
)

@Composable
fun AodScreen(
    time: LocalTime,
    date: LocalDate,
    batteryPercent: Int,
    isCharging: Boolean,
    prayerTimes: DailyPrayerTimes,
    notificationIcons: List<ActiveNotifIcon>,
    mediaState: ActiveMediaState? = null,
    brightnessFraction: Float,
    isInPocket: Boolean,
    pixelShiftTick: Int,
    onMediaPrevious: () -> Unit = {},
    onMediaPlayPause: () -> Unit = {},
    onMediaNext: () -> Unit = {},
    onDoubleTapDismiss: () -> Unit
) {
    // Pure #000000 true black for AMOLED power savings
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTapDismiss() })
            }
    ) {
        if (isInPocket) {
            // Zero lit pixels when proximity sensor is covered
            return@Box
        }

        val shift = BurnInShifts[pixelShiftTick % BurnInShifts.size]
        val contentAlpha = (0.65f + 0.35f * brightnessFraction).coerceIn(0.65f, 1.0f)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset { shift }
                .alpha(contentAlpha)
                .padding(horizontal = 20.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Push clock down comfortably into the upper-middle area
            Spacer(modifier = Modifier.weight(0.35f))

            // Date + Big iOS-style Liquid Glass Clock + Battery
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = date.format(DateFormatter),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp
                )

                Spacer(modifier = Modifier.height(34.dp))

                LiquidGlassOutlineClock(
                    hours = time.format(HourFormatter),
                    minutes = time.format(MinuteFormatter)
                )

                Spacer(modifier = Modifier.height(38.dp))

                BatteryRow(
                    percent = batteryPercent,
                    isCharging = isCharging
                )
            }

            // Generous gap between battery and prayer table
            Spacer(modifier = Modifier.height(48.dp))

            // Rectangular bordered 5-Prayer Strip (Current Prayer Highlighted)
            PrayerStrip(
                prayerTimes = prayerTimes,
                currentPrayer = prayerTimes.currentPrayer(time)
            )

            Spacer(modifier = Modifier.weight(1f))

            // Music player (just above notifications) + Notification icons + Fingerprint
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 54.dp)
            ) {
                if (mediaState != null) {
                    MediaControlPill(
                        mediaState = mediaState,
                        onPrevious = onMediaPrevious,
                        onPlayPause = onMediaPlayPause,
                        onNext = onMediaNext
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }

                if (notificationIcons.isNotEmpty()) {
                    NotificationIconsRow(icons = notificationIcons)
                    Spacer(modifier = Modifier.height(24.dp))
                }

                FingerprintHint()
            }
        }
    }
}

/**
 * Big iOS-style Liquid Glass clock with balanced proportions (big, not skinny/stretched)
 * and circular colon dots.
 */
@Composable
private fun LiquidGlassOutlineClock(hours: String, minutes: String) {
    val strokePx = with(LocalDensity.current) { 1.7.dp.toPx() }
    val baseStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 132.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-5).sp,
        fontFeatureSettings = "tnum"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        GlassDigits(text = hours, style = baseStyle, strokePx = strokePx)

        Column(
            verticalArrangement = Arrangement.spacedBy(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 6.dp)
        ) {
            ColonDot(strokePx = strokePx)
            ColonDot(strokePx = strokePx)
        }

        GlassDigits(text = minutes, style = baseStyle, strokePx = strokePx)
    }
}

@Composable
private fun GlassDigits(text: String, style: TextStyle, strokePx: Float) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.graphicsLayer {
            scaleY = 1.48f
            scaleX = 0.88f
        }
    ) {
        // Translucent frosted glass fill
        Text(
            text = text,
            style = style.copy(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFEAF3FF).copy(alpha = 0.34f),
                        Color(0xFFD0E4FF).copy(alpha = 0.14f)
                    )
                )
            )
        )
        // Crisp glass edge rim
        Text(
            text = text,
            style = style.copy(
                color = Color(0xFFEAF3FF).copy(alpha = 0.78f),
                drawStyle = Stroke(width = strokePx)
            )
        )
    }
}

@Composable
private fun ColonDot(strokePx: Float) {
    Canvas(modifier = Modifier.size(12.dp)) {
        drawCircle(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFEAF3FF).copy(alpha = 0.38f),
                    Color(0xFFD0E4FF).copy(alpha = 0.18f)
                )
            )
        )
        drawCircle(
            color = Color(0xFFEAF3FF).copy(alpha = 0.78f),
            style = Stroke(width = strokePx)
        )
    }
}

@Composable
private fun BatteryRow(percent: Int, isCharging: Boolean) {
    val tint = if (isCharging) EmeraldAccent else Color.White.copy(alpha = 0.78f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Canvas(modifier = Modifier.size(width = 20.dp, height = 11.dp)) {
            val bodyWidth = size.width - 3.dp.toPx()
            val stroke = 1.3.dp.toPx()
            drawRoundRect(
                color = tint,
                topLeft = Offset.Zero,
                size = Size(bodyWidth, size.height),
                cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                style = Stroke(width = stroke)
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(bodyWidth + 1.dp.toPx(), size.height * 0.28f),
                size = Size(2.dp.toPx(), size.height * 0.44f),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
            val pad = 2.2.dp.toPx()
            val fillWidth = ((bodyWidth - pad * 2) * (percent / 100f)).coerceAtLeast(1.dp.toPx())
            drawRoundRect(
                color = tint,
                topLeft = Offset(pad, pad),
                size = Size(fillWidth, size.height - pad * 2),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (isCharging) "$percent% ⚡" else "$percent%",
            color = tint,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun PrayerStrip(
    prayerTimes: DailyPrayerTimes,
    currentPrayer: PrayerName
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        prayerTimes.asList().forEach { (name, time) ->
            val isCurrent = name == currentPrayer
            val itemModifier = if (isCurrent) {
                Modifier
                    .weight(1f)
                    .border(
                        border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(vertical = 10.dp, horizontal = 2.dp)
            } else {
                Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp, horizontal = 2.dp)
            }

            Column(
                modifier = itemModifier,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = name.shortName,
                    color = if (isCurrent) EmeraldAccent else Color.White.copy(alpha = 0.52f),
                    fontSize = 14.sp,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = time.format(TimeFormatter),
                    color = if (isCurrent) Color.White.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.74f),
                    fontSize = 14.sp,
                    fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun MediaControlPill(
    mediaState: ActiveMediaState,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Small album art thumbnail in the left corner
        val artBitmap = remember(mediaState.albumArt) {
            mediaState.albumArt?.asImageBitmap()
        }
        if (artBitmap != null) {
            Image(
                bitmap = artBitmap,
                contentDescription = mediaState.title,
                modifier = Modifier
                    .size(42.dp)
                    .border(BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)), RoundedCornerShape(8.dp))
                    .alpha(0.88f)
            )
            Spacer(modifier = Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = mediaState.title,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (mediaState.artist.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = mediaState.artist,
                    color = Color.White.copy(alpha = 0.52f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Previous
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clickable(onClick = onPrevious),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val tint = Color.White.copy(alpha = 0.72f)
                    drawRect(color = tint, topLeft = Offset(0f, 2f), size = Size(2.5.dp.toPx(), size.height - 4f))
                    val path = Path().apply {
                        moveTo(size.width, 2f)
                        lineTo(4.dp.toPx(), size.height / 2f)
                        lineTo(size.width, size.height - 2f)
                        close()
                    }
                    drawPath(path, color = tint)
                }
            }

            // Play / Pause
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)), RoundedCornerShape(50))
                    .clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(14.dp)) {
                    val tint = Color.White.copy(alpha = 0.90f)
                    if (mediaState.isPlaying) {
                        val barW = 3.dp.toPx()
                        drawRect(color = tint, topLeft = Offset(2.dp.toPx(), 1f), size = Size(barW, size.height - 2f))
                        drawRect(color = tint, topLeft = Offset(size.width - barW - 2.dp.toPx(), 1f), size = Size(barW, size.height - 2f))
                    } else {
                        val path = Path().apply {
                            moveTo(3.dp.toPx(), 1f)
                            lineTo(size.width - 1f, size.height / 2f)
                            lineTo(3.dp.toPx(), size.height - 1f)
                            close()
                        }
                        drawPath(path, color = tint)
                    }
                }
            }

            // Next
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clickable(onClick = onNext),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val tint = Color.White.copy(alpha = 0.72f)
                    val path = Path().apply {
                        moveTo(0f, 2f)
                        lineTo(size.width - 4.dp.toPx(), size.height / 2f)
                        lineTo(0f, size.height - 2f)
                        close()
                    }
                    drawPath(path, color = tint)
                    drawRect(
                        color = tint,
                        topLeft = Offset(size.width - 2.5.dp.toPx(), 2f),
                        size = Size(2.5.dp.toPx(), size.height - 4f)
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationIconsRow(icons: List<ActiveNotifIcon>) {
    val context = LocalContext.current

    Row(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icons.forEach { item ->
            val iconBitmap = remember(item.packageName, item.smallIcon) {
                loadSmallNotificationBitmap(context, item)
            }
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = item.packageName,
                    modifier = Modifier.size(26.dp),
                    colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.52f))
                )
            }
        }
    }
}

@Composable
private fun FingerprintHint() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .border(
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    shape = RoundedCornerShape(50)
                )
        ) {
            Canvas(modifier = Modifier.size(22.dp)) {
                val stroke = Stroke(width = 1.4.dp.toPx())
                val tint = Color.White.copy(alpha = 0.36f)
                // Concentric fingerprint arcs
                drawArc(
                    color = tint,
                    startAngle = 210f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(size.width * 0.08f, size.height * 0.08f),
                    size = Size(size.width * 0.84f, size.height * 0.84f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 195f,
                    sweepAngle = 190f,
                    useCenter = false,
                    topLeft = Offset(size.width * 0.22f, size.height * 0.22f),
                    size = Size(size.width * 0.56f, size.height * 0.56f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 220f,
                    useCenter = false,
                    topLeft = Offset(size.width * 0.36f, size.height * 0.36f),
                    size = Size(size.width * 0.28f, size.height * 0.28f),
                    style = stroke
                )
            }
        }

        Text(
            text = "Double tap to wake",
            color = Color.White.copy(alpha = 0.34f),
            fontSize = 12.sp
        )
    }
}

private fun loadSmallNotificationBitmap(context: Context, item: ActiveNotifIcon): ImageBitmap? {
    return runCatching {
        val drawable: Drawable? = item.smallIcon?.loadDrawable(context)
        if (drawable != null) {
            val size = 54
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            bitmap.asImageBitmap()
        } else {
            null
        }
    }.getOrNull()
}
