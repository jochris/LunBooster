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
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.data.model.CrosshairStyle
import com.example.data.model.ThemePalette

internal object OverlayThemeHelper {

    fun paletteColors(palette: ThemePalette): Pair<Int, Int> = when (palette) {
        ThemePalette.CRIMSON_MECHA -> Color.rgb(255, 46, 85) to Color.rgb(255, 224, 232)
        ThemePalette.LAVENDER_MINT -> Color.rgb(124, 106, 230) to Color.rgb(234, 230, 255)
        ThemePalette.SAKURA_PEACH -> Color.rgb(225, 107, 146) to Color.rgb(255, 232, 239)
        ThemePalette.SKY_CREAM -> Color.rgb(92, 152, 224) to Color.rgb(227, 241, 255)
        ThemePalette.SAGE_SAND -> Color.rgb(94, 168, 125) to Color.rgb(225, 245, 233)
    }

    fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    fun createToolToggleTile(
        context: Context,
        label: String,
        iconRes: Int,
        active: Boolean,
        activeColor: Int,
        accentColor: Int,
        marginStartDp: Int,
        uiTypeface: Typeface,
        onClick: () -> Unit
    ): LinearLayout {
        val bgColor = if (active) {
            Color.argb(38, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor))
        } else {
            Color.argb(24, 255, 255, 255)
        }
        val strokeColor = if (active) {
            Color.argb(190, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor))
        } else {
            Color.argb(48, 255, 255, 255)
        }
        val contentColor = if (active) activeColor else Color.rgb(225, 230, 242)

        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 9), dp(context, 7), dp(context, 9), dp(context, 7))
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(context, 10).toFloat()
                setStroke(dp(context, 1), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 36), 1f).apply {
                marginStart = dp(context, marginStartDp)
            }

            val icon = ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(if (active) activeColor else accentColor)
                layoutParams = LinearLayout.LayoutParams(dp(context, 14), dp(context, 14)).apply {
                    marginEnd = dp(context, 6)
                }
            }
            val text = TextView(context).apply {
                text = label
                setTextColor(contentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = uiTypeface
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val statusDot = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(context, 6), dp(context, 6)).apply {
                    marginStart = dp(context, 4)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (active) activeColor else Color.argb(65, 255, 255, 255))
                }
            }

            addView(icon)
            addView(text)
            addView(statusDot)
            setOnClickListener { onClick() }
        }
    }

    fun createIconActionButton(
        context: Context,
        label: String,
        iconRes: Int,
        textColor: Int,
        iconTint: Int,
        bgColor: Int,
        strokeColor: Int?,
        heightDp: Int,
        weight: Float,
        marginStartDp: Int,
        uiTypeface: Typeface,
        textSizeSp: Float = 11.5f,
        iconSizeDp: Int = 14,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 10), 0, dp(context, 10), 0)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(context, 10).toFloat()
                if (strokeColor != null) {
                    setStroke(dp(context, 1), strokeColor)
                }
            }
            if (weight > 0f) {
                layoutParams = LinearLayout.LayoutParams(0, dp(context, heightDp), weight).apply {
                    marginStart = dp(context, marginStartDp)
                }
            }
            val icon = ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(iconTint)
                layoutParams = LinearLayout.LayoutParams(dp(context, iconSizeDp), dp(context, iconSizeDp)).apply {
                    marginEnd = dp(context, 6)
                }
            }
            val text = TextView(context).apply {
                text = label
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
                typeface = uiTypeface
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            addView(icon)
            addView(text)
            setOnClickListener { onClick() }
        }
    }

    fun createMetricBox(
        context: Context,
        label: String,
        valueColor: Int,
        includeMarginEnd: Boolean,
        techTypeface: Typeface
    ): Pair<LinearLayout, TextView> {
        val topBar = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 24), dp(context, 2)).apply {
                bottomMargin = dp(context, 4)
            }
            background = GradientDrawable().apply {
                setColor(valueColor)
                cornerRadius = dp(context, 1).toFloat()
            }
        }
        val valueTv = TextView(context).apply {
            text = "--"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = techTypeface
            maxLines = 1
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 1) }
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 6), dp(context, 7), dp(context, 6), dp(context, 8))
            background = GradientDrawable().apply {
                setColor(Color.argb(28, 255, 255, 255))
                cornerRadius = dp(context, 10).toFloat()
                setStroke(
                    dp(context, 1),
                    Color.argb(58, Color.red(valueColor), Color.green(valueColor), Color.blue(valueColor))
                )
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = if (includeMarginEnd) dp(context, 6) else 0
            }
            addView(topBar)
            addView(TextView(context).apply {
                text = label
                setTextColor(valueColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                typeface = techTypeface
                letterSpacing = 0.05f
                maxLines = 1
                gravity = Gravity.CENTER
            })
            addView(valueTv)
        }
        return box to valueTv
    }

    fun makeTacticalIconButton(
        context: Context,
        text: String,
        accentColor: Int,
        displayTypeface: Typeface,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        this.text = text
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = displayTypeface
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            setColor(Color.argb(45, 255, 255, 255))
            cornerRadius = dp(context, 9).toFloat()
            setStroke(
                dp(context, 1),
                Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            )
        }
        layoutParams = LinearLayout.LayoutParams(dp(context, 34), dp(context, 32))
        setOnClickListener { onClick() }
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
        color = Color.argb(228, 12, 15, 23)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.resources.displayMetrics.density * 1.5f
        color = accentColor
    }
    private val glowBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = context.resources.displayMetrics.density * 2.8f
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
    private val topGlowRect = RectF()
    private val density = context.resources.displayMetrics.density

    private val hullFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val topGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val hullStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = Color.argb(135, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
    }
    private val wingHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        strokeCap = Paint.Cap.ROUND
        color = secondaryColor
    }

    init {
        setWillNotDraw(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val topCut = cutPx * 0.45f
        val bottomCut = cutPx

        hullFillPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            hf,
            intArrayOf(
                Color.argb(248, 13, 16, 25),
                Color.argb(246, 18, 22, 34)
            ),
            null,
            Shader.TileMode.CLAMP
        )

        topGlowRect.set(0f, 0f, wf, hf * 0.42f)
        topGlowPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            hf * 0.42f,
            intArrayOf(
                Color.argb(42, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                Color.TRANSPARENT
            ),
            null,
            Shader.TileMode.CLAMP
        )

        hullPath.reset()
        hullPath.moveTo(topCut, 0f)
        hullPath.lineTo(wf - topCut, 0f)
        hullPath.lineTo(wf, topCut)
        hullPath.lineTo(wf, hf - bottomCut)
        hullPath.lineTo(wf - bottomCut, hf)
        hullPath.lineTo(bottomCut, hf)
        hullPath.lineTo(0f, hf - bottomCut)
        hullPath.lineTo(0f, topCut)
        hullPath.close()

        val wingArm = 24f * density
        bracketPath.reset()
        bracketPath.moveTo(0f, hf - bottomCut - wingArm)
        bracketPath.lineTo(0f, hf - bottomCut)
        bracketPath.lineTo(bottomCut, hf)
        bracketPath.lineTo(bottomCut + wingArm, hf)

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
        canvas.restore()
        canvas.drawPath(hullPath, hullStrokePaint)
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
