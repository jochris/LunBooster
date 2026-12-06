package com.example.system

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ScrollView
import com.example.data.model.CrosshairStyle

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
 * Adaptive ScrollView that enforces a maximum height (`screenHeight * 0.86` in landscape/portrait)
 * so the ROG Game Genie panel never overflows or gets clipped on compact landscape screens.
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

    // Glowing semi-transparent accent fill (alpha 0.75f ≈ 192)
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

internal class TacticalGameIconView(
    context: Context,
    private val gameIconDrawable: Drawable?,
    private val fallbackIconRes: Int,
    private val accentColor: Int,
    private val sizePx: Int
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val clipPath = Path()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(19, 23, 34)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
        color = Color.argb(180, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
    }
    private val fallbackDrawable: Drawable? =
        androidx.core.content.ContextCompat.getDrawable(context, fallbackIconRes)?.mutate()?.apply {
            setTint(accentColor)
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val cut = 6.5f * density
        val micro = 2.0f * density
        val inset = borderPaint.strokeWidth * 0.5f

        clipPath.reset()
        clipPath.moveTo(inset + cut, inset)
        clipPath.lineTo(wf - inset - micro, inset)
        clipPath.lineTo(wf - inset, inset + micro)
        clipPath.lineTo(wf - inset, hf - inset - cut)
        clipPath.lineTo(wf - inset - cut, hf - inset)
        clipPath.lineTo(inset + micro, hf - inset)
        clipPath.lineTo(inset, hf - inset - micro)
        clipPath.lineTo(inset, inset + cut)
        clipPath.close()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawPath(clipPath, bgPaint)
        if (gameIconDrawable != null) {
            gameIconDrawable.setBounds(0, 0, width, height)
            gameIconDrawable.draw(canvas)
        } else if (fallbackDrawable != null) {
            val pad = (width * 0.22f).toInt()
            fallbackDrawable.setBounds(pad, pad, width - pad, height - pad)
            fallbackDrawable.draw(canvas)
        }
        canvas.restore()
        canvas.drawPath(clipPath, borderPaint)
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
