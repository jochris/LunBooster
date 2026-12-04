package com.example.system

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.data.model.CrosshairStyle
import com.example.data.model.ThemePalette

/**
 * Custom Drawable that renders the signature LunBooster Mecha Tactical Box (`LunTacticalCard`)
 * with diagonal chamfered corners (topStart & bottomEnd), corner L-brackets, optional left
 * vertical accent rail, and optional top-right technical slashes.
 */
internal class TacticalChamferBoxDrawable(
    context: Context,
    private val fillColor: Int,
    private val endFillColor: Int? = null,
    private val strokeColor: Int,
    private val bracketColor: Int = strokeColor,
    cutDp: Float = 9f,
    private val showBrackets: Boolean = true,
    private val showLeftRail: Boolean = false,
    private val showTechStripes: Boolean = false,
    strokeWidthDp: Float = 1.15f
) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val cutPx = cutDp * density
    private val microCutPx = 2.2f * density

    private val hullPath = Path()
    private val bracketPath = Path()
    private val stripePath = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthDp * density
        color = strokeColor
    }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.1f * density
        strokeCap = Paint.Cap.SQUARE
        color = bracketColor
    }
    private val railPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeCap = Paint.Cap.SQUARE
        color = bracketColor
    }
    private val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(
            (Color.alpha(bracketColor) * 0.45f).toInt().coerceIn(30, 140),
            Color.red(bracketColor),
            Color.green(bracketColor),
            Color.blue(bracketColor)
        )
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return

        val inset = strokePaint.strokeWidth * 0.5f
        val cut = cutPx.coerceAtMost(minOf(w, h) * 0.36f)
        val micro = microCutPx.coerceAtMost(minOf(w, h) * 0.15f)

        if (endFillColor != null) {
            fillPaint.shader = LinearGradient(
                0f,
                0f,
                w,
                h,
                fillColor,
                endFillColor,
                Shader.TileMode.CLAMP
            )
        } else {
            fillPaint.shader = null
            fillPaint.color = fillColor
        }

        hullPath.reset()
        hullPath.moveTo(inset + cut, inset)
        hullPath.lineTo(w - inset - micro, inset)
        hullPath.lineTo(w - inset, inset + micro)
        hullPath.lineTo(w - inset, h - inset - cut)
        hullPath.lineTo(w - inset - cut, h - inset)
        hullPath.lineTo(inset + micro, h - inset)
        hullPath.lineTo(inset, h - inset - micro)
        hullPath.lineTo(inset, inset + cut)
        hullPath.close()

        val arm = (8.5f * density).coerceAtMost(minOf(w, h) * 0.25f)
        bracketPath.reset()
        bracketPath.moveTo(inset, (inset + cut + arm).coerceAtMost(h - inset))
        bracketPath.lineTo(inset, inset + cut)
        bracketPath.lineTo(inset + cut, inset)
        bracketPath.lineTo((inset + cut + arm).coerceAtMost(w - inset), inset)

        bracketPath.moveTo(w - inset, (h - inset - cut - arm).coerceAtLeast(inset))
        bracketPath.lineTo(w - inset, h - inset - cut)
        bracketPath.lineTo(w - inset - cut, h - inset)
        bracketPath.lineTo((w - inset - cut - arm).coerceAtLeast(inset), h - inset)

        stripePath.reset()
        if (showTechStripes && w > 48f * density) {
            val step = 5.5f * density
            val topY = 4.5f * density
            val botY = 10.5f * density
            val baseX = w - 18f * density
            for (i in 0..2) {
                val sx = baseX + i * step
                stripePath.moveTo(sx, topY)
                stripePath.lineTo(sx - step * 0.85f, botY)
            }
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.drawPath(hullPath, fillPaint)
        canvas.drawPath(hullPath, strokePaint)
        if (showBrackets) {
            canvas.drawPath(bracketPath, bracketPaint)
        }
        if (showLeftRail) {
            val h = b.height().toFloat()
            val cut = cutPx.coerceAtMost(minOf(b.width().toFloat(), h) * 0.36f)
            val railX = 2.2f * density
            val startY = (cut + 4.5f * density).coerceAtMost(h - 4f * density)
            val endY = (h - 6.5f * density).coerceAtLeast(startY + 2f * density)
            canvas.drawLine(railX, startY, railX, endY, railPaint)
        }
        if (showTechStripes) {
            canvas.drawPath(stripePath, stripePaint)
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        bracketPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        bracketPaint.colorFilter = colorFilter
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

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

    fun createSquareDot(context: Context, color: Int, sizeDp: Int = 6): View =
        View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
            background = TacticalChamferBoxDrawable(
                context = context,
                fillColor = color,
                strokeColor = color,
                cutDp = 1.5f,
                showBrackets = false,
                strokeWidthDp = 0.5f
            )
        }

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
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 10), dp(context, 7), dp(context, 9), dp(context, 7))
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 38), 1f).apply {
                marginStart = dp(context, marginStartDp)
            }

            val icon = ImageView(context).apply {
                setImageResource(iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(context, 14), dp(context, 14)).apply {
                    marginEnd = dp(context, 6)
                }
            }
            val text = TextView(context).apply {
                text = label.uppercase()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = uiTypeface
                letterSpacing = 0.03f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val statusDot = createSquareDot(
                context = context,
                color = if (active) activeColor else Color.argb(70, 255, 255, 255),
                sizeDp = 6
            ).apply {
                layoutParams = LinearLayout.LayoutParams(dp(context, 6), dp(context, 6)).apply {
                    marginStart = dp(context, 4)
                }
            }

            addView(icon)
            addView(text)
            addView(statusDot)
            applyToolToggleTileStyle(
                context = context,
                tile = this,
                active = active,
                activeColor = activeColor,
                accentColor = accentColor
            )
            setOnClickListener { onClick() }
        }
    }

    fun applyToolToggleTileStyle(
        context: Context,
        tile: LinearLayout,
        active: Boolean,
        activeColor: Int,
        accentColor: Int
    ) {
        val bgColor = if (active) {
            Color.argb(46, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor))
        } else {
            Color.argb(235, 18, 23, 36)
        }
        val strokeColor = if (active) {
            Color.argb(215, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor))
        } else {
            Color.argb(72, 148, 163, 196)
        }
        val bracketColor = if (active) {
            activeColor
        } else {
            Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        }
        val contentColor = if (active) Color.WHITE else Color.rgb(212, 220, 238)

        tile.background = TacticalChamferBoxDrawable(
            context = context,
            fillColor = bgColor,
            strokeColor = strokeColor,
            bracketColor = bracketColor,
            cutDp = 8f,
            showBrackets = true,
            showLeftRail = true
        )
        (tile.getChildAt(0) as? ImageView)?.setColorFilter(if (active) activeColor else accentColor)
        (tile.getChildAt(1) as? TextView)?.setTextColor(contentColor)
        val dotColor = if (active) activeColor else Color.argb(70, 255, 255, 255)
        tile.getChildAt(2)?.background = TacticalChamferBoxDrawable(
            context = context,
            fillColor = dotColor,
            strokeColor = dotColor,
            cutDp = 1.5f,
            showBrackets = false,
            strokeWidthDp = 0.5f
        )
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
        textSizeSp: Float = 10.5f,
        iconSizeDp: Int = 14,
        cutDp: Float = 8.5f,
        showLeftRail: Boolean = false,
        onClick: () -> Unit
    ): LinearLayout {
        val resolvedStroke = strokeColor ?: Color.argb(90, 255, 255, 255)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 10), 0, dp(context, 10), 0)
            background = TacticalChamferBoxDrawable(
                context = context,
                fillColor = bgColor,
                strokeColor = resolvedStroke,
                bracketColor = iconTint,
                cutDp = cutDp,
                showBrackets = true,
                showLeftRail = showLeftRail
            )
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
                text = label.uppercase()
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
                typeface = uiTypeface
                letterSpacing = 0.04f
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
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val squareIndicator = createSquareDot(context, valueColor, sizeDp = 5).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 5), dp(context, 5)).apply {
                marginEnd = dp(context, 5)
            }
        }
        val labelTv = TextView(context).apply {
            text = label.uppercase()
            setTextColor(Color.rgb(184, 194, 218))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = techTypeface
            letterSpacing = 0.06f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        headerRow.addView(squareIndicator)
        headerRow.addView(labelTv)

        val valueTv = TextView(context).apply {
            text = "--"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = techTypeface
            maxLines = 1
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 3) }
        }

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 9), dp(context, 7), dp(context, 8), dp(context, 8))
            background = TacticalChamferBoxDrawable(
                context = context,
                fillColor = Color.argb(238, 17, 22, 34),
                strokeColor = Color.argb(85, Color.red(valueColor), Color.green(valueColor), Color.blue(valueColor)),
                bracketColor = valueColor,
                cutDp = 8f,
                showBrackets = true,
                showLeftRail = true,
                showTechStripes = true
            )
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = if (includeMarginEnd) dp(context, 6) else 0
            }
            addView(headerRow)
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
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        typeface = displayTypeface
        gravity = Gravity.CENTER
        background = TacticalChamferBoxDrawable(
            context = context,
            fillColor = Color.argb(240, 20, 26, 40),
            strokeColor = Color.argb(145, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
            bracketColor = accentColor,
            cutDp = 7f,
            showBrackets = true
        )
        layoutParams = LinearLayout.LayoutParams(dp(context, 32), dp(context, 32))
        setOnClickListener { onClick() }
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
