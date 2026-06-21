package com.example.blehidbridge.hid

import android.view.KeyEvent

/**
 * Maps Android KeyEvent keycodes to USB HID keyboard page codes and
 * USB HID consumer page codes.
 */
object KeyMapper {

    // ── HID keyboard page codes ───────────────────────────────────────────────

    private val KEY_MAP: Map<Int, Int> = buildMap {
        // Letters  A-Z: Android KEYCODE_A=29 → HID 0x04, consecutive
        for (i in 0..25) put(KeyEvent.KEYCODE_A + i, 0x04 + i)

        // Digits:  Android KEYCODE_0=7, KEYCODE_1=8..KEYCODE_9=16
        put(KeyEvent.KEYCODE_0, 0x27)
        for (i in 1..9) put(KeyEvent.KEYCODE_0 + i, 0x1D + i) // 0x1E..0x26

        // Control keys
        put(KeyEvent.KEYCODE_ENTER,       0x28)
        put(KeyEvent.KEYCODE_ESCAPE,      0x29)
        put(KeyEvent.KEYCODE_DEL,         0x2A)  // Backspace
        put(KeyEvent.KEYCODE_TAB,         0x2B)
        put(KeyEvent.KEYCODE_SPACE,       0x2C)
        put(KeyEvent.KEYCODE_MINUS,       0x2D)
        put(KeyEvent.KEYCODE_EQUALS,      0x2E)
        put(KeyEvent.KEYCODE_LEFT_BRACKET,  0x2F)
        put(KeyEvent.KEYCODE_RIGHT_BRACKET, 0x30)
        put(KeyEvent.KEYCODE_BACKSLASH,   0x31)
        put(KeyEvent.KEYCODE_SEMICOLON,   0x33)
        put(KeyEvent.KEYCODE_APOSTROPHE,  0x34)
        put(KeyEvent.KEYCODE_GRAVE,       0x35)
        put(KeyEvent.KEYCODE_COMMA,       0x36)
        put(KeyEvent.KEYCODE_PERIOD,      0x37)
        put(KeyEvent.KEYCODE_SLASH,       0x38)
        put(KeyEvent.KEYCODE_CAPS_LOCK,   0x39)

        // F-keys  F1-F12: Android 131..142 → HID 0x3A..0x45
        for (i in 0..11) put(KeyEvent.KEYCODE_F1 + i, 0x3A + i)

        // Navigation
        put(KeyEvent.KEYCODE_SYSRQ,       0x46)  // Print Screen
        put(KeyEvent.KEYCODE_SCROLL_LOCK, 0x47)
        put(KeyEvent.KEYCODE_BREAK,       0x48)  // Pause/Break
        put(KeyEvent.KEYCODE_INSERT,      0x49)
        put(KeyEvent.KEYCODE_MOVE_HOME,   0x4A)
        put(KeyEvent.KEYCODE_PAGE_UP,     0x4B)
        put(KeyEvent.KEYCODE_FORWARD_DEL, 0x4C)  // Delete (forward)
        put(KeyEvent.KEYCODE_MOVE_END,    0x4D)
        put(KeyEvent.KEYCODE_PAGE_DOWN,   0x4E)
        put(KeyEvent.KEYCODE_DPAD_RIGHT,  0x4F)
        put(KeyEvent.KEYCODE_DPAD_LEFT,   0x50)
        put(KeyEvent.KEYCODE_DPAD_DOWN,   0x51)
        put(KeyEvent.KEYCODE_DPAD_UP,     0x52)
        put(KeyEvent.KEYCODE_NUM_LOCK,    0x53)

        // Numpad
        put(KeyEvent.KEYCODE_NUMPAD_DIVIDE,   0x54)
        put(KeyEvent.KEYCODE_NUMPAD_MULTIPLY, 0x55)
        put(KeyEvent.KEYCODE_NUMPAD_SUBTRACT, 0x56)
        put(KeyEvent.KEYCODE_NUMPAD_ADD,      0x57)
        put(KeyEvent.KEYCODE_NUMPAD_ENTER,    0x58)
        for (i in 1..9) put(KeyEvent.KEYCODE_NUMPAD_1 + (i - 1), 0x58 + i) // 0x59..0x61
        put(KeyEvent.KEYCODE_NUMPAD_0,        0x62)
        put(KeyEvent.KEYCODE_NUMPAD_DOT,      0x63)

        // Application / Menu key
        put(KeyEvent.KEYCODE_MENU,        0x65)
    }

    // ── HID consumer page codes ───────────────────────────────────────────────

    private val CONSUMER_MAP: Map<Int, Int> = mapOf(
        KeyEvent.KEYCODE_MEDIA_NEXT        to 0x00B5,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS    to 0x00B6,
        KeyEvent.KEYCODE_MEDIA_STOP        to 0x00B7,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE  to 0x00CD,
        KeyEvent.KEYCODE_VOLUME_MUTE       to 0x00E2,
        KeyEvent.KEYCODE_VOLUME_UP         to 0x00E9,
        KeyEvent.KEYCODE_VOLUME_DOWN       to 0x00EA,
        KeyEvent.KEYCODE_BRIGHTNESS_DOWN   to 0x006F,
        KeyEvent.KEYCODE_BRIGHTNESS_UP     to 0x0070,
        KeyEvent.KEYCODE_MEDIA_REWIND      to 0x00B4,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to 0x00B3,
    )

    // ── Public API ────────────────────────────────────────────────────────────

    /** HID keyboard page code, or null if this keycode has no keyboard mapping. */
    fun hidKeycode(androidKeycode: Int): Int? = KEY_MAP[androidKeycode]

    /** HID consumer page code, or null if this is not a consumer key. */
    fun consumerCode(androidKeycode: Int): Int? = CONSUMER_MAP[androidKeycode]

    /** A printable character resolved to a HID keyboard code plus whether Shift is needed. */
    data class HidChar(val code: Int, val shift: Boolean)

    /**
     * Maps a printable character to its US-layout HID keyboard code, noting whether
     * Shift is required to produce it. Used to turn committed text into key-combo
     * presses when a sticky modifier (Ctrl/Alt/Win) is armed — soft keyboards deliver
     * letters/digits as text, not as KeyEvents, so this is the only way Ctrl+C and
     * friends can carry their modifier.
     *
     * Returns null for characters with no single-key HID representation.
     */
    fun hidForChar(c: Char): HidChar? = when (c) {
        in 'a'..'z' -> HidChar(0x04 + (c - 'a'), false)
        in 'A'..'Z' -> HidChar(0x04 + (c - 'A'), true)
        in '1'..'9' -> HidChar(0x1E + (c - '1'), false)
        '0'  -> HidChar(0x27, false)
        ' '  -> HidChar(0x2C, false)
        '\n' -> HidChar(0x28, false)  // Enter
        '\t' -> HidChar(0x2B, false)  // Tab
        '-'  -> HidChar(0x2D, false);  '_' -> HidChar(0x2D, true)
        '='  -> HidChar(0x2E, false);  '+' -> HidChar(0x2E, true)
        '['  -> HidChar(0x2F, false);  '{' -> HidChar(0x2F, true)
        ']'  -> HidChar(0x30, false);  '}' -> HidChar(0x30, true)
        '\\' -> HidChar(0x31, false);  '|' -> HidChar(0x31, true)
        ';'  -> HidChar(0x33, false);  ':' -> HidChar(0x33, true)
        '\'' -> HidChar(0x34, false);  '"' -> HidChar(0x34, true)
        '`'  -> HidChar(0x35, false);  '~' -> HidChar(0x35, true)
        ','  -> HidChar(0x36, false);  '<' -> HidChar(0x36, true)
        '.'  -> HidChar(0x37, false);  '>' -> HidChar(0x37, true)
        '/'  -> HidChar(0x38, false);  '?' -> HidChar(0x38, true)
        '!'  -> HidChar(0x1E, true)
        '@'  -> HidChar(0x1F, true)
        '#'  -> HidChar(0x20, true)
        '$'  -> HidChar(0x21, true)
        '%'  -> HidChar(0x22, true)
        '^'  -> HidChar(0x23, true)
        '&'  -> HidChar(0x24, true)
        '*'  -> HidChar(0x25, true)
        '('  -> HidChar(0x26, true)
        ')'  -> HidChar(0x27, true)
        else -> null
    }

    /**
     * Builds the modifier byte from a KeyEvent's meta state.
     * Returns 0 if no modifiers are held.
     */
    fun modifiers(event: KeyEvent): Int {
        var mod = 0
        if (event.isCtrlPressed)  mod = mod or HidProtocol.MOD_LCTRL
        if (event.isShiftPressed) mod = mod or HidProtocol.MOD_LSHIFT
        if (event.isAltPressed)   mod = mod or HidProtocol.MOD_LALT
        if (event.isMetaPressed)  mod = mod or HidProtocol.MOD_LGUI
        return mod
    }

    /** True if the keycode is a standalone modifier key (Ctrl, Shift, Alt, Meta). */
    fun isModifierKey(keycode: Int): Boolean = keycode in MODIFIER_KEYCODES

    private val MODIFIER_KEYCODES = setOf(
        KeyEvent.KEYCODE_SHIFT_LEFT,  KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_CTRL_LEFT,   KeyEvent.KEYCODE_CTRL_RIGHT,
        KeyEvent.KEYCODE_ALT_LEFT,    KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_META_LEFT,   KeyEvent.KEYCODE_META_RIGHT,
    )
}
