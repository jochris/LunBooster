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
import com.example.data.model.PerformanceMode
import com.example.data.model.ThemePalette

/**
 * Custom Drawable that renders the signature ROG Game Genie Tactical Chamfered HUD Box
 * with 45-degree chamfered corners (configurable primary cut at top-left & bottom-right,
 * and secondary cut at top-right & bottom-left), glowing L-brackets, optional left
 * vertical accent rail, optional top accent highlight bar, and optional tech stripes.
 */
internal class TacticalChamferBoxDrawable(
    context: Context,
    private val fillColor: Int,
    private val endFillColor: Int? = null,
    private val strokeColor: Int,
    private val bracketColor: Int = strokeColor,
    cutDp: Float = 9f,
    otherCutDp: Float = 3f,
    private val showBrackets: Boolean = true,
    private val showLeftRail: Boolean = false,
    private val showTechStripes: Boolean = false,
    private val showTopAccentBar: Boolean = false,
    strokeWidthDp: Float = 1.0f,
    bracketStrokeDp: Float = 2.0f,
    bracketArmDp: Float = 11f
) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val cutPx = cutDp * density
    private val otherCutPx = otherCutDp * density
    private val bracketArmPx = bracketArmDp * density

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
        strokeWidth = bracketStrokeDp * density
        strokeCap = Paint.Cap.SQUARE
        color = bracketColor
    }
    private val railPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        strokeCap = Paint.Cap.SQUARE
        color = bracketColor
    }
    private val topBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeCap = Paint.Cap.SQUARE
        color = bracketColor
    }
    private val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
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
        val cut = cutPx.coerceAtMost(minOf(w, h) * 0.38f)
        val micro = otherCutPx.coerceAtMost(minOf(w, h) * 0.24f)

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

        val arm = bracketArmPx.coerceAtMost(minOf(w, h) * 0.30f)
        bracketPath.reset()
        // Top-Left 45° chamfer L-bracket
        bracketPath.moveTo(inset, (inset + cut + arm).coerceAtMost(h - inset))
        bracketPath.lineTo(inset, inset + cut)
        bracketPath.lineTo(inset + cut, inset)
        bracketPath.lineTo((inset + cut + arm).coerceAtMost(w - inset), inset)

        // Bottom-Right 45° chamfer L-bracket
        bracketPath.moveTo(w - inset, (h - inset - cut - arm).coerceAtLeast(inset))
        bracketPath.lineTo(w - inset, h - inset - cut)
        bracketPath.lineTo(w - inset - cut, h - inset)
        bracketPath.lineTo((w - inset - cut - arm).coerceAtLeast(inset), h - inset)

        stripePath.reset()
        if (showTechStripes && w > 48f * density) {
            val step = 5.0f * density
            val topY = 4.2f * density
            val botY = 9.5f * density
            val baseX = w - 16f * density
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
        if (showTopAccentBar) {
            val w = b.width().toFloat()
            val cut = cutPx.coerceAtMost(minOf(w, b.height().toFloat()) * 0.38f)
            val micro = otherCutPx.coerceAtMost(minOf(w, b.height().toFloat()) * 0.24f)
            val startX = (cut + 4f * density).coerceAtMost(w * 0.4f)
            val endX = (w - micro - 4f * density).coerceAtLeast(startX)
            val y = strokePaint.strokeWidth + 0.8f * density
            canvas.drawLine(startX, y, endX, y, topBarPaint)
        }
        if (showLeftRail) {
            val h = b.height().toFloat()
            val cut = cutPx.coerceAtMost(minOf(b.width().toFloat(), h) * 0.38f)
            val railX = 2.0f * density
            val startY = (cut + 4.0f * density).coerceAtMost(h - 4f * density)
            val endY = (h - 5.5f * density).coerceAtLeast(startY + 2f * density)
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

internal data class RogTelemetryCellRefs(
    val container: LinearLayout,
    val valueText: TextView,
    val labelText: TextView,
    val progressBar: TacticalThinProgressBarView?
)

internal data class RogQuickTileRefs(
    val container: LinearLayout,
    val iconView: ImageView,
    val labelView: TextView
)

internal object OverlayThemeHelper {

    const val COLOR_PANEL_BG: Int = 0xE80A0C12.toInt()
    const val COLOR_TILE_INACTIVE_BG: Int = 0xCC131722.toInt()
    const val COLOR_TILE_INACTIVE_BORDER: Int = 0x26FFFFFF
    const val COLOR_SCRIM_BG: Int = 0x66000000
    const val COLOR_ADB_ON: Int = 0xFF22C55E.toInt()
    const val COLOR_TEMP_GREEN: Int = 0xFF22C55E.toInt()
    const val COLOR_TEMP_YELLOW: Int = 0xFFF59E0B.toInt()
    const val COLOR_TEMP_RED: Int = 0xFFFF1E42.toInt()
    const val COLOR_CRIMSON_PRIMARY: Int = 0xFFFF1E42.toInt()
    const val COLOR_CRIMSON_DARK: Int = 0xFF990F28.toInt()

    fun paletteColors(palette: ThemePalette): Pair<Int, Int> = when (palette) {
        ThemePalette.CRIMSON_MECHA -> Color.rgb(255, 30, 66) to Color.rgb(255, 224, 232)
        ThemePalette.LAVENDER_MINT -> Color.rgb(124, 106, 230) to Color.rgb(234, 230, 255)
        ThemePalette.SAKURA_PEACH -> Color.rgb(225, 107, 146) to Color.rgb(255, 232, 239)
        ThemePalette.SKY_CREAM -> Color.rgb(92, 152, 224) to Color.rgb(227, 241, 255)
        ThemePalette.SAGE_SAND -> Color.rgb(94, 168, 125) to Color.rgb(225, 245, 233)
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun dynamicTempColor(tempCelsius: Float): Int = when {
        tempCelsius < 38.0f -> COLOR_TEMP_GREEN
        tempCelsius <= 42.0f -> COLOR_TEMP_YELLOW
        else -> COLOR_TEMP_RED
    }

    fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    fun dpFloat(context: Context, value: Float): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        )

    fun createGlowingDot(context: Context, color: Int, sizeDp: Int = 6): View =
        View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
            background = TacticalChamferBoxDrawable(
                context = context,
                fillColor = color,
                strokeColor = color,
                cutDp = 1.8f,
                otherCutDp = 0.8f,
                showBrackets = false,
                strokeWidthDp = 0.5f
            )
        }

    fun createRogCloseButton(
        context: Context,
        accentColor: Int,
        displayTypeface: Typeface,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = "✕"
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = displayTypeface
        gravity = Gravity.CENTER
        background = TacticalChamferBoxDrawable(
            context = context,
            fillColor = COLOR_TILE_INACTIVE_BG,
            strokeColor = withAlpha(accentColor, 180),
            bracketColor = accentColor,
            cutDp = 6f,
            otherCutDp = 2f,
            showBrackets = true,
            strokeWidthDp = 1.1f,
            bracketStrokeDp = 1.6f,
            bracketArmDp = 6f
        )
        layoutParams = LinearLayout.LayoutParams(dp(context, 28), dp(context, 28))
        setOnClickListener { onClick() }
    }

    /**
     * Zone 2: Live Telemetry Ribbon Box (4 equal columns, 56dp height, gap 6dp)
     */
    fun createRogTelemetryCell(
        context: Context,
        label: String,
        accentColor: Int,
        includeProgressBar: Boolean,
        includeMarginEnd: Boolean,
        numberTypeface: Typeface,
        monoTypeface: Typeface
    ): RogTelemetryCellRefs {
        val valueTv = TextView(context).apply {
            text = "--"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = numberTypeface
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
        }

        val labelTv = TextView(context).apply {
            text = label.uppercase()
            setTextColor(Color.argb(185, 198, 208, 228))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
            typeface = monoTypeface
            letterSpacing = 0.06f
            maxLines = 1
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            val dot = createGlowingDot(context, accentColor, sizeDp = 4).apply {
                layoutParams = LinearLayout.LayoutParams(dp(context, 4), dp(context, 4)).apply {
                    marginEnd = dp(context, 4)
                }
            }
            addView(dot)
            addView(labelTv)
        }

        val progressBar = if (includeProgressBar) {
            TacticalThinProgressBarView(
                context = context,
                progressColor = accentColor
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(context, 3)
                ).apply {
                    topMargin = dp(context, 4)
                }
            }
        } else {
            null
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 8), dp(context, 6), dp(context, 8), dp(context, 6))
            background = TacticalChamferBoxDrawable(
                context = context,
                fillColor = COLOR_TILE_INACTIVE_BG,
                strokeColor = COLOR_TILE_INACTIVE_BORDER,
                bracketColor = withAlpha(accentColor, 200),
                cutDp = 8f,
                otherCutDp = 3f,
                showBrackets = true,
                strokeWidthDp = 1.0f,
                bracketStrokeDp = 1.5f,
                bracketArmDp = 7f
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 56), 1f).apply {
                marginEnd = if (includeMarginEnd) dp(context, 6) else 0
            }
            addView(topRow)
            addView(
                valueTv,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 2) }
            )
            if (progressBar != null) {
                addView(progressBar)
            }
        }

        return RogTelemetryCellRefs(
            container = container,
            valueText = valueTv,
            labelText = labelTv,
            progressBar = progressBar
        )
    }

    /**
     * Zone 3: Performance Mode Selector button (SAVER / BALANCED / X-BOOST)
     */
    fun createRogModeButton(
        context: Context,
        title: String,
        mode: PerformanceMode,
        includeMarginEnd: Boolean,
        displayTypeface: Typeface,
        onClick: (View) -> Unit
    ): LinearLayout {
        val label = TextView(context).apply {
            text = title.uppercase()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = displayTypeface
            letterSpacing = 0.05f
            maxLines = 1
            gravity = Gravity.CENTER
        }
        return LinearLayout(context).apply {
            tag = mode
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 6), 0, dp(context, 6), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 36), 1f).apply {
                marginEnd = if (includeMarginEnd) dp(context, 6) else 0
            }
            addView(label)
            setOnClickListener { v -> onClick(v) }
        }
    }

    fun applyRogModeButtonStyle(
        context: Context,
        button: LinearLayout,
        mode: PerformanceMode,
        selectedMode: PerformanceMode,
        accentColor: Int
    ) {
        val isSelected = mode == selectedMode
        val labelView = button.getChildAt(0) as? TextView

        when {
            isSelected && mode == PerformanceMode.PERFORMANCE -> {
                // X-BOOST active: gradient #FF1E42 -> #990F28 (or theme accent gradient), glowing border, top accent bar
                val startGrad = if (accentColor == Color.rgb(255, 30, 66)) COLOR_CRIMSON_PRIMARY else accentColor
                val endGrad = if (accentColor == Color.rgb(255, 30, 66)) {
                    COLOR_CRIMSON_DARK
                } else {
                    Color.rgb(
                        (Color.red(accentColor) * 0.55f).toInt(),
                        (Color.green(accentColor) * 0.55f).toInt(),
                        (Color.blue(accentColor) * 0.60f).toInt()
                    )
                }
                button.background = TacticalChamferBoxDrawable(
                    context = context,
                    fillColor = startGrad,
                    endFillColor = endGrad,
                    strokeColor = Color.argb(235, 255, 255, 255),
                    bracketColor = Color.WHITE,
                    cutDp = 8f,
                    otherCutDp = 3f,
                    showBrackets = true,
                    showTopAccentBar = true,
                    strokeWidthDp = 1.2f,
                    bracketStrokeDp = 1.8f,
                    bracketArmDp = 8f
                )
                labelView?.setTextColor(Color.WHITE)
            }
            isSelected -> {
                // SAVER or BALANCED active
                val modeAccent = if (mode == PerformanceMode.SAVER) COLOR_TEMP_GREEN else accentColor
                button.background = TacticalChamferBoxDrawable(
                    context = context,
                    fillColor = withAlpha(modeAccent, 0x38),
                    strokeColor = modeAccent,
                    bracketColor = modeAccent,
                    cutDp = 8f,
                    otherCutDp = 3f,
                    showBrackets = true,
                    showTopAccentBar = true,
                    strokeWidthDp = 1.2f,
                    bracketStrokeDp = 1.8f,
                    bracketArmDp = 8f
                )
                labelView?.setTextColor(Color.WHITE)
            }
            else -> {
                // Inactive mode
                button.background = TacticalChamferBoxDrawable(
                    context = context,
                    fillColor = COLOR_TILE_INACTIVE_BG,
                    strokeColor = COLOR_TILE_INACTIVE_BORDER,
                    bracketColor = withAlpha(accentColor, 95),
                    cutDp = 8f,
                    otherCutDp = 3f,
                    showBrackets = false,
                    showTopAccentBar = false,
                    strokeWidthDp = 1.0f
                )
                labelView?.setTextColor(Color.argb(185, 196, 206, 226))
            }
        }
    }

    /**
     * Zone 4: Quick Controls Grid Tile (4 columns x 2 rows = 8 symmetrical tiles, height 62dp, gap 8dp)
     */
    fun createRogQuickTile(
        context: Context,
        label: String,
        iconRes: Int,
        active: Boolean,
        accentColor: Int,
        includeMarginEnd: Boolean,
        labelTypeface: Typeface,
        onClick: (View) -> Unit
    ): RogQuickTileRefs {
        val iconView = ImageView(context).apply {
            setImageResource(iconRes)
            layoutParams = LinearLayout.LayoutParams(dp(context, 20), dp(context, 20)).apply {
                bottomMargin = dp(context, 5)
            }
        }
        val labelView = TextView(context).apply {
            text = label.uppercase()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = labelTypeface
            letterSpacing = 0.04f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 4), dp(context, 6), dp(context, 4), dp(context, 6))
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 62), 1f).apply {
                marginEnd = if (includeMarginEnd) dp(context, 8) else 0
            }
            addView(iconView)
            addView(labelView)
            setOnClickListener { v -> onClick(v) }
        }
        val refs = RogQuickTileRefs(container, iconView, labelView)
        applyRogQuickTileStyle(
            context = context,
            refs = refs,
            active = active,
            accentColor = accentColor
        )
        return refs
    }

    fun applyRogQuickTileStyle(
        context: Context,
        refs: RogQuickTileRefs,
        active: Boolean,
        accentColor: Int
    ) {
        // Inactive: #CC131722 fill, 1dp #26FFFFFF border
        // Active: #2EFF1E42 (0x2E alpha of accentColor) fill, 1.2dp accentColor glowing border + L-brackets
        val fill = if (active) withAlpha(accentColor, 0x2E) else COLOR_TILE_INACTIVE_BG
        val border = if (active) accentColor else COLOR_TILE_INACTIVE_BORDER
        val strokeW = if (active) 1.2f else 1.0f

        refs.container.background = TacticalChamferBoxDrawable(
            context = context,
            fillColor = fill,
            strokeColor = border,
            bracketColor = if (active) accentColor else withAlpha(accentColor, 110),
            cutDp = 8.5f,
            otherCutDp = 3f,
            showBrackets = active,
            strokeWidthDp = strokeW,
            bracketStrokeDp = 1.7f,
            bracketArmDp = 7.5f
        )
        refs.iconView.setColorFilter(if (active) accentColor else Color.argb(215, 224, 232, 248))
        refs.labelView.setTextColor(if (active) Color.WHITE else Color.argb(200, 198, 208, 228))
    }

    /**
     * Zone 5: Quick-Chat / Freeform app icon button (38dp x 38dp chamfered box)
     */
    fun createRogChatIconBox(
        context: Context,
        appDrawable: Drawable?,
        appLabel: String,
        accentColor: Int,
        includeMarginEnd: Boolean,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            gravity = Gravity.CENTER
            background = TacticalChamferBoxDrawable(
                context = context,
                fillColor = COLOR_TILE_INACTIVE_BG,
                strokeColor = COLOR_TILE_INACTIVE_BORDER,
                bracketColor = withAlpha(accentColor, 175),
                cutDp = 7f,
                otherCutDp = 2.5f,
                showBrackets = true,
                strokeWidthDp = 1.0f,
                bracketStrokeDp = 1.5f,
                bracketArmDp = 6f
            )
            layoutParams = LinearLayout.LayoutParams(dp(context, 38), dp(context, 38)).apply {
                marginEnd = if (includeMarginEnd) dp(context, 6) else 0
            }
            contentDescription = appLabel

            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(context, 22), dp(context, 22))
                if (appDrawable != null) {
                    setImageDrawable(appDrawable)
                } else {
                    setImageResource(com.example.R.drawable.ic_lun_chat_bubbles)
                    setColorFilter(accentColor)
                }
            }
            addView(icon)
            setOnClickListener { onClick() }
        }
    }
}
