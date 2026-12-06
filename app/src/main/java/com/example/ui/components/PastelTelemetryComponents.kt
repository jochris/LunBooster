package com.example.ui.components

import android.content.Context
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlin.math.roundToInt
import kotlin.math.sin

private val TacticalChipShape = CutCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomEnd = 10.dp, bottomStart = 2.dp)
private val TacticalIconShape = CutCornerShape(topStart = 10.dp, topEnd = 3.dp, bottomEnd = 10.dp, bottomStart = 3.dp)
private val TacticalDotShape = CutCornerShape(2.dp)
private val TacticalBarShape = CutCornerShape(topStart = 2.dp, bottomEnd = 2.dp)

object AppIconBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(160)

    fun get(packageName: String): ImageBitmap? = synchronized(cache) {
        cache.get(packageName)
    }

    fun put(packageName: String, bitmap: ImageBitmap) = synchronized(cache) {
        cache.put(packageName, bitmap)
    }

    fun preloadPackages(context: Context, packageNames: Iterable<String>) {
        val pm = context.packageManager
        for (pkg in packageNames) {
            if (pkg.isBlank() || get(pkg) != null) continue
            runCatching {
                val drawable = pm.getApplicationIcon(pkg)
                val bmp = drawableToBitmap(drawable, 84).asImageBitmap()
                put(pkg, bmp)
            }
        }
    }
}

@Composable
fun LunMechaBackdrop(
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.26f)
    val crossColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val wingColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val step = 46.dp.toPx()
                val arm = 4.dp.toPx()

                val topCenter = Offset(w * 0.85f, h * 0.08f)
                val topRadius = (w * 0.78f).coerceAtLeast(1f)
                val topBrush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.15f),
                        secondaryColor.copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = topCenter,
                    radius = topRadius
                )

                val bottomCenter = Offset(w * 0.12f, h * 0.72f)
                val bottomRadius = (w * 0.65f).coerceAtLeast(1f)
                val bottomBrush = Brush.radialGradient(
                    colors = listOf(
                        secondaryColor.copy(alpha = 0.09f),
                        Color.Transparent
                    ),
                    center = bottomCenter,
                    radius = bottomRadius
                )

                val gridPath = Path()
                val crossPath = Path()

                var x = step
                var col = 1
                while (x < w) {
                    gridPath.moveTo(x, 0f)
                    gridPath.lineTo(x, h)
                    var y = step
                    var row = 1
                    while (y < h) {
                        if (col == 1) {
                            gridPath.moveTo(0f, y)
                            gridPath.lineTo(w, y)
                        }
                        if (col % 3 == 0 && row % 3 == 0) {
                            crossPath.moveTo(x - arm, y)
                            crossPath.lineTo(x + arm, y)
                            crossPath.moveTo(x, y - arm)
                            crossPath.lineTo(x, y + arm)
                        }
                        y += step
                        row++
                    }
                    x += step
                    col++
                }

                val wingPath = Path()
                val wingGap = 11.dp.toPx()
                val wingSpan = 110.dp.toPx()
                for (i in 0..2) {
                    val offset = i * wingGap
                    wingPath.moveTo(w - wingSpan + offset, 0f)
                    wingPath.lineTo(w, wingSpan - offset)
                }

                val gridStroke = Stroke(width = 1f)
                val crossStroke = Stroke(width = 1.5f)
                val wingStroke = Stroke(width = 2.dp.toPx())

                onDrawBehind {
                    drawCircle(
                        brush = topBrush,
                        radius = topRadius,
                        center = topCenter
                    )
                    drawCircle(
                        brush = bottomBrush,
                        radius = bottomRadius,
                        center = bottomCenter
                    )
                    drawPath(
                        path = gridPath,
                        color = gridLineColor,
                        style = gridStroke
                    )
                    drawPath(
                        path = crossPath,
                        color = crossColor,
                        style = crossStroke
                    )
                    drawPath(
                        path = wingPath,
                        color = wingColor,
                        style = wingStroke
                    )
                }
            }
    )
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
            .then(clickMod)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val cut = chamferDp.toPx()
                val microCut = 3.dp.toPx()

                val borderPath = Path().apply {
                    moveTo(cut, 0f)
                    lineTo(w - microCut, 0f)
                    lineTo(w, microCut)
                    lineTo(w, h - cut)
                    lineTo(w - cut, h)
                    lineTo(microCut, h)
                    lineTo(0f, h - microCut)
                    lineTo(0f, cut)
                    close()
                }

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

                val stripeStep = 7.dp.toPx()
                val stripeTop = 5.dp.toPx()
                val stripeBottom = 13.dp.toPx()
                val stripeBaseX = w - 28.dp.toPx()
                val stripePath = Path().apply {
                    for (i in 0..2) {
                        val sx = stripeBaseX + i * stripeStep
                        moveTo(sx, stripeTop)
                        lineTo(sx - stripeStep, stripeBottom)
                    }
                }

                val borderStroke = Stroke(width = 1.3.dp.toPx())
                val bracketStroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Square)
                val stripeStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                val railX = 2.dp.toPx()
                val railStart = Offset(railX, cut + 6.dp.toPx())
                val railEnd = Offset(railX, (h - 10.dp.toPx()).coerceAtLeast(cut + 7.dp.toPx()))
                val railWidth = 3.2.dp.toPx()

                onDrawWithContent {
                    drawContent()
                    drawPath(
                        path = borderPath,
                        color = effectiveBorder,
                        style = borderStroke
                    )
                    drawPath(
                        path = bracketPath,
                        color = bracketColor,
                        style = bracketStroke
                    )
                    drawPath(
                        path = stripePath,
                        color = stripeColor,
                        style = stripeStroke
                    )
                    if (active) {
                        drawLine(
                            color = accentColor,
                            start = railStart,
                            end = railEnd,
                            strokeWidth = railWidth,
                            cap = StrokeCap.Round
                        )
                    }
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
    val quantizedTarget = ((progress.coerceIn(0f, 1f) * 200f).roundToInt()) / 200f
    val animatedProgress by animateFloatAsState(
        targetValue = quantizedTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "arc_gauge_progress"
    )

    val secondaryColor = MaterialTheme.colorScheme.secondary
    val outlineColor = MaterialTheme.colorScheme.outline

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val minDim = this.size.minDimension
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    val outerTickRadius = minDim / 2f - 3.dp.toPx()
                    val totalTicks = 24
                    val startDeg = 140f
                    val sweepDeg = 260f

                    val tickStarts = Array(totalTicks + 1) { Offset.Zero }
                    val tickEnds = Array(totalTicks + 1) { Offset.Zero }
                    for (i in 0..totalTicks) {
                        val angleDeg = startDeg + (sweepDeg * i / totalTicks)
                        val rad = Math.toRadians(angleDeg.toDouble())
                        val isMajor = i % 6 == 0
                        val tickLen = if (isMajor) 7.dp.toPx() else 4.dp.toPx()
                        val r1 = outerTickRadius - tickLen
                        val r2 = outerTickRadius
                        val cosA = cos(rad).toFloat()
                        val sinA = sin(rad).toFloat()
                        tickStarts[i] = Offset(center.x + r1 * cosA, center.y + r1 * sinA)
                        tickEnds[i] = Offset(center.x + r2 * cosA, center.y + r2 * sinA)
                    }

                    val majorTickWidth = 2.2.dp.toPx()
                    val minorTickWidth = 1.3.dp.toPx()
                    val strokeWidth = minDim * 0.095f
                    val inset = strokeWidth / 2f + 12.dp.toPx()
                    val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
                    val topLeft = Offset(inset, inset)
                    val arcStroke = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    val arcBrush = Brush.sweepGradient(colors = listOf(secondaryColor, accentColor, accentColor))
                    val innerRadius = (arcSize.minDimension / 2f) - strokeWidth * 0.85f
                    val innerDashStroke = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                    )
                    val inactiveTickColor = outlineColor.copy(alpha = 0.45f)
                    val innerCircleColor = secondaryColor.copy(alpha = 0.25f)

                    onDrawBehind {
                        val activeTicks = (totalTicks * animatedProgress).toInt()
                        for (i in 0..totalTicks) {
                            val isMajor = i % 6 == 0
                            drawLine(
                                color = if (i <= activeTicks) accentColor else inactiveTickColor,
                                start = tickStarts[i],
                                end = tickEnds[i],
                                strokeWidth = if (isMajor) majorTickWidth else minorTickWidth,
                                cap = StrokeCap.Square
                            )
                        }

                        drawArc(
                            color = trackColor,
                            startAngle = startDeg,
                            sweepAngle = sweepDeg,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = arcStroke
                        )

                        drawArc(
                            brush = arcBrush,
                            startAngle = startDeg,
                            sweepAngle = sweepDeg * animatedProgress,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = arcStroke
                        )

                        drawCircle(
                            color = innerCircleColor,
                            radius = innerRadius,
                            center = center,
                            style = innerDashStroke
                        )
                    }
                }
        )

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
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
    val lineStroke = remember { Stroke(width = 4.5f, cap = StrokeCap.Square, join = StrokeJoin.Miter) }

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
                pathEffect = dashEffect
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
            style = lineStroke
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
            style = lineStroke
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

    Surface(
        modifier = modifier.border(1.2.dp, fg.copy(alpha = 0.65f), TacticalChipShape),
        color = bg.copy(alpha = 0.85f),
        shape = TacticalChipShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(TacticalDotShape)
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
    var bitmap by remember(packageName) {
        mutableStateOf(AppIconBitmapCache.get(packageName))
    }

    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(packageName)
                    drawableToBitmap(drawable, 84).asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                AppIconBitmapCache.put(packageName, loaded)
                bitmap = loaded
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
                .clip(TacticalIconShape)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), TacticalIconShape)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(TacticalIconShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), TacticalIconShape),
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
                .clip(TacticalBarShape)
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
        Spacer(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .drawWithCache {
                    val midY = size.height / 2f
                    val lineStart = Offset(4f, midY)
                    val lineEnd = Offset((size.width - 8f).coerceAtLeast(4f), midY)
                    val dotCenter = Offset((size.width - 6f).coerceAtLeast(4f), midY)
                    val dotRadius = 2.5.dp.toPx()
                    val strokeW = 1.dp.toPx()
                    val dotColor = primary.copy(alpha = 0.7f)

                    onDrawBehind {
                        if (size.width > 16f) {
                            drawLine(
                                color = outline,
                                start = lineStart,
                                end = lineEnd,
                                strokeWidth = strokeW
                            )
                            drawCircle(
                                color = dotColor,
                                radius = dotRadius,
                                center = dotCenter
                            )
                        }
                    }
                }
        )
        if (trailing != null) {
            trailing()
        }
    }
}
