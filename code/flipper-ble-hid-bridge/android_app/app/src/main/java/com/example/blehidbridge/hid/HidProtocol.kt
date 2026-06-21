package com.example.blehidbridge.hid

object HidProtocol {

    // Command bytes — must match Flipper app protocol
    const val CMD_KEY_DOWN: Byte        = 0x01
    const val CMD_KEY_UP: Byte          = 0x02
    const val CMD_KEY_PRESS: Byte       = 0x03
    const val CMD_CONSUMER_DOWN: Byte   = 0x04
    const val CMD_CONSUMER_UP: Byte     = 0x05
    const val CMD_CONSUMER_PRESS: Byte  = 0x06
    const val CMD_STRING: Byte          = 0x07
    const val CMD_RELEASE_ALL: Byte     = 0x08

    // Modifier bitmask bits
    const val MOD_LCTRL: Int   = 1 shl 0
    const val MOD_LSHIFT: Int  = 1 shl 1
    const val MOD_LALT: Int    = 1 shl 2
    const val MOD_LGUI: Int    = 1 shl 3
    const val MOD_RCTRL: Int   = 1 shl 4
    const val MOD_RSHIFT: Int  = 1 shl 5
    const val MOD_RALT: Int    = 1 shl 6
    const val MOD_RGUI: Int    = 1 shl 7

    /** [CMD][modifier][keycode][0x00] */
    fun keyPress(keycode: Int, modifier: Int = 0): ByteArray =
        byteArrayOf(CMD_KEY_PRESS, modifier.toByte(), keycode.toByte(), 0x00)

    fun keyDown(keycode: Int, modifier: Int = 0): ByteArray =
        byteArrayOf(CMD_KEY_DOWN, modifier.toByte(), keycode.toByte(), 0x00)

    fun keyUp(keycode: Int, modifier: Int = 0): ByteArray =
        byteArrayOf(CMD_KEY_UP, modifier.toByte(), keycode.toByte(), 0x00)

    /** [CMD][0x00][code_lo][code_hi] */
    fun consumerPress(code: Int): ByteArray = byteArrayOf(
        CMD_CONSUMER_PRESS, 0x00,
        (code and 0xFF).toByte(),
        ((code shr 8) and 0xFF).toByte()
    )

    /** [CMD][length][utf8 bytes…]  (max 253 bytes of text) */
    fun typeString(text: String): ByteArray {
        val bytes = text.toByteArray(Charsets.UTF_8).take(253)
        return byteArrayOf(CMD_STRING, bytes.size.toByte()) + bytes.toByteArray()
    }

    fun releaseAll(): ByteArray = byteArrayOf(CMD_RELEASE_ALL)
}
