#include "hid_layer.h"
#include "ble_hid_bridge.h"  // MOD_* constants
#include <furi_hal_usb.h>
#include <furi_hal_usb_hid.h>  // KEY_MOD_* enum, hid_asciimap[], all furi_hal_hid_* functions

// ─── Modifier byte → Flipper HID modifier bits ───────────────────────────────
// Flipper stores modifiers in the high byte of the uint16_t HID event.
// KEY_MOD_LEFT_CTRL etc. are defined in <furi_hal_usb_hid.h>.

static uint16_t mod_to_hid(uint8_t m) {
    uint16_t r = 0;
    if(m & MOD_LCTRL)  r |= KEY_MOD_LEFT_CTRL;
    if(m & MOD_LSHIFT) r |= KEY_MOD_LEFT_SHIFT;
    if(m & MOD_LALT)   r |= KEY_MOD_LEFT_ALT;
    if(m & MOD_LGUI)   r |= KEY_MOD_LEFT_GUI;
    if(m & MOD_RCTRL)  r |= KEY_MOD_RIGHT_CTRL;
    if(m & MOD_RSHIFT) r |= KEY_MOD_RIGHT_SHIFT;
    if(m & MOD_RALT)   r |= KEY_MOD_RIGHT_ALT;
    if(m & MOD_RGUI)   r |= KEY_MOD_RIGHT_GUI;
    return r;
}

// ─── Init / deinit ────────────────────────────────────────────────────────────
// USB mode switch is blocked while the Flipper's RPC/CLI holds a lock.
// We unlock it ourselves, then restore both the config AND the lock on exit.

static bool usb_was_locked = false;

bool hid_layer_init(void** saved_usb_config) {
    *saved_usb_config = furi_hal_usb_get_config();

    usb_was_locked = furi_hal_usb_is_locked();
    if(usb_was_locked) {
        furi_hal_usb_unlock();
    }

    return furi_hal_usb_set_config(&usb_hid, NULL);
}

void hid_layer_deinit(void* saved_usb_config) {
    furi_hal_hid_kb_release_all();
    if(saved_usb_config) {
        furi_hal_usb_set_config((FuriHalUsbInterface*)saved_usb_config, NULL);
    }
    // Re-apply the lock if it was held before we took over
    if(usb_was_locked) {
        furi_hal_usb_lock();
    }
}

bool hid_layer_usb_connected(void) {
    return furi_hal_hid_is_connected();
}

// ─── Keyboard ─────────────────────────────────────────────────────────────────

bool hid_key_down(uint8_t keycode, uint8_t modifier) {
    return furi_hal_hid_kb_press(mod_to_hid(modifier) | keycode);
}

bool hid_key_up(uint8_t keycode, uint8_t modifier) {
    return furi_hal_hid_kb_release(mod_to_hid(modifier) | keycode);
}

bool hid_key_press(uint8_t keycode, uint8_t modifier) {
    uint16_t ev = mod_to_hid(modifier) | keycode;
    bool ok = furi_hal_hid_kb_press(ev);
    furi_delay_ms(12);
    ok &= furi_hal_hid_kb_release(ev);
    return ok;
}

// ─── Consumer / Media ─────────────────────────────────────────────────────────

bool hid_consumer_down(uint16_t code) {
    return furi_hal_hid_consumer_key_press(code);
}

bool hid_consumer_up(uint16_t code) {
    return furi_hal_hid_consumer_key_release(code);
}

bool hid_consumer_press(uint16_t code) {
    bool ok = furi_hal_hid_consumer_key_press(code);
    furi_delay_ms(12);
    ok &= furi_hal_hid_consumer_key_release(code);
    return ok;
}

// ─── Char helper ──────────────────────────────────────────────────────────────
// Delegate to the SDK's hid_asciimap[] table from <furi_hal_usb_hid.h>.
// Each entry is already a uint16_t event with modifier bits in the high byte.

bool hid_type_char(char c) {
    uint8_t idx = (uint8_t)c;
    if(idx >= sizeof(hid_asciimap) / sizeof(hid_asciimap[0])) return false;
    uint16_t ev = hid_asciimap[idx];
    if(ev == HID_KEYBOARD_NONE) return false;
    bool ok = furi_hal_hid_kb_press(ev);
    furi_delay_ms(5);
    ok &= furi_hal_hid_kb_release(ev);
    return ok;
}

bool hid_release_all(void) {
    return furi_hal_hid_kb_release_all();
}
