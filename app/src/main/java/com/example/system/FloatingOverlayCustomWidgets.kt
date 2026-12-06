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
 * Clean tactical chamfered HUD container for the LunBooster floating panel.
 */
internal class RogGameGenieCockpitLayout(
    context: Context,
    private var accentColor: Int
) : LinearLayout(context) {

    private val density = context.resources.displayMetrics.density
    private val hullPath = Path()
    private val innerRimPath = Path()

    private val hullFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val topGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val outerArmorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeJoin = Paint.Join.MITER
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.8f * density
    }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * density
        strokeCap = Paint.Cap.SQUARE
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
        outerArmorPaint.color = Color.argb(185, Color.red(color), Color.green(color), Color.blue(color))
        innerRimPaint.color = Color.argb(38, 255, 255, 255)
        bracketPaint.color = color
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        requestRebuildPaths(w, h)
    }

    private fun buildChamferPath(target: Path, left: Float, top: Float, right: Float, bottom: Float, topCut: Float, bottomCut: Float) {
        target.reset()
        target.moveTo(left + topCut, top)
        target.lineTo(right - topCut, top)
        target.lineTo(right, top + topCut)
        target.lineTo(right, bottom - bottomCut)
        target.lineTo(right - bottomCut, bottom)
        target.lineTo(left + bottomCut, bottom)
        target.lineTo(left, bottom - bottomCut)
        target.lineTo(left, top + topCut)
        target.close()
    }

    private fun requestRebuildPaths(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val wf = w.toFloat()
        val hf = h.toFloat()
        val pad = 1.5f * density
        val topCut = 15f * density
        val bottomCut = 5f * density

        hullFillPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            hf,
            intArrayOf(
                Color.argb(244, 14, 16, 24),
                Color.argb(250, 8, 9, 14)
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )

        topGlowPaint.shader = LinearGradient(
            wf * 0.16f,
            0f,
            wf * 0.84f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(215, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )

        buildChamferPath(hullPath, pad, pad, wf - pad, hf - pad, topCut, bottomCut)
        val inPad = 4.5f * density
        buildChamferPath(innerRimPath, inPad, inPad, wf - inPad, hf - inPad, topCut - 2f * density, bottomCut - 1f * density)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawPath(hullPath, hullFillPaint)
        canvas.save()
        canvas.clipPath(hullPath)
        canvas.drawRect(w * 0.14f, 0f, w * 0.86f, 2.5f * density, topGlowPaint)
        canvas.drawPath(innerRimPath, innerRimPaint)
        canvas.restore()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) {
            super.dispatchDraw(canvas)
            return
        }

        // Clip all children (including scrolled footer/icons) strictly inside the chamfered hull
        canvas.save()
        canvas.clipPath(hullPath)
        super.dispatchDraw(canvas)
        canvas.restore()

        // Draw outer border & shoulder accents on top so scrolling content stays cleanly framed
        canvas.drawPath(hullPath, outerArmorPaint)
        val bLen = 12f * density
        val pad = 1.5f * density
        val topCut = 15f * density
        canvas.drawLine(pad + topCut, pad, pad + topCut + bLen, pad, bracketPaint)
        canvas.drawLine(w - pad - topCut - bLen, pad, w - pad - topCut, pad, bracketPaint)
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
