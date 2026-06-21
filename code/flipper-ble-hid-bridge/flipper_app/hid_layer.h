#pragma once

#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>

// Initialise USB in HID mode and save the previous USB config.
// Returns false if the USB interface could not be switched.
bool hid_layer_init(void** saved_usb_config);

// Release all held keys, then restore the saved USB config.
void hid_layer_deinit(void* saved_usb_config);

// Returns true when the HID device is enumerated by the host.
bool hid_layer_usb_connected(void);

// ─── Keyboard ─────────────────────────────────────────────────────────────────
// modifier: bitmask from MOD_* constants in ble_hid_bridge.h
// keycode:  USB HID keyboard page code (0x04 = A … 0x73 = F24, etc.)

bool hid_key_down(uint8_t keycode, uint8_t modifier);
bool hid_key_up(uint8_t keycode, uint8_t modifier);
bool hid_key_press(uint8_t keycode, uint8_t modifier);  // down + up with short delay

// ─── Consumer / Media ─────────────────────────────────────────────────────────
// code: USB HID consumer page code (Volume Up = 0x00E9, etc.)

bool hid_consumer_down(uint16_t code);
bool hid_consumer_up(uint16_t code);
bool hid_consumer_press(uint16_t code);

// ─── Helpers ──────────────────────────────────────────────────────────────────

// Type a single ASCII character.  Returns false for unsupported chars.
bool hid_type_char(char c);

// Release every held keyboard key.
bool hid_release_all(void);
