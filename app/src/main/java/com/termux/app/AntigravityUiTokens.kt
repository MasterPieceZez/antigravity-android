package com.termux.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.Switch
import kotlin.math.roundToInt

/**
 * Authentic Antigravity UI monochrome neutral design tokens & drawable builders.
 * Strictly neutral grayscale surfaces (R == G == B, zero blue/purple/neon tint)
 * matching the real Antigravity mobile Hub UI across Dark and Light modes.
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
        // Pure Neutral Carbon Dark (zero blue/purple cast; R == G == B)
        val ONYX_DARK = AgyPalette(
            isDark = true,
            shell = Color.parseColor("#080808"),
            background = Color.parseColor("#0D0D0D"),
            sidebar = Color.parseColor("#111111"),
            muted = Color.parseColor("#121212"),
            card = Color.parseColor("#161616"),
            secondary = Color.parseColor("#212121"),
            border = Color.parseColor("#212121"),
            cardBorder = Color.parseColor("#272727"),
            cardEdge = Color.parseColor("#2B2B2B"),
            glassBg = Color.argb(242, 26, 26, 26),
            glassBorder = Color.parseColor("#343434"),
            glassHighlight = Color.argb(18, 255, 255, 255),
            foreground = Color.parseColor("#EFEFEF"),
            secondaryForeground = Color.parseColor("#9C9C9C"),
            mutedForeground = Color.parseColor("#6E6E6E"),
            primary = Color.parseColor("#EDEDED"),
            primaryForeground = Color.parseColor("#0D0D0D"),
            success = Color.parseColor("#73A962"),
            warning = Color.parseColor("#CC925A"),
            error = Color.parseColor("#C95C5C"),
            link = Color.parseColor("#D4D4D4"),
            syntaxBg = Color.parseColor("#111111")
        )

        // Pure Neutral Classic Dark (#101010)
        val CLASSIC_DARK = AgyPalette(
            isDark = true,
            shell = Color.parseColor("#0B0B0B"),
            background = Color.parseColor("#101010"),
            sidebar = Color.parseColor("#141414"),
            muted = Color.parseColor("#151515"),
            card = Color.parseColor("#1A1A1A"),
            secondary = Color.parseColor("#252525"),
            border = Color.parseColor("#242424"),
            cardBorder = Color.parseColor("#2B2B2B"),
            cardEdge = Color.parseColor("#303030"),
            glassBg = Color.argb(244, 30, 30, 30),
            glassBorder = Color.parseColor("#383838"),
            glassHighlight = Color.argb(16, 255, 255, 255),
            foreground = Color.parseColor("#EBEBEB"),
            secondaryForeground = Color.parseColor("#9A9A9A"),
            mutedForeground = Color.parseColor("#6E6E6E"),
            primary = Color.parseColor("#ECECEC"),
            primaryForeground = Color.parseColor("#101010"),
            success = Color.parseColor("#73A962"),
            warning = Color.parseColor("#CC925A"),
            error = Color.parseColor("#C95C5C"),
            link = Color.parseColor("#D0D0D0"),
            syntaxBg = Color.parseColor("#141414")
        )

        // Pure Neutral Light Paper
        val LIGHT = AgyPalette(
            isDark = false,
            shell = Color.parseColor("#F0F0F0"),
            background = Color.parseColor("#FFFFFF"),
            sidebar = Color.parseColor("#F7F7F7"),
            muted = Color.parseColor("#F4F4F4"),
            card = Color.parseColor("#FAFAFA"),
            secondary = Color.parseColor("#EBEBEB"),
            border = Color.parseColor("#E5E5E5"),
            cardBorder = Color.parseColor("#E0E0E0"),
            cardEdge = Color.parseColor("#DCDCDC"),
            glassBg = Color.argb(244, 252, 252, 252),
            glassBorder = Color.parseColor("#D8D8D8"),
            glassHighlight = Color.argb(230, 255, 255, 255),
            foreground = Color.parseColor("#111111"),
            secondaryForeground = Color.parseColor("#5C5C5C"),
            mutedForeground = Color.parseColor("#888888"),
            primary = Color.parseColor("#171717"),
            primaryForeground = Color.WHITE,
            success = Color.parseColor("#4B873A"),
            warning = Color.parseColor("#B5692B"),
            error = Color.parseColor("#BA3D3D"),
            link = Color.parseColor("#262626"),
            syntaxBg = Color.parseColor("#F5F5F5")
        )

        fun resolve(context: Context): AgyPalette = fromSnapshot(HubThemeSnapshot.load(context))

        fun fromSnapshot(snap: HubThemeSnapshot?): AgyPalette {
            if (snap == null) return ONYX_DARK
            if (!snap.isDark) return LIGHT
            val avg = (Color.red(snap.surfaceBg) + Color.green(snap.surfaceBg) + Color.blue(snap.surfaceBg)) / 3
            return if (avg >= 18) CLASSIC_DARK else ONYX_DARK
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
    }

    fun sheetBackgroundDrawable(dp: Float): Drawable {
        val topRadius = 22f * dp
        val radii = floatArrayOf(topRadius, topRadius, topRadius, topRadius, 0f, 0f, 0f, 0f)
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
            setColor(background)
            setStroke(strokePx, cardBorder)
        }
    }

    /** Component #1: .agy-inset-shell */
    fun insetShellDrawable(dp: Float): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 15f * dp
            setColor(shell)
            setStroke(strokePx, border)
        }
    }

    /** Component #1: .agy-inset-pane */
    fun insetPaneDrawable(dp: Float): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 11f * dp
            setColor(card)
            setStroke(strokePx, border)
        }
    }

    /** Clean neutral card (no colored glow or double outlines) */
    fun sectionCardDrawable(dp: Float, expanded: Boolean = false): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val borderClr = if (expanded) {
            if (isDark) Color.parseColor("#353535") else Color.parseColor("#C8C8C8")
        } else {
            border
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * dp
            setColor(card)
            setStroke(strokePx, borderClr)
        }
    }

    /** Flat recessed metric / sub-panel tile (surface contrast, zero border soup) */
    fun flatMutedTileDrawable(dp: Float, radiusDp: Float = 10f): Drawable {
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(muted)
        }
        val ripple = withAlpha(foreground, if (isDark) 0.07f else 0.05f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Interactive selector row tile */
    fun mutedTileDrawable(dp: Float, radiusDp: Float = 10f): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(muted)
            setStroke(strokePx, border)
        }
        val ripple = withAlpha(foreground, if (isDark) 0.07f else 0.05f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Component #11: .agy-selection-pill dock container */
    fun selectionPillDockDrawable(dp: Float): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * dp
            setColor(card)
            setStroke(strokePx, border)
        }
    }

    fun dockTileRippleDrawable(dp: Float): Drawable {
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * dp
            setColor(Color.WHITE)
        }
        val ripple = withAlpha(foreground, if (isDark) 0.08f else 0.06f)
        return RippleDrawable(ColorStateList.valueOf(ripple), null, mask)
    }

    /** Component #8: .agy-fastpick command filter bar (elevated clean drop shadow without bright stroke for search bar) */
    fun fastPickDrawable(dp: Float, focused: Boolean = false, elevated: Boolean = false): Drawable {
        if (elevated) {
            return GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f * dp
                setColor(
                    when {
                        isDark && focused -> Color.parseColor("#222222")
                        isDark -> Color.parseColor("#1A1A1A")
                        else -> Color.WHITE
                    }
                )
            }
        }
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val strokeClr = if (focused) {
            if (isDark) Color.parseColor("#4A4A4A") else Color.parseColor("#9A9A9A")
        } else {
            cardBorder
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * dp
            setColor(muted)
            setStroke(strokePx, strokeClr)
        }
    }

    fun applyFastPickElevation(view: View, dp: Float, focused: Boolean = false) {
        val elevDp = if (focused) 8f else 5f
        view.elevation = elevDp * dp
        view.outlineProvider = ViewOutlineProvider.BACKGROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val shadowColor = if (isDark) {
                Color.argb(if (focused) 220 else 185, 0, 0, 0)
            } else {
                Color.argb(if (focused) 72 else 46, 0, 0, 0)
            }
            view.outlineAmbientShadowColor = shadowColor
            view.outlineSpotShadowColor = shadowColor
        }
    }

    /** Component #10: .agy-sidebar-row */
    fun sidebarRowDrawable(dp: Float, active: Boolean): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val fill = if (active) secondary else muted
        val stroke = if (active) {
            if (isDark) Color.parseColor("#3B3B3B") else Color.parseColor("#C5C5C5")
        } else {
            border
        }
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * dp
            setColor(fill)
            setStroke(strokePx, stroke)
        }
        val ripple = withAlpha(foreground, 0.08f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Compact semantic status pill (soft tint, zero neon stroke) */
    fun statusPillDrawable(dp: Float, tintColor: Int, neutral: Boolean = false): Drawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * dp
            if (neutral) {
                setColor(secondary)
            } else {
                setColor(withAlpha(tintColor, if (isDark) 0.14f else 0.11f))
            }
        }
    }

    /** Zoom / segmented pill chip (solid monochrome when selected, flat muted when unselected) */
    fun chipDrawable(dp: Float, selected: Boolean): Drawable {
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = 9f * dp
            setColor(if (selected) primary else secondary)
        }
        val ripple = withAlpha(if (selected) primaryForeground else foreground, 0.14f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Header icon button (Search / Collapse All) */
    fun headerIconButtonDrawable(dp: Float, active: Boolean = false): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * dp
            setColor(if (active) primary else card)
            if (!active) setStroke(strokePx, border)
        }
        val ripple = withAlpha(if (active) primaryForeground else foreground, 0.12f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Secondary surface button (--secondary, crisp neutral) */
    fun secondaryButtonDrawable(dp: Float, radiusDp: Float = 10f, emphasized: Boolean = false): Drawable {
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        val fill = if (emphasized) {
            if (isDark) Color.parseColor("#262626") else Color.parseColor("#E4E4E4")
        } else {
            secondary
        }
        val stroke = if (emphasized) {
            if (isDark) Color.parseColor("#383838") else Color.parseColor("#CCCCCC")
        } else {
            cardBorder
        }
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(fill)
            setStroke(strokePx, stroke)
        }
        val ripple = withAlpha(foreground, 0.10f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
    }

    /** Primary monochrome CTA button (crisp white on dark / obsidian on light) */
    fun primaryButtonDrawable(dp: Float, radiusDp: Float = 10f): Drawable {
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(primary)
        }
        val ripple = withAlpha(primaryForeground, 0.16f)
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

    fun ovalDrawable(color: Int): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    fun dragHandleDrawable(dp: Float): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f * dp
        setColor(if (isDark) Color.parseColor("#343434") else Color.parseColor("#CCCCCC"))
    }

    fun applyToSwitch(sw: Switch, subtleText: Boolean = false) {
        if (sw is AgySwitch) {
            sw.applyPalette(this, subtleText)
            return
        }
        sw.setTextColor(if (subtleText) secondaryForeground else foreground)
        val checkedThumb = if (isDark) Color.parseColor("#F5F5F5") else Color.parseColor("#141414")
        val uncheckedThumb = if (isDark) Color.parseColor("#8A8A8A") else Color.parseColor("#FFFFFF")
        val checkedTrack = if (isDark) Color.parseColor("#5A5A5A") else Color.parseColor("#9E9E9E")
        val uncheckedTrack = if (isDark) Color.parseColor("#2A2A2A") else Color.parseColor("#D4D4D4")
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(checkedThumb, uncheckedThumb))
        sw.trackTintList = ColorStateList(states, intArrayOf(checkedTrack, uncheckedTrack))
    }
}
