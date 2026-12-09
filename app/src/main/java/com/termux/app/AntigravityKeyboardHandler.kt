package com.termux.app

import android.view.KeyEvent

/**
 * Hardware keyboard shortcut resolver for tablet / DeX / external keyboard users.
 */
object AntigravityKeyboardHandler {

    enum class ShortcutAction {
        OPEN_CONTROLS,
        TOGGLE_TERMINAL,
        RELOAD_UI,
        ZOOM_IN,
        ZOOM_OUT,
        ZOOM_RESET
    }

    fun resolveShortcut(
        keyCode: Int,
        isCtrlPressed: Boolean,
        isAltPressed: Boolean,
        isShiftPressed: Boolean,
        terminalVisible: Boolean
    ): ShortcutAction? {
        if (!isCtrlPressed || isAltPressed || isShiftPressed) return null

        // Ctrl + ` always toggles the embedded terminal, even when it is currently focused
        if (keyCode == KeyEvent.KEYCODE_GRAVE) {
            return ShortcutAction.TOGGLE_TERMINAL
        }

        // Do not intercept other Ctrl+ combos when the embedded terminal is open
        if (terminalVisible) return null

        return when (keyCode) {
            KeyEvent.KEYCODE_K -> ShortcutAction.OPEN_CONTROLS
            KeyEvent.KEYCODE_R -> ShortcutAction.RELOAD_UI
            KeyEvent.KEYCODE_EQUALS,
            KeyEvent.KEYCODE_PLUS,
            KeyEvent.KEYCODE_NUMPAD_ADD -> ShortcutAction.ZOOM_IN
            KeyEvent.KEYCODE_MINUS,
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> ShortcutAction.ZOOM_OUT
            KeyEvent.KEYCODE_0,
            KeyEvent.KEYCODE_NUMPAD_0 -> ShortcutAction.ZOOM_RESET
            else -> null
        }
    }
}
