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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.TelemetrySample
import com.example.data.model.ThermalLevel
import com.example.ui.theme.TelemetryNumberLarge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val arcBrush = remember(secondaryColor, accentColor) {
        Brush.sweepGradient(colors = listOf(secondaryColor, accentColor, accentColor))
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = this.size.minDimension * 0.11f
            val inset = strokeWidth / 2f + 4f
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val strokeStyle = Stroke(width = strokeWidth, cap = StrokeCap.Round)

            drawArc(
                color = trackColor,
                startAngle = 145f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle
            )

            drawArc(
                brush = arcBrush,
                startAngle = 145f,
                sweepAngle = 250f * animatedProgress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = valueText,
                style = TelemetryNumberLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
        Brush.verticalGradient(colors = listOf(ramColor.copy(alpha = 0.22f), Color.Transparent))
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(132.dp)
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
                strokeWidth = 1.5f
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
                val prevX = (idx - 1) * stepX
                val prevNorm = (samples[idx - 1].ramPercent / 100f).coerceIn(0f, 1f)
                val prevY = h - padY - prevNorm * (h - padY * 2)
                val ctrlX = (prevX + x) / 2f
                ramPath.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
                ramFill.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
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
            style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        samples.forEachIndexed { idx, s ->
            val x = idx * stepX
            val normalized = ((s.tempCelsius - 22f) / 28f).coerceIn(0f, 1f)
            val y = h - padY - normalized * (h - padY * 2)
            if (idx == 0) {
                tempPath.moveTo(x, y)
            } else {
                val prevX = (idx - 1) * stepX
                val prevNorm = ((samples[idx - 1].tempCelsius - 22f) / 28f).coerceIn(0f, 1f)
                val prevY = h - padY - prevNorm * (h - padY * 2)
                val ctrlX = (prevX + x) / 2f
                tempPath.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
            }
        }
        drawPath(
            path = tempPath,
            color = tempColor,
            style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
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
            MaterialTheme.colorScheme.onSecondaryContainer,
            R.string.thermal_status_cool
        )
        ThermalLevel.NORMAL -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            R.string.thermal_status_normal
        )
        ThermalLevel.WARM -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            R.string.thermal_status_warm
        )
        ThermalLevel.HOT -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            R.string.thermal_status_hot
        )
    }

    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(50)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Text(
                text = "${stringResource(labelRes)} • ${String.format("%.1f°C", tempCelsius)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = fg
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

    val activeBitmap = bitmap
    if (activeBitmap != null) {
        Image(
            bitmap = activeBitmap,
            contentDescription = label,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(14.dp))
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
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
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}
