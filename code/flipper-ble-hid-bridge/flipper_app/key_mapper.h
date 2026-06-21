#pragma once

#include <stdint.h>
#include <stddef.h>

// ─── HID Keyboard page codes ─────────────────────────────────────────────────
// (subset; full list in USB HID Usage Tables 1.21, page 53)

#define HID_KEY_A           0x04
#define HID_KEY_Z           0x1D
#define HID_KEY_1           0x1E
#define HID_KEY_0           0x27
#define HID_KEY_ENTER       0x28
#define HID_KEY_ESC         0x29
#define HID_KEY_BACKSPACE   0x2A
#define HID_KEY_TAB         0x2B
#define HID_KEY_SPACE       0x2C
#define HID_KEY_CAPS_LOCK   0x39
#define HID_KEY_F1          0x3A
#define HID_KEY_F2          0x3B
#define HID_KEY_F3          0x3C
#define HID_KEY_F4          0x3D
#define HID_KEY_F5          0x3E
#define HID_KEY_F6          0x3F
#define HID_KEY_F7          0x40
#define HID_KEY_F8          0x41
#define HID_KEY_F9          0x42
#define HID_KEY_F10         0x43
#define HID_KEY_F11         0x44
#define HID_KEY_F12         0x45
#define HID_KEY_PRINT_SCR   0x46
#define HID_KEY_SCROLL_LOCK 0x47
#define HID_KEY_PAUSE       0x48
#define HID_KEY_INSERT      0x49
#define HID_KEY_HOME        0x4A
#define HID_KEY_PAGE_UP     0x4B
#define HID_KEY_DELETE      0x4C
#define HID_KEY_END         0x4D
#define HID_KEY_PAGE_DOWN   0x4E
#define HID_KEY_RIGHT       0x4F
#define HID_KEY_LEFT        0x50
#define HID_KEY_DOWN        0x51
#define HID_KEY_UP_ARROW    0x52
#define HID_KEY_NUM_LOCK    0x53
#define HID_KEY_F13         0x68
#define HID_KEY_F14         0x69
#define HID_KEY_F15         0x6A
#define HID_KEY_F16         0x6B
#define HID_KEY_F17         0x6C
#define HID_KEY_F18         0x6D
#define HID_KEY_F19         0x6E
#define HID_KEY_F20         0x6F
#define HID_KEY_F21         0x70
#define HID_KEY_F22         0x71
#define HID_KEY_F23         0x72
#define HID_KEY_F24         0x73

// ─── HID Consumer page codes ─────────────────────────────────────────────────

#define HID_CON_NEXT_TRACK      0x00B5
#define HID_CON_PREV_TRACK      0x00B6
#define HID_CON_STOP            0x00B7
#define HID_CON_PLAY_PAUSE      0x00CD
#define HID_CON_MUTE            0x00E2
#define HID_CON_VOLUME_UP       0x00E9
#define HID_CON_VOLUME_DOWN     0x00EA
#define HID_CON_BRIGHTNESS_UP   0x006F
#define HID_CON_BRIGHTNESS_DOWN 0x0070
#define HID_CON_MEDIA_PLAYER    0x0183
#define HID_CON_EMAIL           0x018A
#define HID_CON_CALCULATOR      0x0192
#define HID_CON_BROWSER         0x01B4
#define HID_CON_AC_SEARCH       0x0221
#define HID_CON_AC_HOME         0x0223
#define HID_CON_AC_BACK         0x0224
#define HID_CON_AC_FORWARD      0x0225
#define HID_CON_AC_STOP         0x0226
#define HID_CON_AC_REFRESH      0x0227

// ─── Name helpers (for debug display) ────────────────────────────────────────

// Fill buf with a human-readable description like "CTRL+F5" or "A".
// modifier is the raw protocol MOD_* bitmask; keycode is the HID page code.
void km_key_describe(uint8_t modifier, uint8_t keycode, char* buf, size_t buf_size);

// Return static string for a consumer key code, e.g. "VOL+" or "PLAY".
const char* km_consumer_name(uint16_t code);

// ─── Built-in self-test key table ────────────────────────────────────────────

typedef struct {
    const char* label;   // shown on screen
    uint8_t     cmd;     // CMD_KEY_PRESS or CMD_CONSUMER_PRESS
    uint8_t     modifier;
    uint16_t    code;    // keycode for keyboard, consumer code for media
} TestKey;

extern const TestKey TEST_KEYS[];
extern const uint8_t TEST_KEY_COUNT;
