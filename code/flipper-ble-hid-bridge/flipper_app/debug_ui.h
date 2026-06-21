#pragma once

#include <gui/canvas.h>
#include "ble_hid_bridge.h"

// Append one line to the rolling debug log (thread-safe via caller's mutex).
void dbg_log(DebugLog* log, const char* fmt, ...);

// Render the full debug screen onto the canvas.
// Caller must hold the app mutex before calling this.
void debug_ui_render(Canvas* canvas, const BleHidApp* app);
