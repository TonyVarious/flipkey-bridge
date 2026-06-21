#pragma once

#include <furi.h>
#include <furi_hal_usb.h>
#include <furi_ble/profile_interface.h>
#include <bt/bt_service/bt.h>
#include <gui/gui.h>
#include <gui/view_port.h>
#include <input/input.h>

// ─── Protocol constants ───────────────────────────────────────────────────────
// Fixed-size (4 bytes) for CMD_KEY_* and CMD_CONSUMER_*:
//   [CMD][MODIFIER][KEYCODE_OR_CODE_LO][CODE_HI_OR_PAD]
// Variable for CMD_STRING:
//   [CMD][LENGTH][...utf8 bytes, LENGTH bytes total...]
// Fixed 1 byte for CMD_RELEASE_ALL.

#define CMD_KEY_DOWN        0x01  // hold key
#define CMD_KEY_UP          0x02  // release key
#define CMD_KEY_PRESS       0x03  // press + release
#define CMD_CONSUMER_DOWN   0x04  // hold media/consumer key
#define CMD_CONSUMER_UP     0x05  // release media/consumer key
#define CMD_CONSUMER_PRESS  0x06  // press + release media key
#define CMD_STRING          0x07  // type a UTF-8 string
#define CMD_RELEASE_ALL     0x08  // release every held key

#define BLE_BUFFER_SIZE     512   // BLE RX ring buffer

// Modifier byte bits (matches Android KeyEvent modifier encoding we define)
#define MOD_LCTRL   (1 << 0)
#define MOD_LSHIFT  (1 << 1)
#define MOD_LALT    (1 << 2)
#define MOD_LGUI    (1 << 3)  // Win / Cmd
#define MOD_RCTRL   (1 << 4)
#define MOD_RSHIFT  (1 << 5)
#define MOD_RALT    (1 << 6)
#define MOD_RGUI    (1 << 7)

// ─── App event types ──────────────────────────────────────────────────────────

typedef enum {
    AppEventTypeTick,
    AppEventTypeInput,
    AppEventTypeBleData,
} AppEventType;

typedef struct {
    AppEventType type;
    union {
        InputEvent input;
        struct {
            uint8_t* buf;
            uint16_t len;
        } ble;
    };
} AppEvent;

// ─── Debug / display state ────────────────────────────────────────────────────

#define LOG_LINES    5
#define LOG_LINE_LEN 40

typedef struct {
    char     lines[LOG_LINES][LOG_LINE_LEN];
    uint8_t  head;         // index where next line will be written (ring)
    uint8_t  count;        // total lines added, saturates at LOG_LINES
    char     last_key[36]; // human-readable name of last key sent
    uint32_t keys_sent;
} DebugLog;

// ─── Test mode entries (built-in key tester) ─────────────────────────────────

typedef enum {
    TestModeOff,
    TestModeActive,
} TestMode;

// ─── Application state ────────────────────────────────────────────────────────

typedef struct {
    Gui*              gui;
    ViewPort*         view_port;
    FuriMessageQueue* queue;
    FuriMutex*        mutex;

    DebugLog  dbg;
    bool      ble_connected;
    bool      usb_active;
    bool      running;

    // Self-test mode
    TestMode  test_mode;
    uint8_t   test_index;

    // BLE service + active serial profile handle
    Bt*                   bt;
    FuriHalBleProfileBase* ble_profile;

    // Saved USB config so we can restore on exit
    FuriHalUsbInterface* saved_usb;
} BleHidApp;
