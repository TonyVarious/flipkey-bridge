package com.example.blehidbridge

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.example.blehidbridge.ble.BleManager
import com.example.blehidbridge.databinding.ActivityKeyboardBinding
import com.example.blehidbridge.hid.HidProtocol
import com.example.blehidbridge.hid.HidProtocol.MOD_LALT
import com.example.blehidbridge.hid.HidProtocol.MOD_LCTRL
import com.example.blehidbridge.hid.HidProtocol.MOD_LGUI
import com.example.blehidbridge.hid.HidProtocol.MOD_LSHIFT
import com.example.blehidbridge.hid.KeyMapper
import com.google.android.material.R as MdR
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors

class KeyboardActivity : AppCompatActivity(), BleManager.Listener {

    companion object {
        const val EXTRA_DEVICE_ADDRESS = "device_address"
        const val EXTRA_DEVICE_NAME    = "device_name"
    }

    private lateinit var binding: ActivityKeyboardBinding
    private lateinit var ble: BleManager

    private var keysSent: Long = 0
    private var mediaMode = false

    // 1 physical pixel in device pixels
    private val dp by lazy {
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1f, resources.displayMetrics).toInt()
    }

    // ── Material 3 theme colors (resolved once from the active theme) ───────────
    private fun attrColor(attr: Int, fallback: Int) = MaterialColors.getColor(this, attr, fallback)
    private val cOnSurface          by lazy { attrColor(MdR.attr.colorOnSurface, Color.WHITE) }
    private val cOutlineVariant     by lazy { attrColor(MdR.attr.colorOutlineVariant, Color.DKGRAY) }
    private val cPrimary            by lazy { attrColor(MdR.attr.colorPrimary, Color.CYAN) }
    private val cOnPrimary          by lazy { attrColor(MdR.attr.colorOnPrimary, Color.BLACK) }
    private val cPrimaryContainer   by lazy { attrColor(MdR.attr.colorPrimaryContainer, Color.DKGRAY) }
    private val cOnPrimaryContainer by lazy { attrColor(MdR.attr.colorOnPrimaryContainer, Color.WHITE) }
    private val cSurfaceContainerHigh by lazy { attrColor(MdR.attr.colorSurfaceContainerHigh, Color.DKGRAY) }
    private val keyCornerPx         by lazy { 12 * dp }

    // Square size for all grid / media buttons — adaptive to screen size AND orientation.
    //
    // Two constraints, take the smaller so keys stay square and fully on-screen:
    //   • Width:  6 columns must fit the screen width (grid padding + cluster gap + margins).
    //   • Height: the keyboard stacks 4 rows (F-row + 3 grid rows); budget half the screen
    //             height for them so they fit the toolbar's share (it scrolls if squeezed).
    // Sizing only by width (the old behaviour) blew keys up to ~390px in landscape, so the
    // four rows overflowed the short side and filled the whole screen. The dp clamp keeps
    // keys sensible on very small phones and very large tablets. The Activity is recreated
    // on rotation (no configChanges), so this recomputes for the current orientation.
    private val buttonSizePx by lazy {
        val dm = resources.displayMetrics
        val columns = 6
        val rows    = 4   // F-keys row + 3 grid rows

        val hChrome     = (8 + 10 + 4 * 6) * dp                  // grid padding + gap + per-button margins
        val widthBased  = (dm.widthPixels - hChrome) / columns

        // Keys live inside the scrollable toolbar, which gets the lower ~60% of the height
        // when the IME is closed. Budget half the screen height for the 4 rows so they fit
        // there without scrolling; if the IME opens and squeezes the space, the toolbar
        // scrolls instead of overflowing.
        val vMargins    = 4 * dp * rows                          // 2dp top + 2dp bottom per row
        val heightBased = (dm.heightPixels / 2 - vMargins) / rows

        minOf(widthBased, heightBased).coerceIn(40 * dp, 88 * dp)
    }

    // ── Sticky modifier state ─────────────────────────────────────────────────

    private var activeModifiers = 0
    private val modButtons = mutableMapOf<Int, MaterialButton>()

    private fun toggleMod(bit: Int) {
        activeModifiers = activeModifiers xor bit
        updateModButtons()
    }

    private fun consumeModifiers(): Int {
        val m = activeModifiers
        if (m != 0) { activeModifiers = 0; updateModButtons() }
        return m
    }

    private fun updateModButtons() {
        modButtons.forEach { (bit, btn) ->
            val active = activeModifiers and bit != 0
            // Tint (not setBackgroundColor) so the rounded M3 shape is preserved.
            btn.backgroundTintList =
                ColorStateList.valueOf(if (active) cPrimary else Color.TRANSPARENT)
            btn.setTextColor(if (active) cOnPrimary else cOnSurface)
        }
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityKeyboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val deviceName = intent.getStringExtra(EXTRA_DEVICE_NAME) ?: "Flipper"
        title = deviceName

        ble = BleManager(applicationContext)
        ble.listener = this

        setupInputView()
        setupFKeys()
        setupKeyGrid()
        setupMediaPanel()
        setupModeSwitch()
        setupAdaptiveToolbar()

        binding.tapArea.setOnClickListener {
            binding.inputView.requestFocus()
            showKeyboard()
        }
        updateUi(BleManager.State.CONNECTING)
    }

    override fun onStart() {
        super.onStart()
        val address = intent.getStringExtra(EXTRA_DEVICE_ADDRESS) ?: return finish()
        val device  = getSystemService(BluetoothManager::class.java)
            ?.adapter?.getRemoteDevice(address) ?: return finish()
        ble.connect(device)
    }

    override fun onStop() {
        super.onStop()
        ble.disconnect()
    }

    // ── BLE listener ──────────────────────────────────────────────────────────

    override fun onStateChanged(state: BleManager.State) {
        updateUi(state)
        if (state == BleManager.State.CONNECTED) {
            binding.inputView.post {
                binding.inputView.requestFocus()
                showKeyboard()
            }
        }
    }

    // ── Input view ────────────────────────────────────────────────────────────

    private fun setupInputView() {
        binding.inputView.onText = { text ->
            val mod = consumeModifiers()
            if (mod != 0) {
                // A sticky modifier is armed → the user wants a hotkey (Ctrl+C, etc.).
                // Soft keyboards deliver letters/digits as text, not KeyEvents, so we
                // translate each character into a modified key press here. Without this
                // the modifier is lost and only the bare character reaches the PC.
                sendModifiedText(text, mod)
            } else {
                send(HidProtocol.typeString(text), "\"${text.take(12)}\"")
            }
        }
        binding.inputView.onBackspace = { count ->
            val mod = consumeModifiers()
            repeat(count) { send(HidProtocol.keyPress(0x2A, mod), "BKSP") }
        }
        binding.inputView.onKeyEvent = { event -> handleKeyEvent(event) }
    }

    // ── F-keys row ────────────────────────────────────────────────────────────

    private fun setupFKeys() {
        for (i in 1..12) {
            val code = 0x3A + (i - 1)
            binding.rowFkeys.addView(
                styledButton("F$i", 13f).also { btn ->
                    btn.layoutParams = LinearLayout.LayoutParams(buttonSizePx, buttonSizePx)
                        .apply { setMargins(2 * dp, 2 * dp, 2 * dp, 2 * dp) }
                    btn.setOnClickListener { sendToolKey(code, "F$i") }
                }
            )
        }
    }

    // ── Main key grid ─────────────────────────────────────────────────────────
    //
    // 3 rows × 6 columns  (left 3 + gap + right 3), all cells square.
    //
    // Row 1: [ESC][TAB][ ]      [HOME][DEL][PGUP]
    // Row 2: [SHIFT][INS][ ]    [END][ ↑][PGDN]
    // Row 3: [CTRL][ALT][WIN]   [ ←][ ↓][ →]
    //
    // Modifier tap  → sticky one-shot (green, clears after next key)
    // Modifier hold → sends combined modifier-only HID report immediately
    //                 (Win alone, Ctrl+Shift for language switch, etc.)

    private sealed class KeyDef {
        data class Reg(val label: String, val code: Int) : KeyDef()
        data class Mod(val label: String, val bit: Int)  : KeyDef()
        object Gap : KeyDef()
    }

    private fun setupKeyGrid() {
        val rows = listOf(
            listOf(
                KeyDef.Reg("ESC",  0x29), KeyDef.Reg("TAB",  0x2B), KeyDef.Gap,
                KeyDef.Reg("HOME", 0x4A), KeyDef.Reg("DEL",  0x4C), KeyDef.Reg("PGUP", 0x4B)
            ),
            listOf(
                KeyDef.Mod("SHIFT", MOD_LSHIFT), KeyDef.Reg("INS", 0x49), KeyDef.Gap,
                KeyDef.Reg("END", 0x4D), KeyDef.Reg("↑", 0x52), KeyDef.Reg("PGDN", 0x4E)
            ),
            listOf(
                KeyDef.Mod("CTRL", MOD_LCTRL), KeyDef.Mod("ALT", MOD_LALT), KeyDef.Mod("WIN", MOD_LGUI),
                KeyDef.Reg("←", 0x50), KeyDef.Reg("↓", 0x51), KeyDef.Reg("→", 0x4F)
            )
        )

        rows.forEach { row ->
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, buttonSizePx
                ).apply { setMargins(0, 2 * dp, 0, 2 * dp) }
            }

            val leftGroup = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3f)
            }
            val divider = View(this).apply {
                setBackgroundColor(cOutlineVariant)
                layoutParams = LinearLayout.LayoutParams(2 * dp, LinearLayout.LayoutParams.MATCH_PARENT)
                    .apply { setMargins(4 * dp, 0, 4 * dp, 0) }
            }
            val rightGroup = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3f)
            }

            row.take(3).forEach { def -> leftGroup.addView(makeGridKey(def)) }
            row.drop(3).forEach { def -> rightGroup.addView(makeGridKey(def)) }

            rowView.addView(leftGroup)
            rowView.addView(divider)
            rowView.addView(rightGroup)
            binding.keyGrid.addView(rowView)
        }
    }

    private fun makeGridKey(def: KeyDef): View = when (def) {
        is KeyDef.Gap -> View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        is KeyDef.Reg -> gridButton(def.label) { sendToolKey(def.code, def.label) }
        is KeyDef.Mod -> {
            val btn = gridButton(def.label) { toggleMod(def.bit) }
            modButtons[def.bit] = btn
            // Long press: send (armed mods | this mod) as a modifier-only HID report, clear all
            btn.setOnLongClickListener {
                val mod = activeModifiers or def.bit
                activeModifiers = 0
                updateModButtons()
                send(HidProtocol.keyPress(0, mod), modPrefix(mod).removeSuffix("+"))
                true
            }
            btn
        }
    }

    // ── Media panel ───────────────────────────────────────────────────────────
    //
    // Layout (4 columns, 3 rows):
    //   Row 1: [PREV] [PLAY] [NEXT] [STOP]
    //   Row 2: [VOL-] [MUTE] [VOL+] [    ]
    //   Row 3: [BRI-] [    ] [BRI+] [    ]
    //
    // HID Consumer Usage Page (0x0C) codes:
    //   Prev=0xB6, Play/Pause=0xCD, Next=0xB5, Stop=0xB7
    //   Vol-=0xEA, Mute=0xE2, Vol+=0xE9
    //   Bri-=0x70, Bri+=0x6F

    private fun setupMediaPanel() {
        data class MediaKey(val label: String, val code: Int)

        val rows = listOf(
            listOf(
                MediaKey("PREV", 0xB6), MediaKey("PLAY", 0xCD),
                MediaKey("NEXT", 0xB5), MediaKey("STOP", 0xB7)
            ),
            listOf(
                MediaKey("VOL-", 0xEA), MediaKey("MUTE", 0xE2),
                MediaKey("VOL+", 0xE9), null
            ),
            listOf(
                MediaKey("BRI-", 0x70), null,
                MediaKey("BRI+", 0x6F), null
            )
        )

        rows.forEach { row ->
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, buttonSizePx
                ).apply { setMargins(4 * dp, 2 * dp, 4 * dp, 2 * dp) }
            }
            row.forEach { key ->
                if (key == null) {
                    rowView.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                    })
                } else {
                    rowView.addView(gridButton(key.label) {
                        send(HidProtocol.consumerPress(key.code), key.label)
                    })
                }
            }
            binding.mediaPanel.addView(rowView)
        }
    }

    // ── Mode switch button ────────────────────────────────────────────────────

    private lateinit var modeSwitchBtn: MaterialButton

    private fun setupModeSwitch() {
        modeSwitchBtn = styledButton("🎵", 16f).also { btn ->
            val size = buttonSizePx
            val params = FrameLayout.LayoutParams(size, size).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(0, 0, 4 * dp, 4 * dp)
            }
            btn.layoutParams = params
            btn.backgroundTintList = ColorStateList.valueOf(cSurfaceContainerHigh)
            btn.setOnClickListener { toggleMediaMode() }
        }
        binding.tapArea.addView(modeSwitchBtn)
    }

    private fun toggleMediaMode() {
        mediaMode = !mediaMode
        binding.keyboardToolbar.visibility = if (mediaMode) View.GONE  else View.VISIBLE
        binding.mediaPanel.visibility      = if (mediaMode) View.VISIBLE else View.GONE
        modeSwitchBtn.text = if (mediaMode) "⌨" else "🎵"
        modeSwitchBtn.backgroundTintList = ColorStateList.valueOf(
            if (mediaMode) cPrimaryContainer else cSurfaceContainerHigh
        )
    }

    // ── Key event routing ─────────────────────────────────────────────────────

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && !KeyMapper.isModifierKey(event.keyCode)) {
            if (handleKeyEvent(event)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleKeyEvent(event: KeyEvent): Boolean {
        if (ble.state != BleManager.State.CONNECTED) return false

        // Consumer (media) keys carry their own meaning; leave any armed modifier
        // alone so a stray media key doesn't disarm a pending hotkey.
        val consumerCode = KeyMapper.consumerCode(event.keyCode)
        if (consumerCode != null) {
            val label = consumerLabel(event.keyCode)
            send(HidProtocol.consumerPress(consumerCode), label)
            return true
        }

        // Only consume the armed modifier once we know we can actually send the key —
        // otherwise an unmapped key would silently clear it.
        val hidKeycode = KeyMapper.hidKeycode(event.keyCode) ?: return false
        val extraMods  = consumeModifiers()
        val modifier   = KeyMapper.modifiers(event) or extraMods
        val label      = modPrefix(extraMods) + keyLabel(event, hidKeycode)
        send(HidProtocol.keyPress(hidKeycode, modifier), label)
        return true
    }

    // ── Send helpers ──────────────────────────────────────────────────────────

    private fun sendToolKey(hidCode: Int, label: String) {
        val mod = consumeModifiers()
        send(HidProtocol.keyPress(hidCode, mod), "${modPrefix(mod)}$label")
    }

    // Send committed text as a sequence of modified key presses (used for hotkeys
    // like Ctrl+C when a sticky modifier is armed). Characters with no HID
    // representation (emoji, non-Latin script) fall back to a plain string so the
    // keystroke isn't silently dropped.
    private fun sendModifiedText(text: String, mod: Int) {
        for (ch in text) {
            val hc = KeyMapper.hidForChar(ch)
            if (hc == null) {
                send(HidProtocol.typeString(ch.toString()), "\"$ch\"")
                continue
            }
            val m = if (hc.shift) mod or MOD_LSHIFT else mod
            send(HidProtocol.keyPress(hc.code, m), "${modPrefix(m)}${ch.uppercaseChar()}")
        }
    }

    private fun send(packet: ByteArray, label: String) {
        if (!ble.send(packet)) return
        keysSent++
        binding.tvLastKey.text  = "Last: $label"
        binding.tvKeyCount.text = "$keysSent keys"
    }

    // ── UI ────────────────────────────────────────────────────────────────────

    private fun updateUi(state: BleManager.State) {
        val (dot, text) = when (state) {
            BleManager.State.CONNECTING   -> ("⬤ " to "Connecting…")
            BleManager.State.CONNECTED    -> ("🟢 " to "Connected")
            BleManager.State.DISCONNECTED -> ("⭕ " to "Disconnected — go back to reconnect")
        }
        binding.tvStatus.text = "$dot$text"
        binding.tapArea.isEnabled = (state == BleManager.State.CONNECTED)
    }

    private fun showKeyboard() {
        getSystemService(InputMethodManager::class.java)
            .showSoftInput(binding.inputView, InputMethodManager.SHOW_IMPLICIT)
    }

    // Adapts the toolbar to the space available, reacting to BOTH orientation and the IME:
    //
    //   • Normally — portrait, or landscape with the IME closed — there's room, so the toolbar
    //     sits at its natural height pinned to the bottom and the "tap to type" hero fills the
    //     rest, with no scrolling. This is the original layout.
    //   • Only when a landscape window is squeezed by the open IME is the height too small for
    //     that: the hero collapses and the toolbar becomes a weighted, scrollable region so
    //     every key stays reachable instead of the rows blowing up / running off-screen.
    //
    // Driven from a global-layout listener so it updates live as the IME shows and hides. The
    // visible-frame delta is the reliable IME signal under windowSoftInputMode=adjustResize.
    private fun setupAdaptiveToolbar() {
        binding.root.viewTreeObserver.addOnGlobalLayoutListener { updateToolbarLayout() }
        updateToolbarLayout()
    }

    private fun updateToolbarLayout() {
        val root = binding.root
        val visible = Rect()
        root.getWindowVisibleDisplayFrame(visible)
        val rootHeight = root.rootView.height
        val imeOpen = rootHeight > 0 && (rootHeight - visible.bottom) > rootHeight * 0.15
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val constrained = landscape && imeOpen   // the only case short on height

        val tapTarget = if (constrained) View.GONE else View.VISIBLE
        if (binding.tapArea.visibility != tapTarget) binding.tapArea.visibility = tapTarget

        // Natural height (no scroll) when there's room; weighted + scrollable only when squeezed.
        val lp = binding.toolbarScroll.layoutParams as LinearLayout.LayoutParams
        val isWeighted = lp.height == 0
        if (constrained != isWeighted) {
            if (constrained) {
                lp.height = 0
                lp.weight = 1f
            } else {
                lp.height = LinearLayout.LayoutParams.WRAP_CONTENT
                lp.weight = 0f
            }
            binding.toolbarScroll.layoutParams = lp
        }
    }

    // ── Button factories ──────────────────────────────────────────────────────

    // Base styled button — no layoutParams set; callers add their own.
    private fun styledButton(label: String, textSp: Float = 13f): MaterialButton =
        MaterialButton(this, null, MdR.attr.materialButtonOutlinedStyle).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            setTextColor(cOnSurface)
            strokeColor = ColorStateList.valueOf(cOutlineVariant)
            // Tint keeps the rounded shape; setBackgroundColor would replace it with a flat rect.
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            cornerRadius  = keyCornerPx
            setPadding(0, 0, 0, 0)
            insetTop      = 0
            insetBottom   = 0
            minWidth      = 0
            minimumWidth  = 0
            minHeight     = 0
            minimumHeight = 0
        }

    // Square grid key: weight=1 horizontally, fixed height = buttonSizePx.
    private fun gridButton(label: String, onClick: () -> Unit): MaterialButton =
        styledButton(label).also { btn ->
            btn.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                .apply { setMargins(2 * dp, 2 * dp, 2 * dp, 2 * dp) }
            btn.setOnClickListener { onClick() }
        }

    // ── Label helpers ─────────────────────────────────────────────────────────

    private fun modPrefix(mod: Int) = buildString {
        if (mod and MOD_LCTRL  != 0) append("CTRL+")
        if (mod and MOD_LALT   != 0) append("ALT+")
        if (mod and MOD_LGUI   != 0) append("WIN+")
        if (mod and MOD_LSHIFT != 0) append("SHIFT+")
    }

    private fun keyLabel(event: KeyEvent, hidKeycode: Int): String {
        val sb = StringBuilder()
        if (event.isCtrlPressed)  sb.append("CTRL+")
        if (event.isAltPressed)   sb.append("ALT+")
        if (event.isMetaPressed)  sb.append("GUI+")
        if (event.isShiftPressed) sb.append("SHIFT+")
        sb.append(when (hidKeycode) {
            in 0x04..0x1D -> ('A' + (hidKeycode - 0x04)).toString()
            0x28 -> "ENTER"; 0x29 -> "ESC";  0x2A -> "BKSP"
            0x2B -> "TAB";   0x2C -> "SPACE"; 0x4C -> "DEL"
            in 0x3A..0x45 -> "F${hidKeycode - 0x3A + 1}"
            else -> "0x${hidKeycode.toString(16).uppercase()}"
        })
        return sb.toString()
    }

    private fun consumerLabel(keyCode: Int) = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP        -> "VOL+"
        KeyEvent.KEYCODE_VOLUME_DOWN      -> "VOL-"
        KeyEvent.KEYCODE_VOLUME_MUTE      -> "MUTE"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "PLAY"
        KeyEvent.KEYCODE_MEDIA_NEXT       -> "NEXT"
        KeyEvent.KEYCODE_MEDIA_PREVIOUS   -> "PREV"
        KeyEvent.KEYCODE_BRIGHTNESS_UP    -> "BRI+"
        KeyEvent.KEYCODE_BRIGHTNESS_DOWN  -> "BRI-"
        else -> "CON($keyCode)"
    }
}
