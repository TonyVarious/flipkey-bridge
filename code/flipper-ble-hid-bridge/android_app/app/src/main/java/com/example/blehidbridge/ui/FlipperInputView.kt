package com.example.blehidbridge.ui

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo

/**
 * Invisible focus-holder that acts as the IME target.
 *
 * Callbacks fired on the main thread:
 *   onText(text)          — committed text (may be autocorrected)
 *   onBackspace(count)    — delete-surrounding / DEL key
 *   onKeyEvent(event)     — all other key-down events (Enter, F-keys, arrows, etc.)
 *
 * Letters typed on a soft keyboard are held in composing state until the IME
 * commits them (on space / punctuation / autocorrect).  Special keys (Enter,
 * Escape, arrows) flush the pending composing text first so the PC sees the
 * word before the action key.
 */
class FlipperInputView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onText: ((String) -> Unit)? = null
    var onBackspace: ((Int) -> Unit)? = null
    var onKeyEvent: ((KeyEvent) -> Boolean)? = null

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): BaseInputConnection {
        // NO_SUGGESTIONS makes the IME commit each character immediately instead of
        // holding a word in composing state. That matters for hotkeys: a letter tapped
        // while a modifier is armed must reach onText right away to become e.g. Ctrl+C.
        // It also stops autocorrect from rewriting the keystrokes forwarded to the PC.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        return FlipperInputConnection(this)
    }

    // ── InputConnection ───────────────────────────────────────────────────────

    private inner class FlipperInputConnection(view: View) : BaseInputConnection(view, true) {

        // Small shadow of what the IME thinks is in the field.
        // Kept just enough for composing-span tracking; we never show it.
        private val fakeEditable = SpannableStringBuilder()
        override fun getEditable(): Editable = fakeEditable

        // Committed text (autocorrect result or plain word) → send to PC.
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val str = text?.toString() ?: return true
            if (str.isNotEmpty()) onText?.invoke(str)
            fakeEditable.clear()
            return true
        }

        // IME deletes surrounding text (autocorrect / smart-backspace).
        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            if (beforeLength > 0) onBackspace?.invoke(beforeLength)
            val trim = minOf(beforeLength, fakeEditable.length)
            if (trim > 0) fakeEditable.delete(fakeEditable.length - trim, fakeEditable.length)
            return true
        }

        // Composing cancelled without commit → discard, send nothing.
        override fun finishComposingText(): Boolean {
            removeComposingSpans(fakeEditable)
            fakeEditable.clear()
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action != KeyEvent.ACTION_DOWN) return true
            // Flush any in-progress composing word before acting on the special key.
            flushComposing()
            if (event.keyCode == KeyEvent.KEYCODE_DEL) {
                onBackspace?.invoke(1)
                return true
            }
            return onKeyEvent?.invoke(event) ?: false
        }

        override fun performEditorAction(actionCode: Int): Boolean {
            flushComposing()
            onKeyEvent?.invoke(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            return true
        }

        // Send the composing word as-is (no autocorrect) then clear composing state.
        private fun flushComposing() {
            val start = getComposingSpanStart(fakeEditable)
            val end   = getComposingSpanEnd(fakeEditable)
            if (start >= 0 && end > start) {
                val word = fakeEditable.subSequence(start, end).toString()
                if (word.isNotEmpty()) onText?.invoke(word)
            }
            removeComposingSpans(fakeEditable)
            fakeEditable.clear()
        }
    }
}
