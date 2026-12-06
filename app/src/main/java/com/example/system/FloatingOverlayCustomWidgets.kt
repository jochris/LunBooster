package com.example.system

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.LinearLayout
import com.example.data.model.CrosshairStyle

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
        color = Color.rgb(22, 27, 42)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = Color.argb(165, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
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
        val cut = 8.5f * density
        val micro = 2.5f * density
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

internal class TacticalEdgeBladeView(
    context: Context,
    private val accentColor: Int,
    private val isLeft: Boolean,
    private val widthPx: Int,
    private val heightPx: Int
) : View(context) {

    private val bodyPath = Path()
    private val corePath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(235, 11, 14, 22)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.resources.displayMetrics.density * 1.5f
        color = accentColor
    }
    private val glowBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
        strokeWidth = context.resources.displayMetrics.density * 2.6f
        color = Color.rgb(0, 229, 255)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(widthPx, heightPx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val cut = wf * 0.72f
        bodyPath.reset()
        if (isLeft) {
            bodyPath.moveTo(0f, 0f)
            bodyPath.lineTo(wf, cut)
            bodyPath.lineTo(wf, hf - cut)
            bodyPath.lineTo(0f, hf)
            bodyPath.close()
        } else {
            bodyPath.moveTo(wf, 0f)
            bodyPath.lineTo(0f, cut)
            bodyPath.lineTo(0f, hf - cut)
            bodyPath.lineTo(wf, hf)
            bodyPath.close()
        }

        corePath.reset()
        val cx = wf * 0.5f
        corePath.moveTo(cx, hf * 0.24f)
        corePath.lineTo(cx, hf * 0.76f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPath(bodyPath, fillPaint)
        canvas.drawPath(bodyPath, borderPaint)
        canvas.drawPath(corePath, glowBarPaint)
    }
}

internal class TacticalTopConsoleLayout(
    context: Context,
    private val accentColor: Int,
    private val secondaryColor: Int,
    private val cutPx: Float
) : LinearLayout(context) {

    private val hullPath = Path()
    private val bracketPath = Path()
    private val gridPath = Path()
    private val topGlowRect = RectF()
    private val density = context.resources.displayMetrics.density

    private val hullFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val topGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Color.argb(18, 160, 180, 225)
    }
    private val hullStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * density
        color = Color.argb(155, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
    }
    private val topAccentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        strokeCap = Paint.Cap.SQUARE
        color = accentColor
    }
    private val wingHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        strokeCap = Paint.Cap.SQUARE
        color = secondaryColor
    }

    init {
        setWillNotDraw(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val topCut = cutPx * 0.65f
        val bottomCut = cutPx
        val microCut = 3.5f * density

        hullFillPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            hf,
            intArrayOf(
                Color.argb(250, 10, 13, 20),
                Color.argb(248, 15, 19, 30)
            ),
            null,
            Shader.TileMode.CLAMP
        )

        topGlowRect.set(0f, 0f, wf, hf * 0.36f)
        topGlowPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            hf * 0.36f,
            intArrayOf(
                Color.argb(38, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                Color.TRANSPARENT
            ),
            null,
            Shader.TileMode.CLAMP
        )

        hullPath.reset()
        hullPath.moveTo(topCut, 0f)
        hullPath.lineTo(wf - microCut, 0f)
        hullPath.lineTo(wf, microCut)
        hullPath.lineTo(wf, hf - bottomCut)
        hullPath.lineTo(wf - bottomCut, hf)
        hullPath.lineTo(microCut, hf)
        hullPath.lineTo(0f, hf - microCut)
        hullPath.lineTo(0f, topCut)
        hullPath.close()

        gridPath.reset()
        val step = 28f * density
        var gx = step
        while (gx < wf) {
            gridPath.moveTo(gx, 0f)
            gridPath.lineTo(gx, hf)
            gx += step
        }
        var gy = step
        while (gy < hf) {
            gridPath.moveTo(0f, gy)
            gridPath.lineTo(wf, gy)
            gy += step
        }

        val wingArm = 22f * density
        bracketPath.reset()
        bracketPath.moveTo(0f, topCut + wingArm)
        bracketPath.lineTo(0f, topCut)
        bracketPath.lineTo(topCut, 0f)
        bracketPath.lineTo(topCut + wingArm, 0f)

        bracketPath.moveTo(wf, hf - bottomCut - wingArm)
        bracketPath.lineTo(wf, hf - bottomCut)
        bracketPath.lineTo(wf - bottomCut, hf)
        bracketPath.lineTo(wf - bottomCut - wingArm, hf)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(hullPath, hullFillPaint)
        canvas.save()
        canvas.clipPath(hullPath)
        canvas.drawRect(topGlowRect, topGlowPaint)
        canvas.drawPath(gridPath, gridPaint)
        canvas.restore()
        canvas.drawPath(hullPath, hullStrokePaint)
        val topCut = cutPx * 0.65f
        canvas.drawLine(topCut + 26f * density, 1.2f * density, width * 0.46f, 1.2f * density, topAccentBarPaint)
        canvas.drawPath(bracketPath, wingHighlightPaint)
        super.onDraw(canvas)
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
