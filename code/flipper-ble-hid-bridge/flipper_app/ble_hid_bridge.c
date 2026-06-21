#include "ble_hid_bridge.h"
#include "hid_layer.h"
#include "key_mapper.h"
#include "debug_ui.h"

#include <furi.h>
#include <furi_hal.h>
#include <furi_hal_usb.h>
#include <furi_hal_usb_hid.h>
#include <gui/gui.h>
#include <gui/view_port.h>
#include <input/input.h>

// BLE serial profile (firmware 1.4.3+)
#include <bt/bt_service/bt.h>
#include <profiles/serial_profile.h>
#include <services/serial_service.h>

#include <stdlib.h>
#include <string.h>
#include <stdio.h>

// ─── BLE status callback ──────────────────────────────────────────────────────
// Called from the BT service task when the connection state changes.

static void bt_status_callback(BtStatus status, void* ctx) {
    BleHidApp* app = ctx;
    bool connected = (status == BtStatusConnected);
    if(connected != app->ble_connected) {
        app->ble_connected = connected;
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        dbg_log(&app->dbg, connected ? "[BLE] Connected" : "[BLE] Disconnected");
        furi_mutex_release(app->mutex);
        view_port_update(app->view_port);
    }
}

// ─── BLE receive callback ─────────────────────────────────────────────────────
// Called from the BLE task — must not block.
// Returns number of bytes consumed (all of them).

static uint16_t ble_rx_callback(SerialServiceEvent event, void* ctx) {
    BleHidApp* app = ctx;

    if(event.event == SerialServiceEventTypesBleResetRequest) {
        // New-connection handshake: acknowledge and signal we're ready for data.
        ble_profile_serial_notify_buffer_is_empty(app->ble_profile);
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        dbg_log(&app->dbg, "[BLE] Ready");
        furi_mutex_release(app->mutex);
        view_port_update(app->view_port);
        return 0;
    }

    if(event.event != SerialServiceEventTypeDataReceived) return 0;
    if(!event.data.size || !event.data.buffer) return 0;

    uint8_t* buf = malloc(event.data.size);
    if(!buf) return 0;
    memcpy(buf, event.data.buffer, event.data.size);

    AppEvent e = {
        .type = AppEventTypeBleData,
        .ble  = {.buf = buf, .len = event.data.size},
    };
    if(furi_message_queue_put(app->queue, &e, 0) != FuriStatusOk) {
        free(buf);
    }
    return event.data.size;
}

// ─── Packet processing ────────────────────────────────────────────────────────

static void process_key_packet(BleHidApp* app, const uint8_t* pkt, uint16_t len) {
    if(len < 4) return;
    uint8_t cmd      = pkt[0];
    uint8_t modifier = pkt[1];
    uint8_t keycode  = pkt[2];
    bool    sent     = false;

    switch(cmd) {
    case CMD_KEY_DOWN:  sent = hid_key_down(keycode, modifier);  break;
    case CMD_KEY_UP:    sent = hid_key_up(keycode, modifier);    break;
    case CMD_KEY_PRESS: sent = hid_key_press(keycode, modifier); break;
    default: break;
    }

    if(sent) {
        char name[36];
        km_key_describe(modifier, keycode, name, sizeof(name));
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        snprintf(app->dbg.last_key, sizeof(app->dbg.last_key), "%s", name);
        app->dbg.keys_sent++;
        dbg_log(&app->dbg, "[K] %s", name);
        furi_mutex_release(app->mutex);
    }
}

static void process_consumer_packet(BleHidApp* app, const uint8_t* pkt, uint16_t len) {
    if(len < 4) return;
    uint8_t  cmd  = pkt[0];
    uint16_t code = (uint16_t)pkt[2] | ((uint16_t)pkt[3] << 8);
    bool     sent = false;

    switch(cmd) {
    case CMD_CONSUMER_DOWN:  sent = hid_consumer_down(code);  break;
    case CMD_CONSUMER_UP:    sent = hid_consumer_up(code);    break;
    case CMD_CONSUMER_PRESS: sent = hid_consumer_press(code); break;
    default: break;
    }

    if(sent) {
        const char* name = km_consumer_name(code);
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        snprintf(app->dbg.last_key, sizeof(app->dbg.last_key), "%s", name);
        app->dbg.keys_sent++;
        dbg_log(&app->dbg, "[M] %s", name);
        furi_mutex_release(app->mutex);
    }
}

static void process_string_packet(BleHidApp* app, const uint8_t* pkt, uint16_t len) {
    if(len < 2) return;
    uint8_t str_len = pkt[1];
    if(len < (uint16_t)(2 + str_len)) return;

    const char* str   = (const char*)(pkt + 2);
    uint32_t    typed = 0;
    for(uint8_t i = 0; i < str_len; i++) {
        if(hid_type_char(str[i])) typed++;
    }

    furi_mutex_acquire(app->mutex, FuriWaitForever);
    app->dbg.keys_sent += typed;
    snprintf(app->dbg.last_key, sizeof(app->dbg.last_key), "STR(%u)", str_len);
    dbg_log(&app->dbg, "[S] %u chars", (unsigned)str_len);
    furi_mutex_release(app->mutex);
}

static void process_ble_data(BleHidApp* app, const uint8_t* buf, uint16_t len) {
    if(!len) return;
    // Always log the received command so we can tell if BLE data arrives even when USB HID is off
    furi_mutex_acquire(app->mutex, FuriWaitForever);
    dbg_log(&app->dbg, "[R] cmd=0x%02X len=%u", buf[0], (unsigned)len);
    furi_mutex_release(app->mutex);
    switch(buf[0]) {
    case CMD_KEY_DOWN:
    case CMD_KEY_UP:
    case CMD_KEY_PRESS:
        process_key_packet(app, buf, len);
        break;
    case CMD_CONSUMER_DOWN:
    case CMD_CONSUMER_UP:
    case CMD_CONSUMER_PRESS:
        process_consumer_packet(app, buf, len);
        break;
    case CMD_STRING:
        process_string_packet(app, buf, len);
        break;
    case CMD_RELEASE_ALL:
        hid_release_all();
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        dbg_log(&app->dbg, "[!] Release all");
        furi_mutex_release(app->mutex);
        break;
    default:
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        dbg_log(&app->dbg, "[?] Unknown 0x%02X", buf[0]);
        furi_mutex_release(app->mutex);
        break;
    }
}

// ─── Self-test ────────────────────────────────────────────────────────────────

static void test_send_current(BleHidApp* app) {
    const TestKey* tk = &TEST_KEYS[app->test_index];
    bool sent = false;

    if(tk->cmd == CMD_KEY_PRESS) {
        sent = hid_key_press((uint8_t)tk->code, tk->modifier);
    } else if(tk->cmd == CMD_CONSUMER_PRESS) {
        sent = hid_consumer_press(tk->code);
    }

    if(sent) {
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        snprintf(app->dbg.last_key, sizeof(app->dbg.last_key), "%s", tk->label);
        app->dbg.keys_sent++;
        dbg_log(&app->dbg, "[T] %s", tk->label);
        furi_mutex_release(app->mutex);
    }
    view_port_update(app->view_port);
}

// ─── Input handling ───────────────────────────────────────────────────────────

static void handle_input(BleHidApp* app, const InputEvent* ev) {
    if(ev->type != InputTypeShort && ev->type != InputTypeRepeat) return;

    if(app->test_mode == TestModeOff) {
        if(ev->key == InputKeyOk && ev->type == InputTypeShort) {
            app->test_mode = TestModeActive;
            view_port_update(app->view_port);
        } else if(ev->key == InputKeyBack) {
            app->running = false;
        }
        return;
    }

    switch(ev->key) {
    case InputKeyLeft:
        app->test_index = (app->test_index == 0) ? TEST_KEY_COUNT - 1 : app->test_index - 1;
        break;
    case InputKeyRight:
        app->test_index = (app->test_index + 1) % TEST_KEY_COUNT;
        break;
    case InputKeyOk:
        test_send_current(app);
        return;
    case InputKeyBack:
        app->test_mode = TestModeOff;
        break;
    default:
        break;
    }
    view_port_update(app->view_port);
}

// ─── ViewPort callbacks ───────────────────────────────────────────────────────

static void vp_render(Canvas* canvas, void* ctx) {
    BleHidApp* app = ctx;
    if(furi_mutex_acquire(app->mutex, 25) != FuriStatusOk) return;
    debug_ui_render(canvas, app);
    furi_mutex_release(app->mutex);
}

static void vp_input(InputEvent* ev, void* ctx) {
    AppEvent e = {.type = AppEventTypeInput, .input = *ev};
    furi_message_queue_put(((BleHidApp*)ctx)->queue, &e, FuriWaitForever);
}

// ─── Tick: poll USB connection status ────────────────────────────────────────

static void tick_callback(void* ctx) {
    AppEvent e = {.type = AppEventTypeTick};
    furi_message_queue_put(((BleHidApp*)ctx)->queue, &e, 0);
}

// ─── Alloc / free ─────────────────────────────────────────────────────────────

static BleHidApp* app_alloc(void) {
    BleHidApp* app = malloc(sizeof(BleHidApp));
    memset(app, 0, sizeof(BleHidApp));

    app->queue     = furi_message_queue_alloc(24, sizeof(AppEvent));
    app->mutex     = furi_mutex_alloc(FuriMutexTypeNormal);
    app->gui       = furi_record_open(RECORD_GUI);
    app->view_port = view_port_alloc();
    app->running   = true;

    view_port_draw_callback_set(app->view_port, vp_render, app);
    view_port_input_callback_set(app->view_port, vp_input, app);
    gui_add_view_port(app->gui, app->view_port, GuiLayerFullscreen);

    return app;
}

static void app_free(BleHidApp* app) {
    gui_remove_view_port(app->gui, app->view_port);
    view_port_free(app->view_port);
    furi_record_close(RECORD_GUI);
    furi_mutex_free(app->mutex);
    furi_message_queue_free(app->queue);
    free(app);
}

// ─── Entry point ─────────────────────────────────────────────────────────────

int32_t ble_hid_bridge_app(void* p) {
    UNUSED(p);

    BleHidApp* app = app_alloc();

    // ── USB HID ───────────────────────────────────────────────────────────────
    if(!hid_layer_init((void**)&app->saved_usb)) {
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        dbg_log(&app->dbg, "[!] USB HID init failed");
        furi_mutex_release(app->mutex);
    } else {
        app->usb_active = true;
    }

    // ── BLE serial profile ────────────────────────────────────────────────────
    app->bt = furi_record_open(RECORD_BT);
    bt_set_status_changed_callback(app->bt, bt_status_callback, app);

    // Start serial profile (restarts BT stack — may take a moment)
    app->ble_profile = bt_profile_start(app->bt, ble_profile_serial, NULL);
    if(app->ble_profile) {
        // Disable RPC mode so the RPC service doesn't reclaim the callback.
        ble_profile_serial_set_rpc_active(app->ble_profile, false);
        ble_profile_serial_set_event_callback(
            app->ble_profile, BLE_BUFFER_SIZE, ble_rx_callback, app);
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        dbg_log(&app->dbg, "[BLE] Profile OK");
        furi_mutex_release(app->mutex);
    } else {
        furi_mutex_acquire(app->mutex, FuriWaitForever);
        dbg_log(&app->dbg, "[!] BLE profile failed");
        furi_mutex_release(app->mutex);
    }

    furi_mutex_acquire(app->mutex, FuriWaitForever);
    dbg_log(&app->dbg, "OK=TestMode  Back=Exit");
    furi_mutex_release(app->mutex);

    // Periodic tick for USB status refresh (~4 Hz)
    FuriTimer* tick = furi_timer_alloc(tick_callback, FuriTimerTypePeriodic, app);
    furi_timer_start(tick, 250);

    // ── Main event loop ───────────────────────────────────────────────────────
    AppEvent event;
    while(app->running) {
        if(furi_message_queue_get(app->queue, &event, 100) != FuriStatusOk) continue;

        switch(event.type) {
        case AppEventTypeTick: {
            bool usb_now = hid_layer_usb_connected();
            if(usb_now != app->usb_active) {
                app->usb_active = usb_now;
                view_port_update(app->view_port);
            }
            // The RPC service re-registers its callback on every new BLE connection,
            // overwriting ours.  Re-assert our callback every tick to win the race.
            if(app->ble_profile) {
                ble_profile_serial_set_rpc_active(app->ble_profile, false);
                ble_profile_serial_set_event_callback(
                    app->ble_profile, BLE_BUFFER_SIZE, ble_rx_callback, app);
            }
            break;
        }
        case AppEventTypeInput:
            handle_input(app, &event.input);
            break;
        case AppEventTypeBleData:
            process_ble_data(app, event.ble.buf, event.ble.len);
            free(event.ble.buf);
            // Flow control: tell the serial service we consumed the data and are ready for more
            if(app->ble_profile) {
                ble_profile_serial_notify_buffer_is_empty(app->ble_profile);
            }
            view_port_update(app->view_port);
            break;
        }
    }

    // ── Cleanup ───────────────────────────────────────────────────────────────
    furi_timer_stop(tick);
    furi_timer_free(tick);

    // Unregister BLE callbacks and restore default profile
    bt_set_status_changed_callback(app->bt, NULL, NULL);
    if(app->ble_profile) {
        ble_profile_serial_set_event_callback(app->ble_profile, 0, NULL, NULL);
    }
    bt_profile_restore_default(app->bt);
    furi_record_close(RECORD_BT);

    // Restore USB
    hid_layer_deinit(app->saved_usb);

    app_free(app);
    return 0;
}
