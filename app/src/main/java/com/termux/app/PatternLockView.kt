package com.termux.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * Interactive 3x3 Android-style pattern lock canvas.
 * Always keeps a deterministic LTR 0..8 grid layout regardless of UI locale.
 */
class PatternLockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        /**
         * Returns the middle dot index (0..8) when connecting two collinear endpoints
         * across row, column, or diagonal (e.g. 0 -> 2 crosses 1; 0 -> 8 crosses 4).
         */
        fun resolveIntermediateNode(from: Int, to: Int): Int? {
            if (from !in 0..8 || to !in 0..8 || from == to) return null
            val r1 = from / 3
            val c1 = from % 3
            val r2 = to / 3
            val c2 = to % 3
            val dr = r2 - r1
            val dc = c2 - c1
            if (kotlin.math.abs(dr) % 2 == 0 && kotlin.math.abs(dc) % 2 == 0) {
                val midR = r1 + dr / 2
                val midC = c1 + dc / 2
                return midR * 3 + midC
            }
            return null
        }
    }

    private var idleDotColor = Color.parseColor("#64748B")
    private var ringColor = Color.parseColor("#2A2F38")
    private var accentColor = Color.parseColor("#3B82F6")
    private var errorColor = Color.parseColor("#EF4444")

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * resources.displayMetrics.density
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 4f * resources.displayMetrics.density
    }

    private val pattern = mutableListOf<Int>()
    private val visited = BooleanArray(9)
    private val path = Path()
    private val centersX = FloatArray(9)
    private val centersY = FloatArray(9)

    private var dotRadius = 0f
    private var ringRadius = 0f
    private var hitRadius = 0f
    private var touchX = 0f
    private var touchY = 0f
    private var isDrawing = false
    private var isError = false
    private var interactive = true

    var onPatternStarted: (() -> Unit)? = null
    var onPatternComplete: ((List<Int>) -> Unit)? = null

    private val clearErrorRunnable = Runnable {
        isError = false
        pattern.clear()
        visited.fill(false)
        invalidate()
    }

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
    }

    fun setThemeColors(idleDot: Int, ring: Int, accent: Int, error: Int = Color.parseColor("#EF4444")) {
        idleDotColor = idleDot
        ringColor = ring
        accentColor = accent
        errorColor = error
        invalidate()
    }

    fun setInteractive(enabled: Boolean) {
        interactive = enabled
        if (!enabled) {
            isDrawing = false
        }
    }

    fun showErrorAndReset(delayMs: Long = 650L) {
        removeCallbacks(clearErrorRunnable)
        isDrawing = false
        isError = true
        invalidate()
        postDelayed(clearErrorRunnable, delayMs)
    }

    fun clearPattern() {
        removeCallbacks(clearErrorRunnable)
        isError = false
        isDrawing = false
        pattern.clear()
        visited.fill(false)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = (248f * resources.displayMetrics.density).toInt()
        val w = resolveSize(desired, widthMeasureSpec)
        val h = resolveSize(desired, heightMeasureSpec)
        val side = minOf(w, h)
        setMeasuredDimension(side, side)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val usableW = (w - paddingLeft - paddingRight).coerceAtLeast(1)
        val usableH = (h - paddingTop - paddingBottom).coerceAtLeast(1)
        val cellW = usableW / 3f
        val cellH = usableH / 3f
        val cell = minOf(cellW, cellH)
        dotRadius = (cell * 0.105f).coerceAtLeast(6f)
        ringRadius = (cell * 0.25f).coerceAtLeast(14f)
        hitRadius = cell * 0.38f

        for (i in 0 until 9) {
            val row = i / 3
            val col = i % 3
            centersX[i] = paddingLeft + col * cellW + cellW / 2f
            centersY[i] = paddingTop + row * cellH + cellH / 2f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val activeColor = if (isError) errorColor else accentColor

        if (pattern.isNotEmpty()) {
            path.reset()
            val first = pattern[0]
            path.moveTo(centersX[first], centersY[first])
            for (k in 1 until pattern.size) {
                val idx = pattern[k]
                path.lineTo(centersX[idx], centersY[idx])
            }
            if (isDrawing) {
                path.lineTo(touchX, touchY)
            }
            linePaint.color = withAlpha(activeColor, 0.72f)
            canvas.drawPath(path, linePaint)
        }

        for (i in 0 until 9) {
            val cx = centersX[i]
            val cy = centersY[i]
            val selected = visited[i]
            if (selected) {
                haloPaint.color = withAlpha(activeColor, 0.16f)
                canvas.drawCircle(cx, cy, ringRadius, haloPaint)

                ringPaint.color = activeColor
                canvas.drawCircle(cx, cy, ringRadius * 0.78f, ringPaint)

                dotPaint.color = activeColor
                canvas.drawCircle(cx, cy, dotRadius * 1.25f, dotPaint)
            } else {
                ringPaint.color = withAlpha(ringColor, 0.75f)
                canvas.drawCircle(cx, cy, ringRadius * 0.72f, ringPaint)

                dotPaint.color = idleDotColor
                canvas.drawCircle(cx, cy, dotRadius, dotPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive || !isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(clearErrorRunnable)
                isError = false
                pattern.clear()
                visited.fill(false)
                touchX = event.x
                touchY = event.y
                isDrawing = true
                parent?.requestDisallowInterceptTouchEvent(true)
                handlePointerMove(event.x, event.y)
                onPatternStarted?.invoke()
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDrawing) return false
                touchX = event.x
                touchY = event.y
                handlePointerMove(event.x, event.y)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isDrawing) return false
                isDrawing = false
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                if (pattern.isNotEmpty()) {
                    onPatternComplete?.invoke(pattern.toList())
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handlePointerMove(x: Float, y: Float) {
        val hit = findNodeAt(x, y) ?: return
        if (visited[hit]) return
        val last = pattern.lastOrNull()
        if (last != null) {
            val mid = resolveIntermediateNode(last, hit)
            if (mid != null && !visited[mid]) {
                visited[mid] = true
                pattern.add(mid)
            }
        }
        visited[hit] = true
        pattern.add(hit)
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun findNodeAt(x: Float, y: Float): Int? {
        for (i in 0 until 9) {
            if (hypot(x - centersX[i], y - centersY[i]) <= hitRadius) {
                return i
            }
        }
        return null
    }

    private fun withAlpha(color: Int, alphaFrac: Float): Int {
        val a = (Color.alpha(color) * alphaFrac.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}
