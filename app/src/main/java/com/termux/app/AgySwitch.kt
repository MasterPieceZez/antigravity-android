package com.termux.app

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.Switch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Custom Antigravity monochrome pill toggle switch replacing stock Android Switch.
 *
 * Visually unambiguous ON vs OFF:
 *  - OFF: recessed dark bordered pill with muted circular thumb at start.
 *  - ON:  solid high-contrast filled pill with inverted thumb + crisp mini checkmark at end.
 *
 * Includes silky 120Hz spring-glide + subtle thumb stretch animation and full RTL support.
 */
class AgySwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.switchStyle
) : Switch(context, attrs, defStyleAttr) {

    companion object {
        private val SPRING_INTERPOLATOR = PathInterpolator(0.22f, 1.10f, 0.36f, 1f)
        private val ARGB_EVAL = ArgbEvaluator()
    }

    private var palette: AgyPalette = AgyPalette.ONYX_DARK
    private var subtleLabel: Boolean = false
    private var thumbFraction: Float = if (isChecked) 1f else 0f
    private var toggleAnim: ValueAnimator? = null
    private var isInitialized = false

    private val trackRect = RectF()
    private val thumbRect = RectF()
    private val checkPath = Path()

    private val trackFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val trackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    private val dp: Float get() = resources.displayMetrics.density
    private val trackW: Float get() = 46f * dp
    private val trackH: Float get() = 26f * dp
    private val thumbInset: Float get() = 3f * dp
    private val labelGap: Float get() = 14f * dp

    init {
        // Suppress stock Switch drawables completely — we draw everything cleanly in onDraw()
        val empty = ColorDrawable(Color.TRANSPARENT)
        trackDrawable = empty
        thumbDrawable = empty
        showText = false
        background = null
        setWillNotDraw(false)
        isInitialized = true
        thumbFraction = if (isChecked) 1f else 0f
    }

    fun applyPalette(p: AgyPalette, subtleText: Boolean = false) {
        palette = p
        subtleLabel = subtleText
        setTextColor(if (subtleText) p.secondaryForeground else p.foreground)
        invalidate()
    }

    override fun setChecked(checked: Boolean) {
        val prev = isChecked
        super.setChecked(checked)
        if (!isInitialized) return
        val target = if (checked) 1f else 0f
        if (prev == checked && abs(thumbFraction - target) < 0.001f) return

        toggleAnim?.cancel()
        if (isAttachedToWindow && width > 0 && ControlCenterMotion.animationsEnabled(context)) {
            toggleAnim = ValueAnimator.ofFloat(thumbFraction, target).apply {
                duration = 250L
                interpolator = SPRING_INTERPOLATOR
                addUpdateListener { anim ->
                    thumbFraction = anim.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            thumbFraction = target
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        toggleAnim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availW = MeasureSpec.getSize(widthMeasureSpec)
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val labelText = text?.toString().orEmpty()
        syncLabelPaint()

        val textMaxW = if (wMode == MeasureSpec.UNSPECIFIED) {
            labelPaint.measureText(labelText).roundToInt().coerceAtLeast(1)
        } else {
            (availW - paddingStart - paddingEnd - trackW.roundToInt() - labelGap.roundToInt()).coerceAtLeast(1)
        }
        val layout = buildTextLayout(labelText, textMaxW)
        val contentH = maxOf(layout.height, trackH.roundToInt())
        val minH = maxOf(suggestedMinimumHeight, (44f * dp).roundToInt())
        val desiredH = maxOf(minH, contentH + paddingTop + paddingBottom + (12f * dp).roundToInt())
        val desiredW = if (wMode == MeasureSpec.EXACTLY) {
            availW
        } else {
            (paddingStart + paddingEnd + layout.width + labelGap + trackW).roundToInt().coerceAtMost(availW)
        }
        setMeasuredDimension(desiredW, resolveSize(desiredH, heightMeasureSpec))
    }

    private fun syncLabelPaint() {
        labelPaint.textSize = textSize
        labelPaint.typeface = typeface
        labelPaint.color = if (subtleLabel) palette.secondaryForeground else palette.foreground
    }

    @Suppress("DEPRECATION")
    private fun buildTextLayout(labelText: String, maxWidth: Int): StaticLayout {
        val w = maxWidth.coerceAtLeast(1)
        val isRtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        return StaticLayout.Builder.obtain(labelText, 0, labelText.length, labelPaint, w)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(if (isRtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setLineSpacing(2f * dp, 1f)
            .setIncludePad(false)
            .build()
    }

    override fun onDraw(canvas: Canvas) {
        val isRtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 1. Draw crisp label text on start side
        val labelText = text?.toString().orEmpty()
        syncLabelPaint()
        val textAvailW = (w - paddingStart - paddingEnd - trackW - labelGap).roundToInt().coerceAtLeast(1)
        val textLayout = buildTextLayout(labelText, textAvailW)
        val textX = if (isRtl) {
            paddingLeft + trackW + labelGap
        } else {
            paddingLeft.toFloat()
        }
        val textY = (h - textLayout.height) / 2f
        canvas.save()
        canvas.translate(textX, textY)
        textLayout.draw(canvas)
        canvas.restore()

        // 2. Compute pill track bounds on end side
        val trackLeft = if (isRtl) paddingLeft.toFloat() else (w - paddingRight - trackW)
        val trackTop = (h - trackH) / 2f
        val trackRadius = trackH / 2f
        trackRect.set(trackLeft, trackTop, trackLeft + trackW, trackTop + trackH)

        val f = thumbFraction.coerceIn(0f, 1f)
        val offTrack = if (palette.isDark) Color.parseColor("#1B1B1B") else Color.parseColor("#E0E0E0")
        val onTrack = if (palette.isDark) Color.parseColor("#EFEFEF") else Color.parseColor("#171717")
        val offBorder = if (palette.isDark) Color.parseColor("#3B3B3B") else Color.parseColor("#C2C2C2")
        val onBorder = onTrack

        trackFillPaint.color = ARGB_EVAL.evaluate(f, offTrack, onTrack) as Int
        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackFillPaint)

        val strokeW = 1.25f * dp
        trackStrokePaint.strokeWidth = strokeW
        trackStrokePaint.color = ARGB_EVAL.evaluate(f, offBorder, onBorder) as Int
        val halfS = strokeW / 2f
        canvas.drawRoundRect(
            trackRect.left + halfS,
            trackRect.top + halfS,
            trackRect.right - halfS,
            trackRect.bottom - halfS,
            trackRadius,
            trackRadius,
            trackStrokePaint
        )

        // 3. Draw gliding thumb with subtle squish-and-glide stretch mid-travel
        val baseThumbD = trackH - thumbInset * 2f
        val stretch = (sin(f * Math.PI).toFloat().coerceAtLeast(0f)) * (4.5f * dp)
        val thumbW = baseThumbD + stretch
        val travel = (trackW - thumbInset * 2f - thumbW).coerceAtLeast(0f)
        // Mirror travel direction in RTL: OFF = right (start), ON = left (end)
        val visualF = if (isRtl) (1f - f) else f
        val thumbLeft = trackLeft + thumbInset + travel * visualF
        val thumbTop = trackTop + thumbInset
        thumbRect.set(thumbLeft, thumbTop, thumbLeft + thumbW, thumbTop + baseThumbD)

        val offThumb = if (palette.isDark) Color.parseColor("#787878") else Color.WHITE
        val onThumb = if (palette.isDark) Color.parseColor("#111111") else Color.WHITE
        thumbPaint.color = ARGB_EVAL.evaluate(f, offThumb, onThumb) as Int
        canvas.drawRoundRect(thumbRect, baseThumbD / 2f, baseThumbD / 2f, thumbPaint)

        // 4. Subtle crisp checkmark inside thumb when ON (fades in 0.45 -> 1.0)
        val checkAlpha = ((f - 0.45f) / 0.55f).coerceIn(0f, 1f)
        if (checkAlpha > 0.02f) {
            val cx = thumbRect.centerX()
            val cy = thumbRect.centerY()
            val s = baseThumbD * 0.24f
            checkPath.reset()
            checkPath.moveTo(cx - s * 1.05f, cy + s * 0.05f)
            checkPath.lineTo(cx - s * 0.22f, cy + s * 0.85f)
            checkPath.lineTo(cx + s * 1.10f, cy - s * 0.72f)

            checkPaint.strokeWidth = 1.65f * dp
            val checkBase = if (palette.isDark) Color.parseColor("#EFEFEF") else Color.parseColor("#171717")
            checkPaint.color = Color.argb(
                (checkAlpha * 255f).roundToInt(),
                Color.red(checkBase),
                Color.green(checkBase),
                Color.blue(checkBase)
            )
            canvas.drawPath(checkPath, checkPaint)
        }
    }
}
