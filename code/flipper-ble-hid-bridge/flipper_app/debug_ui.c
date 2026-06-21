#include "debug_ui.h"
#include "key_mapper.h"
#include <gui/canvas.h>
#include <stdarg.h>
#include <stdio.h>
#include <string.h>

// ─── Rolling log append ───────────────────────────────────────────────────────

void dbg_log(DebugLog* log, const char* fmt, ...) {
    uint8_t idx = log->head % LOG_LINES;
    va_list args;
    va_start(args, fmt);
    vsnprintf(log->lines[idx], LOG_LINE_LEN, fmt, args);
    va_end(args);
    log->head++;
    if(log->count < LOG_LINES) log->count++;
}

// ─── Screen layout constants (pixels) ────────────────────────────────────────
// Flipper screen: 128 wide × 64 tall.
// FontPrimary baseline ~10px, FontSecondary baseline ~8px (6px glyphs).

#define TITLE_H     11   // height of inverted title bar
#define STATUS_Y    20   // baseline for status line
#define LASTKEY_Y   30   // baseline for "Last:" line
#define DIVIDER_Y   34   // horizontal divider y
#define LOG_START_Y 43   // baseline of first log line
#define LOG_STEP     9   // px between log baselines

// ─── Render ───────────────────────────────────────────────────────────────────

void debug_ui_render(Canvas* canvas, const BleHidApp* app) {
    canvas_clear(canvas);

    // ── Title bar (inverted) ──────────────────────────────────────────────────
    canvas_draw_box(canvas, 0, 0, 128, TITLE_H);
    canvas_set_color(canvas, ColorWhite);
    canvas_set_font(canvas, FontPrimary);
    canvas_draw_str(canvas, 2, 9, "BLE HID Bridge");
    canvas_set_color(canvas, ColorBlack);

    // ── Status line ──────────────────────────────────────────────────────────
    canvas_set_font(canvas, FontSecondary);

    // BLE indicator
    canvas_draw_str(canvas, 2, STATUS_Y, "BLE:");
    if(app->ble_connected) {
        canvas_draw_disc(canvas, 26, STATUS_Y - 4, 3);  // filled circle
    } else {
        canvas_draw_circle(canvas, 26, STATUS_Y - 4, 3); // hollow circle
    }

    // USB indicator
    canvas_draw_str(canvas, 34, STATUS_Y, "USB:");
    if(app->usb_active) {
        canvas_draw_disc(canvas, 58, STATUS_Y - 4, 3);
    } else {
        canvas_draw_circle(canvas, 58, STATUS_Y - 4, 3);
    }

    // Key counter
    char cnt[24];
    snprintf(cnt, sizeof(cnt), "Keys:%lu", (unsigned long)app->dbg.keys_sent);
    canvas_draw_str(canvas, 66, STATUS_Y, cnt);

    // ── Last key ─────────────────────────────────────────────────────────────
    canvas_draw_str(canvas, 2, LASTKEY_Y, "Last:");
    if(app->dbg.last_key[0]) {
        canvas_draw_str(canvas, 32, LASTKEY_Y, app->dbg.last_key);
    } else {
        canvas_draw_str(canvas, 32, LASTKEY_Y, "---");
    }

    // ── Divider ───────────────────────────────────────────────────────────────
    canvas_draw_line(canvas, 0, DIVIDER_Y, 127, DIVIDER_Y);

    // ── Test-mode overlay ─────────────────────────────────────────────────────
    if(app->test_mode == TestModeActive) {
        canvas_draw_str(canvas, 2, LOG_START_Y, "< TEST MODE >");
        const TestKey* tk = &TEST_KEYS[app->test_index];
        char tbuf[32];
        snprintf(tbuf, sizeof(tbuf), "  [%d/%d] %s", app->test_index + 1,
                 (int)TEST_KEY_COUNT, tk->label);
        canvas_draw_str(canvas, 2, LOG_START_Y + LOG_STEP, tbuf);
        canvas_draw_str(canvas, 2, LOG_START_Y + LOG_STEP * 2, "  OK=Send  Back=Exit");
        return;
    }

    // ── Rolling key log ───────────────────────────────────────────────────────
    // Show the most-recent LOG_LINES entries, oldest first on screen.
    uint8_t total = app->dbg.count < LOG_LINES ? app->dbg.count : LOG_LINES;
    // oldest stored index
    uint8_t oldest = (app->dbg.count >= LOG_LINES)
                         ? (app->dbg.head % LOG_LINES)
                         : 0;

    for(uint8_t i = 0; i < total; i++) {
        uint8_t idx = (oldest + i) % LOG_LINES;
        int py = LOG_START_Y + (int)i * LOG_STEP;
        if(py > 63) break;
        canvas_draw_str(canvas, 2, py, app->dbg.lines[idx]);
    }
}
