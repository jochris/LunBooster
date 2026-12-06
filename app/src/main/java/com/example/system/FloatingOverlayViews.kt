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
