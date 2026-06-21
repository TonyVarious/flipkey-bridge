#include "key_mapper.h"
#include "ble_hid_bridge.h"  // CMD_* and MOD_* constants
#include <furi.h>             // pulls in stdio / snprintf
#include <string.h>

// ─── Key name lookup ─────────────────────────────────────────────────────────

static const char* keycode_name(uint8_t kc) {
    if(kc >= HID_KEY_A && kc <= HID_KEY_Z) {
        // A–Z: offset from 'A'
        static char alpha[2] = {0, 0};
        alpha[0] = (char)('A' + (kc - HID_KEY_A));
        return alpha;
    }
    if(kc >= HID_KEY_1 && kc <= HID_KEY_0) {
        static char digit[2] = {0, 0};
        // 0x1E='1' … 0x26='9', 0x27='0'
        digit[0] = (kc == HID_KEY_0) ? '0' : (char)('1' + (kc - HID_KEY_1));
        return digit;
    }
    switch(kc) {
    case HID_KEY_ENTER:       return "ENTER";
    case HID_KEY_ESC:         return "ESC";
    case HID_KEY_BACKSPACE:   return "BKSP";
    case HID_KEY_TAB:         return "TAB";
    case HID_KEY_SPACE:       return "SPACE";
    case HID_KEY_CAPS_LOCK:   return "CAPS";
    case HID_KEY_F1:          return "F1";
    case HID_KEY_F2:          return "F2";
    case HID_KEY_F3:          return "F3";
    case HID_KEY_F4:          return "F4";
    case HID_KEY_F5:          return "F5";
    case HID_KEY_F6:          return "F6";
    case HID_KEY_F7:          return "F7";
    case HID_KEY_F8:          return "F8";
    case HID_KEY_F9:          return "F9";
    case HID_KEY_F10:         return "F10";
    case HID_KEY_F11:         return "F11";
    case HID_KEY_F12:         return "F12";
    case HID_KEY_F13:         return "F13";
    case HID_KEY_F14:         return "F14";
    case HID_KEY_F15:         return "F15";
    case HID_KEY_F16:         return "F16";
    case HID_KEY_F17:         return "F17";
    case HID_KEY_F18:         return "F18";
    case HID_KEY_F19:         return "F19";
    case HID_KEY_F20:         return "F20";
    case HID_KEY_F21:         return "F21";
    case HID_KEY_F22:         return "F22";
    case HID_KEY_F23:         return "F23";
    case HID_KEY_F24:         return "F24";
    case HID_KEY_PRINT_SCR:   return "PRTSC";
    case HID_KEY_SCROLL_LOCK: return "SCRLK";
    case HID_KEY_PAUSE:       return "PAUSE";
    case HID_KEY_INSERT:      return "INS";
    case HID_KEY_HOME:        return "HOME";
    case HID_KEY_PAGE_UP:     return "PGUP";
    case HID_KEY_DELETE:      return "DEL";
    case HID_KEY_END:         return "END";
    case HID_KEY_PAGE_DOWN:   return "PGDN";
    case HID_KEY_RIGHT:       return "→";
    case HID_KEY_LEFT:        return "←";
    case HID_KEY_DOWN:        return "↓";
    case HID_KEY_UP_ARROW:    return "↑";
    case HID_KEY_NUM_LOCK:    return "NUMLK";
    default: {
        static char hex[8];
        snprintf(hex, sizeof(hex), "0x%02X", kc);
        return hex;
    }
    }
}

void km_key_describe(uint8_t modifier, uint8_t keycode, char* buf, size_t buf_size) {
    buf[0] = '\0';
    size_t pos = 0;

#define APPEND(s) do { \
    size_t n = strlen(s); \
    if(pos + n < buf_size - 1) { memcpy(buf + pos, s, n); pos += n; buf[pos] = '\0'; } \
} while(0)

    if(modifier & MOD_LCTRL  || modifier & MOD_RCTRL)  APPEND("CTRL+");
    if(modifier & MOD_LALT   || modifier & MOD_RALT)   APPEND("ALT+");
    if(modifier & MOD_LGUI   || modifier & MOD_RGUI)   APPEND("GUI+");
    if(modifier & MOD_LSHIFT || modifier & MOD_RSHIFT) APPEND("SHIFT+");

    APPEND(keycode_name(keycode));
#undef APPEND
}

const char* km_consumer_name(uint16_t code) {
    switch(code) {
    case HID_CON_NEXT_TRACK:      return "NEXT";
    case HID_CON_PREV_TRACK:      return "PREV";
    case HID_CON_STOP:            return "STOP";
    case HID_CON_PLAY_PAUSE:      return "PLAY";
    case HID_CON_MUTE:            return "MUTE";
    case HID_CON_VOLUME_UP:       return "VOL+";
    case HID_CON_VOLUME_DOWN:     return "VOL-";
    case HID_CON_BRIGHTNESS_UP:   return "BRI+";
    case HID_CON_BRIGHTNESS_DOWN: return "BRI-";
    case HID_CON_MEDIA_PLAYER:    return "MEDIA";
    case HID_CON_EMAIL:           return "EMAIL";
    case HID_CON_CALCULATOR:      return "CALC";
    case HID_CON_BROWSER:         return "WWW";
    case HID_CON_AC_SEARCH:       return "SRCH";
    case HID_CON_AC_HOME:         return "HOME";
    case HID_CON_AC_BACK:         return "BACK";
    case HID_CON_AC_FORWARD:      return "FWD";
    case HID_CON_AC_STOP:         return "STOP";
    case HID_CON_AC_REFRESH:      return "RFSH";
    default: {
        static char hex[8];
        snprintf(hex, sizeof(hex), "0x%04X", code);
        return hex;
    }
    }
}

// ─── Self-test table ─────────────────────────────────────────────────────────

const TestKey TEST_KEYS[] = {
    // label          cmd                 mod        code
    {"A",             CMD_KEY_PRESS,      0,         HID_KEY_A},
    {"ENTER",         CMD_KEY_PRESS,      0,         HID_KEY_ENTER},
    {"ESC",           CMD_KEY_PRESS,      0,         HID_KEY_ESC},
    {"TAB",           CMD_KEY_PRESS,      0,         HID_KEY_TAB},
    {"F1",            CMD_KEY_PRESS,      0,         HID_KEY_F1},
    {"F5",            CMD_KEY_PRESS,      0,         HID_KEY_F5},
    {"F12",           CMD_KEY_PRESS,      0,         HID_KEY_F12},
    {"CTRL+C",        CMD_KEY_PRESS,      MOD_LCTRL, HID_KEY_A + 2},  // C = A+2
    {"CTRL+Z",        CMD_KEY_PRESS,      MOD_LCTRL, HID_KEY_Z},
    {"ALT+F4",        CMD_KEY_PRESS,      MOD_LALT,  HID_KEY_F4},
    {"CTRL+ALT+DEL",  CMD_KEY_PRESS,      MOD_LCTRL|MOD_LALT, HID_KEY_DELETE},
    {"WIN",           CMD_KEY_PRESS,      MOD_LGUI,  0x00},
    {"VOL+",          CMD_CONSUMER_PRESS, 0,         HID_CON_VOLUME_UP},
    {"VOL-",          CMD_CONSUMER_PRESS, 0,         HID_CON_VOLUME_DOWN},
    {"MUTE",          CMD_CONSUMER_PRESS, 0,         HID_CON_MUTE},
    {"PLAY",          CMD_CONSUMER_PRESS, 0,         HID_CON_PLAY_PAUSE},
    {"NEXT",          CMD_CONSUMER_PRESS, 0,         HID_CON_NEXT_TRACK},
    {"PREV",          CMD_CONSUMER_PRESS, 0,         HID_CON_PREV_TRACK},
    {"BRI+",          CMD_CONSUMER_PRESS, 0,         HID_CON_BRIGHTNESS_UP},
    {"BRI-",          CMD_CONSUMER_PRESS, 0,         HID_CON_BRIGHTNESS_DOWN},
};

const uint8_t TEST_KEY_COUNT = sizeof(TEST_KEYS) / sizeof(TEST_KEYS[0]);
