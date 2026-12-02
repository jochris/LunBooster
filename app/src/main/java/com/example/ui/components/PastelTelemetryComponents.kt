package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.TelemetrySample
import com.example.data.model.ThermalLevel
import com.example.ui.theme.TelemetryNumberLarge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

private object AppIconBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(128)

    fun get(packageName: String): ImageBitmap? = synchronized(cache) {
        cache.get(packageName)
    }

    fun put(packageName: String, bitmap: ImageBitmap) = synchronized(cache) {
        cache.put(packageName, bitmap)
    }
}

@Composable
fun LunMechaBackdrop(
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    val crossColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val step = 42.dp.toPx()

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.16f),
                    secondaryColor.copy(alpha = 0.05f),
                    Color.Transparent
                ),
                center = Offset(w * 0.85f, h * 0.08f),
                radius = w * 0.78f
            ),
            radius = w * 0.78f,
            center = Offset(w * 0.85f, h * 0.08f)
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    secondaryColor.copy(alpha = 0.10f),
                    Color.Transparent
                ),
                center = Offset(w * 0.12f, h * 0.72f),
                radius = w * 0.65f
            ),
            radius = w * 0.65f,
            center = Offset(w * 0.12f, h * 0.72f)
        )

        var x = step
        var col = 1
        while (x < w) {
            drawLine(
                color = gridLineColor,
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = 1f
            )
            var y = step
            var row = 1
            while (y < h) {
                if (col == 1) {
                    drawLine(
                        color = gridLineColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }
                if (col % 3 == 0 && row % 3 == 0) {
                    val arm = 4.dp.toPx()
                    drawLine(
                        color = crossColor,
                        start = Offset(x - arm, y),
                        end = Offset(x + arm, y),
                        strokeWidth = 1.5f
                    )
                    drawLine(
                        color = crossColor,
                        start = Offset(x, y - arm),
                        end = Offset(x, y + arm),
                        strokeWidth = 1.5f
                    )
                }
                y += step
                row++
            }
            x += step
            col++
        }

        val wingGap = 11.dp.toPx()
        for (i in 0..2) {
            val offset = i * wingGap
            drawLine(
                color = primaryColor.copy(alpha = 0.16f - i * 0.04f),
                start = Offset(w - 110.dp.toPx() + offset, 0f),
                end = Offset(w, 110.dp.toPx() - offset),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}

@Composable
fun LunTacticalCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    active: Boolean = false,
    chamferDp: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = remember(chamferDp) {
        CutCornerShape(
            topStart = chamferDp,
            topEnd = 3.dp,
            bottomEnd = chamferDp,
            bottomStart = 3.dp
        )
    }
    val effectiveBorder = if (active) accentColor.copy(alpha = 0.85f) else borderColor.copy(alpha = 0.75f)
    val bracketColor = if (active) accentColor else accentColor.copy(alpha = 0.65f)
    val stripeColor = accentColor.copy(alpha = if (active) 0.35f else 0.18f)

    val clickMod = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier
            .clip(shape)
            .then(clickMod)
            .drawWithContent {
                drawContent()
                val w = size.width
                val h = size.height
                val cut = chamferDp.toPx()
                val strokeW = 1.3.dp.toPx()

                val borderPath = Path().apply {
                    moveTo(cut, 0f)
                    lineTo(w - 3.dp.toPx(), 0f)
                    lineTo(w, 3.dp.toPx())
                    lineTo(w, h - cut)
                    lineTo(w - cut, h)
                    lineTo(3.dp.toPx(), h)
                    lineTo(0f, h - 3.dp.toPx())
                    lineTo(0f, cut)
                    close()
                }
                drawPath(
                    path = borderPath,
                    color = effectiveBorder,
                    style = Stroke(width = strokeW)
                )

                val bracketArm = 14.dp.toPx()
                val bracketPath = Path().apply {
                    moveTo(0f, cut + bracketArm)
                    lineTo(0f, cut)
                    lineTo(cut, 0f)
                    lineTo(cut + bracketArm, 0f)

                    moveTo(w, h - cut - bracketArm)
                    lineTo(w, h - cut)
                    lineTo(w - cut, h)
                    lineTo(w - cut - bracketArm, h)
                }
                drawPath(
                    path = bracketPath,
                    color = bracketColor,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Square)
                )

                val stripeStep = 7.dp.toPx()
                for (i in 0..2) {
                    val sx = w - 28.dp.toPx() + i * stripeStep
                    drawLine(
                        color = stripeColor,
                        start = Offset(sx, 5.dp.toPx()),
                        end = Offset(sx - 7.dp.toPx(), 13.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                if (active) {
                    drawLine(
                        color = accentColor,
                        start = Offset(2.dp.toPx(), cut + 6.dp.toPx()),
                        end = Offset(2.dp.toPx(), h - 10.dp.toPx()),
                        strokeWidth = 3.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
    ) {
        Box(content = content)
    }
}

@Composable
fun PastelArcGauge(
    progress: Float,
    valueText: String,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 136.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "arc_gauge_progress"
    )

    val secondaryColor = MaterialTheme.colorScheme.secondary
    val outlineColor = MaterialTheme.colorScheme.outline
    val arcBrush = remember(secondaryColor, accentColor) {
        Brush.sweepGradient(colors = listOf(secondaryColor, accentColor, accentColor))
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val outerTickRadius = minDim / 2f - 3.dp.toPx()
            val totalTicks = 24
            val startDeg = 140f
            val sweepDeg = 260f
            val activeTicks = (totalTicks * animatedProgress).toInt()

            for (i in 0..totalTicks) {
                val angleDeg = startDeg + (sweepDeg * i / totalTicks)
                val rad = Math.toRadians(angleDeg.toDouble())
                val isMajor = i % 6 == 0
                val tickLen = if (isMajor) 7.dp.toPx() else 4.dp.toPx()
                val r1 = outerTickRadius - tickLen
                val r2 = outerTickRadius
                val p1 = Offset(
                    center.x + (r1 * cos(rad)).toFloat(),
                    center.y + (r1 * sin(rad)).toFloat()
                )
                val p2 = Offset(
                    center.x + (r2 * cos(rad)).toFloat(),
                    center.y + (r2 * sin(rad)).toFloat()
                )
                drawLine(
                    color = if (i <= activeTicks) accentColor else outlineColor.copy(alpha = 0.45f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.3.dp.toPx(),
                    cap = StrokeCap.Square
                )
            }

            val strokeWidth = minDim * 0.095f
            val inset = strokeWidth / 2f + 12.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val strokeStyle = Stroke(width = strokeWidth, cap = StrokeCap.Butt)

            drawArc(
                color = trackColor,
                startAngle = startDeg,
                sweepAngle = sweepDeg,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle
            )

            drawArc(
                brush = arcBrush,
                startAngle = startDeg,
                sweepAngle = sweepDeg * animatedProgress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle
            )

            val innerRadius = (arcSize.minDimension / 2f) - strokeWidth * 0.85f
            drawCircle(
                color = secondaryColor.copy(alpha = 0.25f),
                radius = innerRadius,
                center = center,
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                )
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = valueText,
                style = TelemetryNumberLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "[ ${label.uppercase()} ]",
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun PastelSparklineChart(
    samples: List<TelemetrySample>,
    modifier: Modifier = Modifier
) {
    val tempColor = MaterialTheme.colorScheme.tertiary
    val ramColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val ramPath = remember { Path() }
    val ramFill = remember { Path() }
    val tempPath = remember { Path() }
    val fillBrush = remember(ramColor) {
        Brush.verticalGradient(colors = listOf(ramColor.copy(alpha = 0.28f), Color.Transparent))
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(136.dp)
    ) {
        val w = size.width
        val h = size.height
        val padY = 14f

        for (i in 0..3) {
            val y = padY + ((h - padY * 2) * i / 3f)
            drawLine(
                color = gridColor.copy(alpha = 0.55f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            )
        }

        for (i in 1..5) {
            val x = w * i / 6f
            drawLine(
                color = gridColor.copy(alpha = 0.35f),
                start = Offset(x, padY),
                end = Offset(x, h - padY),
                strokeWidth = 1f
            )
        }

        if (samples.size < 2) return@Canvas

        val stepX = w / (samples.size - 1).coerceAtLeast(1)

        ramPath.reset()
        ramFill.reset()
        tempPath.reset()

        samples.forEachIndexed { idx, s ->
            val x = idx * stepX
            val normalized = (s.ramPercent / 100f).coerceIn(0f, 1f)
            val y = h - padY - normalized * (h - padY * 2)
            if (idx == 0) {
                ramPath.moveTo(x, y)
                ramFill.moveTo(x, h)
                ramFill.lineTo(x, y)
            } else {
                ramPath.lineTo(x, y)
                ramFill.lineTo(x, y)
            }
            if (idx == samples.lastIndex) {
                ramFill.lineTo(x, h)
                ramFill.close()
            }
        }

        drawPath(path = ramFill, brush = fillBrush)
        drawPath(
            path = ramPath,
            color = ramColor,
            style = Stroke(width = 4.5f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        )

        samples.forEachIndexed { idx, s ->
            val x = idx * stepX
            val normalized = ((s.tempCelsius - 22f) / 28f).coerceIn(0f, 1f)
            val y = h - padY - normalized * (h - padY * 2)
            if (idx == 0) {
                tempPath.moveTo(x, y)
            } else {
                tempPath.lineTo(x, y)
            }
        }
        drawPath(
            path = tempPath,
            color = tempColor,
            style = Stroke(width = 4.5f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        )
    }
}

@Composable
fun ThermalStatusChip(
    level: ThermalLevel,
    tempCelsius: Float,
    modifier: Modifier = Modifier
) {
    val (bg, fg, labelRes) = when (level) {
        ThermalLevel.COOL -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.secondary,
            R.string.thermal_status_cool
        )
        ThermalLevel.NORMAL -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            R.string.thermal_status_normal
        )
        ThermalLevel.WARM -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.tertiary,
            R.string.thermal_status_warm
        )
        ThermalLevel.HOT -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.error,
            R.string.thermal_status_hot
        )
    }

    val chipShape = CutCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomEnd = 10.dp, bottomStart = 2.dp)

    Surface(
        modifier = modifier
            .clip(chipShape)
            .border(1.2.dp, fg.copy(alpha = 0.65f), chipShape),
        color = bg.copy(alpha = 0.85f),
        shape = chipShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CutCornerShape(2.dp))
                    .background(fg)
            )
            Text(
                text = "${stringResource(labelRes).uppercase()} // ${String.format("%.1f°C", tempCelsius)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun AppIconThumbnail(
    packageName: String,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = AppIconBitmapCache.get(packageName),
        key1 = packageName
    ) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(packageName)
                    drawableToBitmap(drawable, 84).asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                AppIconBitmapCache.put(packageName, loaded)
                value = loaded
            }
        }
    }

    val iconShape = CutCornerShape(topStart = 10.dp, topEnd = 3.dp, bottomEnd = 10.dp, bottomStart = 3.dp)
    val activeBitmap = bitmap
    if (activeBitmap != null) {
        Image(
            bitmap = activeBitmap,
            contentDescription = label,
            modifier = modifier
                .size(size)
                .clip(iconShape)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), iconShape)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(iconShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), iconShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        val src = drawable.bitmap
        if (src.width <= sizePx * 2 && src.height <= sizePx * 2) {
            return src
        }
    }
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bmp
}

@Composable
fun PastelSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(5.dp)
                .height(16.dp)
                .clip(CutCornerShape(topStart = 2.dp, bottomEnd = 2.dp))
                .background(primary)
        )
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp
            ),
            color = MaterialTheme.colorScheme.onBackground
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
        ) {
            val midY = size.height / 2f
            if (size.width > 16f) {
                drawLine(
                    color = outline,
                    start = Offset(4f, midY),
                    end = Offset(size.width - 8f, midY),
                    strokeWidth = 1.dp.toPx()
                )
                drawCircle(
                    color = primary.copy(alpha = 0.7f),
                    radius = 2.5.dp.toPx(),
                    center = Offset(size.width - 6f, midY)
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}
