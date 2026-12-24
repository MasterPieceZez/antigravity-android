package com.termux.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.widget.Switch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Authentic Antigravity UI (Jetski) design tokens & layered drawable builders
 * supporting Onyx Dark, Classic Dark, Light, and live HubThemeSnapshot adaptation.
 */
data class AgyPalette(
    val isDark: Boolean,
    val shell: Int,
    val background: Int,
    val sidebar: Int,
    val muted: Int,
    val card: Int,
    val secondary: Int,
    val border: Int,
    val cardBorder: Int,
    val cardEdge: Int,
    val glassBg: Int,
    val glassBorder: Int,
    val glassHighlight: Int,
    val foreground: Int,
    val secondaryForeground: Int,
    val mutedForeground: Int,
    val primary: Int,
    val primaryForeground: Int,
    val success: Int,
    val warning: Int,
    val error: Int,
    val link: Int,
    val syntaxBg: Int
) {
    companion object {
        // Authentic Onyx Dark tokens (default)
        val ONYX_DARK = AgyPalette(
            isDark = true,
            shell = Color.parseColor("#050506"),
            background = Color.parseColor("#070708"),
            sidebar = Color.parseColor("#0E0E11"),
            muted = Color.parseColor("#121215"),
            card = Color.parseColor("#131316"),
            secondary = Color.parseColor("#1E1E22"),
            border = Color.parseColor("#1D1D21"),
            cardBorder = Color.parseColor("#232329"),
            cardEdge = Color.argb(26, 255, 255, 255),
            glassBg = Color.argb(218, 22, 22, 27),
            glassBorder = Color.argb(28, 255, 255, 255),
            glassHighlight = Color.argb(20, 255, 255, 255),
            foreground = Color.parseColor("#F2F2F5"),
            secondaryForeground = Color.parseColor("#A0A0AB"),
            mutedForeground = Color.parseColor("#737380"),
            primary = Color.parseColor("#2F71E3"),
            primaryForeground = Color.WHITE,
            success = Color.parseColor("#7AAE66"),
            warning = Color.parseColor("#E8975F"),
            error = Color.parseColor("#DE5555"),
            link = Color.parseColor("#6A9FCB"),
            syntaxBg = Color.parseColor("#111114")
        )

        // Authentic Classic Dark (#101010) tokens
        val CLASSIC_DARK = AgyPalette(
            isDark = true,
            shell = Color.parseColor("#0A0A0A"),
            background = Color.parseColor("#101010"),
            sidebar = Color.parseColor("#151515"),
            muted = Color.parseColor("#151515"),
            card = Color.parseColor("#191919"),
            secondary = Color.parseColor("#272727"),
            border = Color.parseColor("#1F1F1F"),
            cardBorder = Color.parseColor("#252525"),
            cardEdge = Color.argb(23, 255, 255, 255),
            glassBg = Color.argb(224, 25, 25, 25),
            glassBorder = Color.argb(22, 255, 255, 255),
            glassHighlight = Color.argb(16, 255, 255, 255),
            foreground = Color.parseColor("#E6E6EA"),
            secondaryForeground = Color.parseColor("#9D9D9D"),
            mutedForeground = Color.parseColor("#75757C"),
            primary = Color.parseColor("#2F71E3"),
            primaryForeground = Color.WHITE,
            success = Color.parseColor("#7AAE66"),
            warning = Color.parseColor("#E8975F"),
            error = Color.parseColor("#DE5555"),
            link = Color.parseColor("#6A9FCB"),
            syntaxBg = Color.parseColor("#141414")
        )

        // Authentic Antigravity Light tokens
        val LIGHT = AgyPalette(
            isDark = false,
            shell = Color.parseColor("#EEEEF2"),
            background = Color.parseColor("#FFFFFF"),
            sidebar = Color.parseColor("#F5F5F7"),
            muted = Color.parseColor("#F7F7F9"),
            card = Color.parseColor("#FFFFFF"),
            secondary = Color.parseColor("#F1F2F5"),
            border = Color.parseColor("#E4E4E7"),
            cardBorder = Color.parseColor("#E4E4E7"),
            cardEdge = Color.argb(24, 0, 0, 0),
            glassBg = Color.argb(232, 255, 255, 255),
            glassBorder = Color.argb(24, 10, 10, 12),
            glassHighlight = Color.argb(230, 255, 255, 255),
            foreground = Color.parseColor("#0A0A0C"),
            secondaryForeground = Color.parseColor("#52525B"),
            mutedForeground = Color.parseColor("#71717A"),
            primary = Color.parseColor("#2F71E3"),
            primaryForeground = Color.WHITE,
            success = Color.parseColor("#4D8B3B"),
            warning = Color.parseColor("#C66B2B"),
            error = Color.parseColor("#C93D3D"),
            link = Color.parseColor("#2F71E3"),
            syntaxBg = Color.parseColor("#F6F6F8")
        )

        fun resolve(context: Context): AgyPalette = fromSnapshot(HubThemeSnapshot.load(context))

        fun fromSnapshot(snap: HubThemeSnapshot?): AgyPalette {
            if (snap == null) return ONYX_DARK
            val base = if (!snap.isDark) {
                LIGHT
            } else {
                // Distinguish Onyx (#070708) vs Classic Dark (#101010+) cleanly by surface brightness
                val avg = (Color.red(snap.surfaceBg) + Color.green(snap.surfaceBg) + Color.blue(snap.surfaceBg)) / 3
                if (avg >= 14) CLASSIC_DARK else ONYX_DARK
            }

            // Preserve the live Hub accent color when usable, and subtly harmonize surface tint
            val accent = snap.accentColor
            val primaryFg = if (isDarkColor(accent)) Color.WHITE else Color.parseColor("#0A0A0C")

            val bg = if (snap.isDark) {
                blend(base.background, snap.surfaceBg, 0.35f)
            } else {
                blend(base.background, snap.surfaceBg, 0.40f)
            }
            val shell = if (snap.isDark) darken(bg, 0.30f) else blend(base.shell, snap.surfaceBg, 0.25f)
            val card = if (snap.isDark) {
                if (colorDist(snap.cardBg, bg) >= 14) blend(base.card, snap.cardBg, 0.45f) else base.card
            } else {
                base.card
            }
            val muted = if (snap.isDark) blend(bg, card, 0.65f) else base.muted
            val secondary = if (snap.isDark) lighten(card, 0.055f) else base.secondary
            val border = if (snap.isDark) blend(base.border, snap.borderColor, 0.30f) else base.border
            val cardBorder = if (snap.isDark) blend(base.cardBorder, snap.borderColor, 0.35f) else base.cardBorder

            return base.copy(
                shell = shell,
                background = bg,
                muted = muted,
                card = card,
                secondary = secondary,
                border = border,
                cardBorder = cardBorder,
                primary = accent,
                primaryForeground = primaryFg
            )
        }

        fun withAlpha(color: Int, frac: Float): Int {
            val a = (frac.coerceIn(0f, 1f) * 255f).roundToInt()
            return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
        }

        fun blend(base: Int, target: Int, ratio: Float): Int {
            val t = ratio.coerceIn(0f, 1f)
            val inv = 1f - t
            return Color.rgb(
                (Color.red(base) * inv + Color.red(target) * t).roundToInt().coerceIn(0, 255),
                (Color.green(base) * inv + Color.green(target) * t).roundToInt().coerceIn(0, 255),
                (Color.blue(base) * inv + Color.blue(target) * t).roundToInt().coerceIn(0, 255)
            )
        }

        private fun darken(color: Int, frac: Float): Int = blend(color, Color.BLACK, frac)
        private fun lighten(color: Int, frac: Float): Int = blend(color, Color.WHITE, frac)

        private fun isDarkColor(color: Int): Boolean {
            val lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0
            return lum < 0.54
        }

        private fun colorDist(a: Int, b: Int): Int =
            abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))
    }

    fun sheetBackgroundDrawable(dp: Float): Drawable {
        val topRadius = 24f * dp
        val radii = floatArrayOf(topRadius, topRadius, topRadius, topRadius, 0f, 0f, 0f, 0f)
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
            setColor(background)
            setStroke(strokePx, cardBorder)
        }
    }

    fun heroGlowDrawable(dp: Float): Drawable {
        val topRadius = 24f * dp
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                withAlpha(primary, if (isDark) 0.11f else 0.07f),
                Color.TRANSPARENT
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(topRadius, topRadius, topRadius, topRadius, 0f, 0f, 0f, 0f)
        }
    }

    /** Component #1: .agy-inset-shell */
    fun insetShellDrawable(dp: Float): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * dp
            setColor(shell)
            setStroke(strokePx, border)
        }
    }

    /** Component #1: .agy-inset-pane with crisp hairline inner rim */
    fun insetPaneDrawable(dp: Float): Drawable {
        val strokePx = (0.75f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * dp
            setColor(card)
            setStroke(strokePx, cardEdge)
        }
    }

    /** Component #4/#5: Elevated Antigravity card with crisp single hairline rim */
    fun sectionCardDrawable(dp: Float, expanded: Boolean = false): Drawable {
        val radius = 16f * dp
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val borderClr = if (expanded) {
            blend(cardBorder, primary, if (isDark) 0.34f else 0.36f)
        } else {
            cardBorder
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(card)
            setStroke(strokePx, borderClr)
        }
    }

    /** Component #12: Recessed metric / sub-panel tile (--muted) */
    fun mutedTileDrawable(dp: Float, radiusDp: Float = 11f): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(muted)
            setStroke(strokePx, border)
        }
        val ripple = withAlpha(foreground, if (isDark) 0.08f else 0.06f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Component #11: .agy-selection-pill dock container */
    fun selectionPillDockDrawable(dp: Float): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * dp
            setColor(card)
            setStroke(strokePx, cardBorder)
        }
    }

    /** Interactive item inside Selection Pill Dock */
    fun dockTileRippleDrawable(dp: Float): Drawable {
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * dp
            setColor(Color.WHITE)
        }
        val ripple = withAlpha(foreground, if (isDark) 0.09f else 0.07f)
        return RippleDrawable(ColorStateList.valueOf(ripple), null, mask)
    }

    /** Component #8: .agy-fastpick command filter bar */
    fun fastPickDrawable(dp: Float, focused: Boolean = false): Drawable {
        val strokePx = ((if (focused) 1.25f else 1f) * dp).roundToInt().coerceAtLeast(1)
        val strokeClr = if (focused) withAlpha(primary, 0.72f) else cardBorder
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * dp
            setColor(card)
            setStroke(strokePx, strokeClr)
        }
    }

    /** Component #10: .agy-sidebar-row */
    fun sidebarRowDrawable(dp: Float, active: Boolean): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val fill = if (active) {
            blend(card, primary, if (isDark) 0.14f else 0.10f)
        } else {
            muted
        }
        val stroke = if (active) {
            blend(cardBorder, primary, if (isDark) 0.36f else 0.34f)
        } else {
            border
        }
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = 11f * dp
            setColor(fill)
            setStroke(strokePx, stroke)
        }
        val ripple = withAlpha(if (active) primary else foreground, 0.10f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Component #11: Semantic status pill badge */
    fun statusPillDrawable(dp: Float, tintColor: Int, neutral: Boolean = false): Drawable {
        val strokePx = (0.75f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * dp
            if (neutral) {
                setColor(secondary)
                setStroke(strokePx, border)
            } else {
                setColor(withAlpha(tintColor, if (isDark) 0.16f else 0.12f))
                setStroke(strokePx, withAlpha(tintColor, if (isDark) 0.28f else 0.24f))
            }
        }
    }

    /** Icon container badge inside section headers */
    fun iconBadgeDrawable(dp: Float, active: Boolean = false): Drawable {
        val strokePx = (0.75f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 9f * dp
            setColor(if (active) withAlpha(primary, if (isDark) 0.16f else 0.12f) else muted)
            setStroke(strokePx, if (active) withAlpha(primary, 0.32f) else border)
        }
    }

    /** Header icon button (Search / Collapse All / Refresh) */
    fun headerIconButtonDrawable(dp: Float, active: Boolean = false): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * dp
            setColor(if (active) withAlpha(primary, 0.18f) else card)
            setStroke(strokePx, if (active) withAlpha(primary, 0.45f) else cardBorder)
        }
        val ripple = withAlpha(foreground, 0.10f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Secondary surface button (--secondary + --card-border) */
    fun secondaryButtonDrawable(dp: Float, radiusDp: Float = 11f, accented: Boolean = false): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val fill = if (accented) {
            blend(secondary, primary, if (isDark) 0.12f else 0.08f)
        } else {
            secondary
        }
        val stroke = if (accented) {
            blend(cardBorder, primary, if (isDark) 0.35f else 0.30f)
        } else {
            cardBorder
        }
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(fill)
            setStroke(strokePx, stroke)
        }
        val ripple = withAlpha(if (accented) primary else foreground, 0.12f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Primary CTA button (--primary) */
    fun primaryButtonDrawable(dp: Float, radiusDp: Float = 11f): Drawable {
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(primary)
        }
        val ripple = withAlpha(primaryForeground, 0.22f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Component #2: .surface-glass in-sheet toast pill */
    fun glassToastDrawable(dp: Float): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * dp
            setColor(glassBg)
            setStroke(strokePx, glassBorder)
        }
    }

    /** Dot drawable (status / unread ping halo) */
    fun ovalDrawable(color: Int): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    /** Pill drag handle */
    fun dragHandleDrawable(dp: Float): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f * dp
        setColor(withAlpha(foreground, if (isDark) 0.18f else 0.16f))
    }

    fun applyToSwitch(sw: Switch, subtleText: Boolean = false) {
        sw.setTextColor(if (subtleText) secondaryForeground else foreground)
        val checkedThumb = primary
        val uncheckedThumb = if (isDark) Color.parseColor("#C7C7D1") else Color.WHITE
        val checkedTrack = withAlpha(primary, if (isDark) 0.45f else 0.38f)
        val uncheckedTrack = if (isDark) Color.parseColor("#34343E") else Color.parseColor("#D4D4DC")
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(checkedThumb, uncheckedThumb))
        sw.trackTintList = ColorStateList(states, intArrayOf(checkedTrack, uncheckedTrack))
    }
}
