package com.termux.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.view.isVisible
import com.termux.R

/**
 * Physics-driven micro-animations for the redesigned Antigravity Control Center.
 * Uses Antigravity's exact cubic-bezier easings (--ease-expo-out / --ease-cubic-out)
 * and gracefully honors Android's animator duration scale setting.
 */
object ControlCenterMotion {

    // Antigravity CSS --ease-expo-out: cubic-bezier(0.16, 1, 0.3, 1)
    val EASE_EXPO_OUT = PathInterpolator(0.16f, 1f, 0.3f, 1f)

    // Antigravity CSS --ease-cubic-out: cubic-bezier(0.23, 1, 0.32, 1)
    val EASE_CUBIC_OUT = PathInterpolator(0.23f, 1f, 0.32f, 1f)

    private val PING_INTERPOLATOR = PathInterpolator(0f, 0f, 0.2f, 1f)

    fun animationsEnabled(context: Context): Boolean {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        }.getOrDefault(true)
    }

    fun performTickHaptic(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /**
     * Smoothly expands or collapses an accordion body with height + alpha + chevron rotation
     * and summary badge crossfade, without clipping or layout snap jank.
     */
    fun animateAccordion(
        body: View,
        chevron: View,
        summaryView: View?,
        expand: Boolean,
        animate: Boolean = true,
        onComplete: (() -> Unit)? = null
    ) {
        val shouldAnimate = animate && animationsEnabled(body.context)
        (body.getTag(R.id.agy_tag_height_anim) as? Animator)?.cancel()
        body.animate().cancel()
        chevron.animate().cancel()
        summaryView?.animate()?.cancel()

        val isRtl = chevron.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val targetRotation = if (expand) (if (isRtl) -90f else 90f) else 0f

        if (!shouldAnimate) {
            body.layoutParams = body.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
            body.alpha = if (expand) 1f else 0f
            body.visibility = if (expand) View.VISIBLE else View.GONE
            chevron.rotation = targetRotation
            summaryView?.alpha = if (expand) 0f else 1f
            summaryView?.visibility = if (expand) View.INVISIBLE else View.VISIBLE
            onComplete?.invoke()
            return
        }

        chevron.animate()
            .rotation(targetRotation)
            .setDuration(280L)
            .setInterpolator(EASE_EXPO_OUT)
            .start()

        if (summaryView != null) {
            if (expand) {
                summaryView.animate()
                    .alpha(0f)
                    .translationX(8f)
                    .setDuration(160L)
                    .setInterpolator(EASE_CUBIC_OUT)
                    .withEndAction {
                        summaryView.visibility = View.INVISIBLE
                        summaryView.translationX = 0f
                    }
                    .start()
            } else {
                summaryView.visibility = View.VISIBLE
                summaryView.alpha = 0f
                summaryView.translationX = 8f
                summaryView.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(220L)
                    .setInterpolator(EASE_EXPO_OUT)
                    .start()
            }
        }

        val parentWidth = (body.parent as? View)?.let { p ->
            (p.width - p.paddingLeft - p.paddingRight).coerceAtLeast(0)
        } ?: 0

        if (expand) {
            val widthSpec = if (parentWidth > 0) {
                View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY)
            } else {
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            }
            val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            body.measure(widthSpec, heightSpec)
            val targetHeight = body.measuredHeight.coerceAtLeast(1)

            val startHeight = if (body.isVisible && body.height > 0) body.height else 0
            val slideDy = -8f * body.resources.displayMetrics.density
            body.layoutParams = body.layoutParams.apply { height = startHeight }
            body.alpha = 0f
            body.translationY = slideDy
            body.visibility = View.VISIBLE
            body.setLayerType(View.LAYER_TYPE_HARDWARE, null)

            val heightAnim = ValueAnimator.ofInt(startHeight, targetHeight).apply {
                duration = 310L
                interpolator = EASE_EXPO_OUT
                addUpdateListener { anim ->
                    body.layoutParams = body.layoutParams.apply {
                        height = anim.animatedValue as Int
                    }
                    body.requestLayout()
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                        body.setLayerType(View.LAYER_TYPE_NONE, null)
                    }
                    override fun onAnimationEnd(animation: Animator) {
                        body.setLayerType(View.LAYER_TYPE_NONE, null)
                        if (!cancelled) {
                            body.layoutParams = body.layoutParams.apply {
                                height = ViewGroup.LayoutParams.WRAP_CONTENT
                            }
                            body.alpha = 1f
                            body.translationY = 0f
                            onComplete?.invoke()
                        }
                    }
                })
            }
            body.setTag(R.id.agy_tag_height_anim, heightAnim)
            heightAnim.start()

            body.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(25L)
                .setDuration(260L)
                .setInterpolator(EASE_EXPO_OUT)
                .start()
        } else {
            val startHeight = body.height.takeIf { it > 0 } ?: body.measuredHeight
            if (startHeight <= 0) {
                body.visibility = View.GONE
                onComplete?.invoke()
                return
            }
            body.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            val heightAnim = ValueAnimator.ofInt(startHeight, 0).apply {
                duration = 250L
                interpolator = EASE_CUBIC_OUT
                addUpdateListener { anim ->
                    body.layoutParams = body.layoutParams.apply {
                        height = anim.animatedValue as Int
                    }
                    body.requestLayout()
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                        body.setLayerType(View.LAYER_TYPE_NONE, null)
                    }
                    override fun onAnimationEnd(animation: Animator) {
                        body.setLayerType(View.LAYER_TYPE_NONE, null)
                        if (!cancelled) {
                            body.visibility = View.GONE
                            body.layoutParams = body.layoutParams.apply {
                                height = ViewGroup.LayoutParams.WRAP_CONTENT
                            }
                            body.alpha = 1f
                            body.translationY = 0f
                            onComplete?.invoke()
                        }
                    }
                })
            }
            body.setTag(R.id.agy_tag_height_anim, heightAnim)
            heightAnim.start()

            body.animate()
                .alpha(0f)
                .setDuration(150L)
                .setInterpolator(EASE_CUBIC_OUT)
                .start()
        }
    }

    /**
     * Smooth reveal/hide for the FastPick filter bar.
     */
    fun animateRevealPanel(panel: View, show: Boolean, onComplete: (() -> Unit)? = null) {
        val shouldAnimate = animationsEnabled(panel.context)
        (panel.getTag(R.id.agy_tag_height_anim) as? Animator)?.cancel()
        panel.animate().cancel()

        if (!shouldAnimate) {
            panel.layoutParams = panel.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
            panel.alpha = if (show) 1f else 0f
            panel.visibility = if (show) View.VISIBLE else View.GONE
            onComplete?.invoke()
            return
        }

        val parentWidth = (panel.parent as? View)?.let { p ->
            (p.width - p.paddingLeft - p.paddingRight).coerceAtLeast(0)
        } ?: 0

        if (show) {
            val wSpec = if (parentWidth > 0) {
                View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY)
            } else {
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            }
            panel.measure(wSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            val targetH = panel.measuredHeight.coerceAtLeast(1)
            panel.layoutParams = panel.layoutParams.apply { height = 0 }
            panel.alpha = 0f
            panel.visibility = View.VISIBLE
            val anim = ValueAnimator.ofInt(0, targetH).apply {
                duration = 210L
                interpolator = EASE_EXPO_OUT
                addUpdateListener { a ->
                    panel.layoutParams = panel.layoutParams.apply { height = a.animatedValue as Int }
                    panel.requestLayout()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        panel.layoutParams = panel.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                        panel.alpha = 1f
                        onComplete?.invoke()
                    }
                })
            }
            panel.setTag(R.id.agy_tag_height_anim, anim)
            anim.start()
            panel.animate().alpha(1f).setDuration(190L).setInterpolator(EASE_CUBIC_OUT).start()
        } else {
            val startH = panel.height.takeIf { it > 0 } ?: 0
            if (startH <= 0) {
                panel.visibility = View.GONE
                onComplete?.invoke()
                return
            }
            val anim = ValueAnimator.ofInt(startH, 0).apply {
                duration = 175L
                interpolator = EASE_CUBIC_OUT
                addUpdateListener { a ->
                    panel.layoutParams = panel.layoutParams.apply { height = a.animatedValue as Int }
                    panel.requestLayout()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        panel.visibility = View.GONE
                        panel.layoutParams = panel.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                        panel.alpha = 1f
                        onComplete?.invoke()
                    }
                })
            }
            panel.setTag(R.id.agy_tag_height_anim, anim)
            anim.start()
            panel.animate().alpha(0f).setDuration(120L).start()
        }
    }

    /**
     * Silky staggered entrance when the Control Center sheet opens.
     */
    fun runStaggeredEntrance(views: List<View>) {
        val ctx = views.firstOrNull()?.context ?: return
        if (!animationsEnabled(ctx)) return
        val dy = 20f * ctx.resources.displayMetrics.density
        views.forEachIndexed { idx, v ->
            if (v.visibility != View.VISIBLE) return@forEachIndexed
            v.alpha = 0f
            v.translationY = dy
            v.scaleX = 0.97f
            v.scaleY = 0.97f
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay((idx * 28L).coerceAtMost(220L))
                .setDuration(320L)
                .setInterpolator(EASE_EXPO_OUT)
                .start()
        }
    }

    /**
     * Smoothly glides a SeekBar thumb to a target progress value.
     */
    fun animateSeekBarTo(seekBar: android.widget.SeekBar, targetProgress: Int) {
        if (!animationsEnabled(seekBar.context)) {
            seekBar.progress = targetProgress
            return
        }
        val start = seekBar.progress
        if (start == targetProgress) return
        ObjectAnimator.ofInt(seekBar, "progress", start, targetProgress).apply {
            duration = 220L
            interpolator = EASE_EXPO_OUT
            start()
        }
    }

    /**
     * Tactile press-scale feedback (0.965f on touch down, crisp spring release) without consuming clicks.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachPressScale(view: View, pressedScale: Float = 0.965f) {
        view.setOnTouchListener { v, event ->
            if (!animationsEnabled(v.context)) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(85L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(165L)
                        .setInterpolator(EASE_EXPO_OUT)
                        .start()
                }
            }
            false
        }
    }

    /**
     * Authentic Antigravity .animate-unread-ping halo on live-connected dots.
     */
    fun startPingHalo(haloView: View): Animator? {
        stopPingHalo(haloView)
        if (!animationsEnabled(haloView.context)) {
            haloView.visibility = View.GONE
            return null
        }
        haloView.visibility = View.VISIBLE
        haloView.scaleX = 1f
        haloView.scaleY = 1f
        haloView.alpha = 0.72f

        val sx = ObjectAnimator.ofFloat(haloView, View.SCALE_X, 1f, 2.2f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
        }
        val sy = ObjectAnimator.ofFloat(haloView, View.SCALE_Y, 1f, 2.2f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
        }
        val alpha = ObjectAnimator.ofFloat(haloView, View.ALPHA, 0.72f, 0f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
        }
        val set = AnimatorSet().apply {
            playTogether(sx, sy, alpha)
            duration = 1650L
            interpolator = PING_INTERPOLATOR
            start()
        }
        haloView.setTag(R.id.agy_tag_ping_anim, set)
        return set
    }

    fun stopPingHalo(haloView: View) {
        (haloView.getTag(R.id.agy_tag_ping_anim) as? Animator)?.cancel()
        haloView.setTag(R.id.agy_tag_ping_anim, null)
        haloView.visibility = View.GONE
        haloView.scaleX = 1f
        haloView.scaleY = 1f
        haloView.alpha = 0f
    }

    /**
     * Subtle skeleton shimmer pulse for metric tiles while measuring.
     */
    fun startSkeletonPulse(views: List<View>): List<Animator> {
        val ctx = views.firstOrNull()?.context ?: return emptyList()
        if (!animationsEnabled(ctx)) return emptyList()
        return views.mapIndexed { idx, v ->
            ObjectAnimator.ofFloat(v, View.ALPHA, 0.42f, 0.92f, 0.42f).apply {
                duration = 1400L
                startDelay = idx * 140L
                repeatCount = ValueAnimator.INFINITE
                interpolator = EASE_CUBIC_OUT
                start()
            }
        }
    }

    fun stopSkeletonPulse(animators: List<Animator>, views: List<View>) {
        animators.forEach { it.cancel() }
        views.forEach { v ->
            v.animate().alpha(1f).setDuration(180L).setInterpolator(EASE_CUBIC_OUT).start()
        }
    }

    /**
     * Slides an in-sheet .surface-glass toast pill up smoothly and auto-dismisses.
     */
    fun showInSheetToast(
        toastContainer: View,
        toastText: TextView,
        message: String,
        durationMs: Long = 2100L
    ) {
        val dp = toastContainer.resources.displayMetrics.density
        toastContainer.removeCallbacks(toastContainer.getTag(R.id.agy_tag_toast_hide) as? Runnable)
        toastText.text = message

        toastContainer.animate().cancel()
        toastContainer.visibility = View.VISIBLE
        if (animationsEnabled(toastContainer.context)) {
            toastContainer.alpha = 0f
            toastContainer.translationY = 14f * dp
            toastContainer.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .setInterpolator(EASE_EXPO_OUT)
                .start()
        } else {
            toastContainer.alpha = 1f
            toastContainer.translationY = 0f
        }

        val hideRunnable = Runnable {
            if (animationsEnabled(toastContainer.context)) {
                toastContainer.animate()
                    .alpha(0f)
                    .translationY(10f * dp)
                    .setDuration(180L)
                    .setInterpolator(EASE_CUBIC_OUT)
                    .withEndAction { toastContainer.visibility = View.GONE }
                    .start()
            } else {
                toastContainer.visibility = View.GONE
            }
        }
        toastContainer.setTag(R.id.agy_tag_toast_hide, hideRunnable)
        toastContainer.postDelayed(hideRunnable, durationMs)
    }
}
