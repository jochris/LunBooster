package com.example.system

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import com.example.data.model.CrosshairStyle

/**
 * Custom ROG Game Genie Winged Cockpit Container that draws:
 * 1. The raised top-center trapezoidal X-MODE crown tab with an upward chevron (^).
 * 2. Angled 45-degree armor shoulders with a glowing double-layer crimson/accent outer rim.
 * 3. A central trapezoidal cockpit frame enclosing the GAME GENIE core.
 * 4. Subtle bottom-left "CPU" and bottom-right "GPU" tactical corner callouts.
 */
internal class RogGameGenieCockpitLayout(
    context: Context,
    private var accentColor: Int
) : LinearLayout(context) {

    private val density = context.resources.displayMetrics.density
    private val hullPath = Path()
    private val innerRimPath = Path()
    private val crownFillPath = Path()
    private val chevronPath = Path()
    private val centerTrapezoidPath = Path()

    private val hullFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val crownFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val outerArmorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeJoin = Paint.Join.MITER
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.0f * density
    }
    private val centerTrapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.15f * density
    }
    private val chevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }
    private val cornerTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = 9.5f * density
    }

    init {
        setWillNotDraw(false)
        updatePaintColors(accentColor)
    }

    fun setAccentColor(newColor: Int) {
        accentColor = newColor
        updatePaintColors(newColor)
        requestRebuildPaths(width, height)
        invalidate()
    }

    private fun updatePaintColors(color: Int) {
        outerArmorPaint.color = color
        innerRimPaint.color = Color.argb(110, Color.red(color), Color.green(color), Color.blue(color))
        centerTrapPaint.color = Color.argb(125, Color.red(color), Color.green(color), Color.blue(color))
        cornerTagPaint.color = Color.argb(145, Color.red(color), Color.green(color), Color.blue(color))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        requestRebuildPaths(w, h)
    }

    private fun requestRebuildPaths(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val wf = w.toFloat()
        val hf = h.toFloat()
        val pad = 2.5f * density

        val crownTopY = pad
        val shoulderY = 22f * density
        val crownHalfTopW = (wf * 0.16f).coerceIn(48f * density, 92f * density)
        val crownHalfBaseW = crownHalfTopW + 18f * density
        val cx = wf * 0.5f

        val sideCut = (26f * density).coerceAtMost(wf * 0.08f)
        val bottomCut = (18f * density).coerceAtMost(hf * 0.10f)

        hullFillPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            hf,
            intArrayOf(
                Color.argb(246, 14, 15, 22),
                Color.argb(248, 8, 9, 14),
                Color.argb(250, 12, 13, 19)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        crownFillPaint.shader = LinearGradient(
            cx,
            crownTopY,
            cx,
            shoulderY + 26f * density,
            intArrayOf(
                Color.argb(225, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                Color.argb(45, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )

        // Outer Winged Cockpit Hull Path
        hullPath.reset()
        hullPath.moveTo(pad + sideCut, shoulderY)
        hullPath.lineTo(cx - crownHalfBaseW, shoulderY)
        hullPath.lineTo(cx - crownHalfTopW, crownTopY)
        hullPath.lineTo(cx + crownHalfTopW, crownTopY)
        hullPath.lineTo(cx + crownHalfBaseW, shoulderY)
        hullPath.lineTo(wf - pad - sideCut, shoulderY)
        hullPath.lineTo(wf - pad, shoulderY + sideCut)
        hullPath.lineTo(wf - pad, hf - pad - bottomCut)
        hullPath.lineTo(wf - pad - bottomCut, hf - pad)
        hullPath.lineTo(pad + bottomCut, hf - pad)
        hullPath.lineTo(pad, hf - pad - bottomCut)
        hullPath.lineTo(pad, shoulderY + sideCut)
        hullPath.close()

        // Crown glowing header trapezoid
        crownFillPath.reset()
        crownFillPath.moveTo(cx - crownHalfBaseW - 14f * density, shoulderY + 22f * density)
        crownFillPath.lineTo(cx - crownHalfBaseW, shoulderY)
        crownFillPath.lineTo(cx - crownHalfTopW, crownTopY)
        crownFillPath.lineTo(cx + crownHalfTopW, crownTopY)
        crownFillPath.lineTo(cx + crownHalfBaseW, shoulderY)
        crownFillPath.lineTo(cx + crownHalfBaseW + 14f * density, shoulderY + 22f * density)
        crownFillPath.close()

        // Upward chevron (^) inside top crown tab
        chevronPath.reset()
        val chevY = crownTopY + 11f * density
        val chevW = 6.5f * density
        val chevH = 4.0f * density
        chevronPath.moveTo(cx - chevW, chevY)
        chevronPath.lineTo(cx, chevY - chevH)
        chevronPath.lineTo(cx + chevW, chevY)

        // Inner cockpit trapezoid lines (framing the center Game Genie section)
        centerTrapezoidPath.reset()
        val trapTopW = (wf * 0.24f).coerceIn(72f * density, 145f * density)
        val trapBotW = (wf * 0.30f).coerceIn(92f * density, 185f * density)
        val trapTopY = shoulderY + 24f * density
        val trapBotY = (hf - 14f * density).coerceAtLeast(trapTopY + 40f * density)
        centerTrapezoidPath.moveTo(cx - trapTopW, trapTopY)
        centerTrapezoidPath.lineTo(cx + trapTopW, trapTopY)
        centerTrapezoidPath.lineTo(cx + trapBotW, trapBotY)
        centerTrapezoidPath.lineTo(cx - trapBotW, trapBotY)
        centerTrapezoidPath.close()

        // Inner parallel rim path
        val inPad = 6.5f * density
        innerRimPath.reset()
        innerRimPath.moveTo(inPad + sideCut, shoulderY + 4f * density)
        innerRimPath.lineTo(wf - inPad - sideCut, shoulderY + 4f * density)
        innerRimPath.lineTo(wf - inPad, shoulderY + sideCut + 4f * density)
        innerRimPath.lineTo(wf - inPad, hf - inPad - bottomCut)
        innerRimPath.lineTo(wf - inPad - bottomCut, hf - inPad)
        innerRimPath.lineTo(inPad + bottomCut, hf - inPad)
        innerRimPath.lineTo(inPad, hf - inPad - bottomCut)
        innerRimPath.lineTo(inPad, shoulderY + sideCut + 4f * density)
        innerRimPath.close()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawPath(hullPath, hullFillPaint)
        canvas.save()
        canvas.clipPath(hullPath)
        canvas.drawPath(crownFillPath, crownFillPaint)
        canvas.drawPath(innerRimPath, innerRimPaint)
        canvas.drawPath(centerTrapezoidPath, centerTrapPaint)

        // Subtle "CPU" and "GPU" tactical corner callouts like the ROG Game Genie HUD
        val cornerY = h - 10f * density
        canvas.drawText("CPU", 16f * density, cornerY, cornerTagPaint)
        val gpuWidth = cornerTagPaint.measureText("GPU")
        canvas.drawText("GPU", w - 16f * density - gpuWidth, cornerY, cornerTagPaint)
        canvas.restore()

        canvas.drawPath(hullPath, outerArmorPaint)
        canvas.drawPath(chevronPath, chevronPaint)
        super.onDraw(canvas)
    }
}

/**
 * Circular + octagonal tactical icon node used for the ROG Game Genie tool buttons
 * ("Refresh rate", "Real-time info", "Speed up", "Record", "No alerts", "PiP Mode", etc.).
 */
internal class RogCircularNodeBadgeView(
    context: Context,
    private val iconRes: Int,
    private var active: Boolean,
    private var accentColor: Int,
    private val sizePx: Int
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val iconDrawable: Drawable? =
        androidx.core.content.ContextCompat.getDrawable(context, iconRes)?.mutate()

    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val indicatorDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        applyState(active, accentColor)
    }

    fun applyState(isActive: Boolean, newAccentColor: Int = accentColor) {
        active = isActive
        accentColor = newAccentColor
        if (active) {
            fillPaint.color = Color.argb(
                215,
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor)
            )
            outerRingPaint.strokeWidth = 1.8f * density
            outerRingPaint.color = Color.WHITE
            tickPaint.color = accentColor
            indicatorDotPaint.color = accentColor
            iconDrawable?.setTint(Color.WHITE)
        } else {
            fillPaint.color = Color.argb(215, 20, 24, 34)
            outerRingPaint.strokeWidth = 1.2f * density
            outerRingPaint.color = Color.argb(85, 200, 212, 236)
            tickPaint.color = Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            indicatorDotPaint.color = Color.TRANSPARENT
            iconDrawable?.setTint(Color.argb(225, 215, 224, 242))
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val radius = (minOf(width, height) * 0.5f) - 2.5f * density

        // Main circular node fill & ring
        canvas.drawCircle(cx, cy, radius, fillPaint)
        canvas.drawCircle(cx, cy, radius, outerRingPaint)

        // Small ROG HUD corner ticks outside the circle when active
        if (active) {
            val outerR = radius + 2.0f * density
            canvas.drawCircle(cx + radius * 0.72f, cy - radius * 0.72f, 2.4f * density, indicatorDotPaint)
            canvas.drawLine(cx - outerR, cy, cx - radius + 1.5f * density, cy, tickPaint)
            canvas.drawLine(cx + radius - 1.5f * density, cy, cx + outerR, cy, tickPaint)
        }

        iconDrawable?.let { d ->
            val iconHalf = (sizePx * 0.25f).toInt()
            val icx = cx.toInt()
            val icy = cy.toInt()
            d.setBounds(icx - iconHalf, icy - iconHalf, icx + iconHalf, icy + iconHalf)
            d.draw(canvas)
        }
    }
}

/**
 * Thin 3dp tactical progress bar for CPU, RAM, and TEMP in Zone 2 (Live Telemetry Ribbon).
 */
internal class TacticalThinProgressBarView(
    context: Context,
    progressColor: Int,
    trackColor: Int = Color.argb(48, 255, 255, 255)
) : View(context) {

    private var progressFraction: Float = 0f
    private val rect = RectF()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = trackColor
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = progressColor
    }

    fun setProgress(fraction: Float, newColor: Int? = null) {
        progressFraction = fraction.coerceIn(0f, 1f)
        if (newColor != null) {
            fillPaint.color = newColor
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h * 0.5f

        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, trackPaint)

        val fillW = (w * progressFraction).coerceIn(0f, w)
        if (fillW > 0.5f) {
            rect.set(0f, 0f, fillW, h)
            canvas.drawRoundRect(rect, r, r, fillPaint)
        }
    }
}

/**
 * Adaptive ScrollView that enforces a maximum height (`screenHeight * 0.88` in landscape/portrait)
 * so the ROG Game Genie panel never overflows or gets clipped on compact screens.
 */
internal class MaxHeightScrollView(
    context: Context,
    private var maxHeightPx: Int
) : ScrollView(context) {

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cappedHeightSpec = if (maxHeightPx > 0) {
            MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        } else {
            heightMeasureSpec
        }
        super.onMeasure(widthMeasureSpec, cappedHeightSpec)
    }
}

/**
 * Super-slim ROG Game Genie Edge Handle (`5dp x 58dp` visible glowing capsule/trapezoid blade,
 * with a `16dp` transparent hit area flush against the screen edge for effortless taps and swipes).
 */
internal class TacticalEdgeBladeView(
    context: Context,
    private val accentColor: Int,
    private val isLeft: Boolean,
    private val touchWidthPx: Int,
    private val bladeWidthPx: Int,
    private val heightPx: Int
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val bodyPath = Path()
    private val innerCorePath = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(
            192,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.1f
        color = Color.argb(
            235,
            minOf(255, Color.red(accentColor) + 45),
            minOf(255, Color.green(accentColor) + 45),
            minOf(255, Color.blue(accentColor) + 45)
        )
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = density * 1.3f
        color = Color.argb(215, 255, 255, 255)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(touchWidthPx, heightPx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val bw = bladeWidthPx.toFloat().coerceAtMost(wf)
        val slant = bw * 0.85f

        bodyPath.reset()
        innerCorePath.reset()

        if (isLeft) {
            bodyPath.moveTo(0f, 0f)
            bodyPath.lineTo(bw, slant)
            bodyPath.lineTo(bw, hf - slant)
            bodyPath.lineTo(0f, hf)
            bodyPath.close()

            val cx = bw * 0.45f
            innerCorePath.moveTo(cx, hf * 0.28f)
            innerCorePath.lineTo(cx, hf * 0.72f)
        } else {
            bodyPath.moveTo(wf, 0f)
            bodyPath.lineTo(wf - bw, slant)
            bodyPath.lineTo(wf - bw, hf - slant)
            bodyPath.lineTo(wf, hf)
            bodyPath.close()

            val cx = wf - bw * 0.45f
            innerCorePath.moveTo(cx, hf * 0.28f)
            innerCorePath.lineTo(cx, hf * 0.72f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPath(bodyPath, fillPaint)
        canvas.drawPath(bodyPath, borderPaint)
        canvas.drawPath(innerCorePath, corePaint)
    }
}

internal class CrosshairOverlayView(
    context: Context,
    private var style: CrosshairStyle,
    private var colorArgb: Int
) : View(context) {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(180, 0, 0, 0)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun updateSpec(newStyle: CrosshairStyle, newColorArgb: Int) {
        style = newStyle
        colorArgb = newColorArgb
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = (width.coerceAtMost(height) / 2f) * 0.78f
        val density = resources.displayMetrics.density

        strokePaint.color = colorArgb
        strokePaint.strokeWidth = 2f * density
        outlinePaint.strokeWidth = 3.6f * density
        fillPaint.color = colorArgb

        when (style) {
            CrosshairStyle.CROSS_DOT -> {
                val gap = 4f * density
                canvas.drawLine(cx - r, cy, cx - gap, cy, outlinePaint)
                canvas.drawLine(cx + gap, cy, cx + r, cy, outlinePaint)
                canvas.drawLine(cx, cy - r, cx, cy - gap, outlinePaint)
                canvas.drawLine(cx, cy + gap, cx, cy + r, outlinePaint)

                canvas.drawLine(cx - r, cy, cx - gap, cy, strokePaint)
                canvas.drawLine(cx + gap, cy, cx + r, cy, strokePaint)
                canvas.drawLine(cx, cy - r, cx, cy - gap, strokePaint)
                canvas.drawLine(cx, cy + gap, cx, cy + r, strokePaint)
                canvas.drawCircle(cx, cy, 1.8f * density, fillPaint)
            }
            CrosshairStyle.CIRCLE_DOT -> {
                canvas.drawCircle(cx, cy, r * 0.72f, outlinePaint)
                canvas.drawCircle(cx, cy, r * 0.72f, strokePaint)
                canvas.drawCircle(cx, cy, 2.2f * density, fillPaint)
            }
            CrosshairStyle.CHEVRON -> {
                val arm = r * 0.65f
                canvas.drawLine(cx - arm, cy + arm * 0.55f, cx, cy - arm * 0.35f, outlinePaint)
                canvas.drawLine(cx, cy - arm * 0.35f, cx + arm, cy + arm * 0.55f, outlinePaint)
                canvas.drawLine(cx - arm, cy + arm * 0.55f, cx, cy - arm * 0.35f, strokePaint)
                canvas.drawLine(cx, cy - arm * 0.35f, cx + arm, cy + arm * 0.55f, strokePaint)
                canvas.drawCircle(cx, cy + arm * 0.65f, 1.8f * density, fillPaint)
            }
            CrosshairStyle.DOT_ONLY -> {
                canvas.drawCircle(cx, cy, 3.2f * density, outlinePaint)
                canvas.drawCircle(cx, cy, 2.8f * density, fillPaint)
            }
        }
    }
}
