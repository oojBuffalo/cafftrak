#include <Arduino.h>
#include "config.h"

// Module headers
#include "weight.h"
#include "nfc.h"
#include "profiles.h"
#include "leds.h"
#include "ble_service.h"
#include "button.h"

// Extra test APIs from test_weight.cpp (not in weight.h)
extern long weight_get_raw();
extern long weight_get_raw_avg();

// ─────────────────────────────────────────
//  Local timing overrides (faster than production config.h)
// ─────────────────────────────────────────
static const uint32_t TEST_WEIGHT_INTERVAL_MS = 50;   // 20 Hz (was 100ms / 10 Hz)
static const uint32_t TEST_HEARTBEAT_MS       = 250;  // 4x faster BLE heartbeat (was 1000ms)

// ─────────────────────────────────────────
//  Inter-core BLE event queue
// ─────────────────────────────────────────
QueueHandle_t bleEventQueue;

// ─────────────────────────────────────────
//  Serial mode toggle (used by test_button.cpp)
// ─────────────────────────────────────────
static volatile int serial_mode = 0;  // 0 = GENERAL, 1 = WEIGHT_FOCUS

void toggle_serial_mode() {
    serial_mode = !serial_mode;
}

int get_serial_mode() {
    return serial_mode;
}

// ─────────────────────────────────────────
//  Sip counters
// ─────────────────────────────────────────
static uint32_t sip_counts[MAX_PROFILES] = {0};
static uint32_t total_sips = 0;

// ─────────────────────────────────────────
//  Default profiles JSON
// ─────────────────────────────────────────
static const char* DEFAULT_TEST_PROFILES =
    "[{\"n\":\"Water\",\"c\":0.0,\"r\":17663,\"u\":\"\",\"l\":0},"
     "{\"n\":\"Coffee\",\"c\":0.4,\"r\":11145984,\"u\":\"\",\"l\":0},"
     "{\"n\":\"Tea\",\"c\":0.2,\"r\":14509568,\"u\":\"042EAFC9780000\",\"l\":7}]";

// ─────────────────────────────────────────
//  Serial command handler
// ─────────────────────────────────────────
static void process_serial_command() {
    if (!Serial.available()) return;

    String input = Serial.readStringUntil('\n');
    input.trim();
    if (input.length() == 0) return;

    if (input == "help") {
        Serial.println();
        Serial.println("=== Serial Commands ===");
        Serial.println("  tare       - Zero the scale");
        Serial.println("  status     - Print system state");
        Serial.println("  profile N  - Switch to profile N (0-2)");
        Serial.println("  mode       - Toggle serial output mode");
        Serial.println("  stats      - Show sip counters");
        Serial.println("  help       - Show this list");
        Serial.println();
    }
    else if (input == "tare") {
        weight_tare();
        leds_trigger_tare_confirm();
        Serial.println("[cmd] Tare complete");
    }
    else if (input == "status") {
        Serial.println();
        Serial.println("=== System Status ===");
        Serial.printf("  Drink:    %s\n", weight_is_drink_present() ? "PRESENT" : "absent");
        Serial.printf("  Profile:  %d (%s)\n", profiles_get_active_index(), profiles_get_active()->name);
        Serial.printf("  Raw:      %ld\n", weight_get_raw());
        Serial.printf("  AvgRaw:   %ld\n", weight_get_raw_avg());
        Serial.printf("  Cal:      %.1f g\n", weight_get_grams());
        Serial.printf("  BLE:      %s\n", ble_is_connected() ? "connected" : "disconnected");
        Serial.printf("  HX711:    %s\n", weight_has_error() ? "ERROR" : "ok");
        Serial.printf("  NFC:      %s\n", nfc_has_error() ? "ERROR" : "ok");
        Serial.printf("  Mode:     %s\n", serial_mode ? "WEIGHT_FOCUS" : "GENERAL");
        Serial.printf("  Sips:     %lu total\n", (unsigned long)total_sips);
        Serial.println();
    }
    else if (input.startsWith("profile ")) {
        int idx = input.substring(8).toInt();
        if (idx >= 0 && idx < profiles_get_count()) {
            profiles_set_active(idx);
            DrinkProfile* active = profiles_get_active();
            leds_trigger_profile_switch(active->color_rgb);
            leds_set_profile_color(active->color_rgb);

            BleEvent evt;
            evt.type = BLE_EVT_ACTIVE_PROFILE;
            evt.data.profile_idx = idx;
            xQueueSend(bleEventQueue, &evt, 0);

            Serial.printf("[cmd] Switched to profile %d (%s)\n", idx, active->name);
        } else {
            Serial.printf("[cmd] Invalid profile index (0-%d)\n", profiles_get_count() - 1);
        }
    }
    else if (input == "mode") {
        toggle_serial_mode();
        Serial.printf("[cmd] Serial mode: %s\n", serial_mode ? "WEIGHT_FOCUS" : "GENERAL");
    }
    else if (input == "stats") {
        Serial.println();
        Serial.println("=== Sip Stats ===");
        DrinkProfile* list = profiles_get_list();
        for (int i = 0; i < profiles_get_count(); i++) {
            Serial.printf("  %s: %lu sips\n", list[i].name, (unsigned long)sip_counts[i]);
        }
        Serial.printf("  Total: %lu sips\n", (unsigned long)total_sips);
        Serial.println();
    }
    else {
        Serial.printf("[cmd] Unknown command: '%s' (type 'help')\n", input.c_str());
    }
}

// ─────────────────────────────────────────
//  FreeRTOS Task Functions
// ─────────────────────────────────────────

// Weight sampling task (Core 1, 10 Hz)
static void taskWeight(void* param) {
    uint32_t last_heartbeat = 0;

    for (;;) {
        weight_update();

        // WEIGHT_FOCUS mode: print live readings every cycle
        if (serial_mode == 1) {
            Serial.printf("[weight] Raw: %ld | AvgRaw: %ld | Cal: %.1f g | Drink: %s | Stable: %s\n",
                          weight_get_raw(),
                          weight_get_raw_avg(),
                          weight_get_grams(),
                          weight_is_drink_present() ? "Y" : "N",
                          weight_has_error() ? "ERR" : "ok");
        }

        // Heartbeat: force weight notify if drink present and >1s since last
        if (weight_is_drink_present() && (millis() - last_heartbeat > TEST_HEARTBEAT_MS)) {
            BleEvent evt;
            evt.type = BLE_EVT_WEIGHT;
            evt.data.weight_g = weight_get_grams();
            xQueueSend(bleEventQueue, &evt, 0);
            last_heartbeat = millis();
        }

        vTaskDelay(pdMS_TO_TICKS(TEST_WEIGHT_INTERVAL_MS));
    }
}

// NFC polling task (Core 1, 4 Hz)
static void taskNfc(void* param) {
    for (;;) {
        nfc_poll();
        vTaskDelay(pdMS_TO_TICKS(NFC_POLL_INTERVAL_MS));
    }
}

// LED refresh task (Core 1, 50 Hz)
static void taskLed(void* param) {
    for (;;) {
        leds_update();
        vTaskDelay(pdMS_TO_TICKS(20));
    }
}

// Button state machine task (Core 1, 100 Hz)
static void taskButton(void* param) {
    for (;;) {
        button_check();
        vTaskDelay(pdMS_TO_TICKS(10));
    }
}

// Serial command handler task (Core 1, 20 Hz)
static void taskSerialCmd(void* param) {
    for (;;) {
        process_serial_command();
        vTaskDelay(pdMS_TO_TICKS(50));
    }
}

// BLE notification dispatcher (Core 0, event-driven)
static void taskBleNotify(void* param) {
    BleEvent evt;

    for (;;) {
        if (xQueueReceive(bleEventQueue, &evt, portMAX_DELAY) == pdTRUE) {
            switch (evt.type) {
                case BLE_EVT_WEIGHT:
                    ble_notify_weight(evt.data.weight_g);
                    break;

                case BLE_EVT_SIP: {
                    ble_notify_sip(evt.data.sip.prof_idx,
                                   evt.data.sip.timestamp,
                                   evt.data.sip.delta_g);
                    leds_trigger_sip_flash();

                    // Update sip counters
                    uint8_t pidx = evt.data.sip.prof_idx;
                    if (pidx < MAX_PROFILES) {
                        sip_counts[pidx]++;
                    }
                    total_sips++;

                    if (serial_mode == 0) {
                        DrinkProfile* p = profiles_get_active();
                        Serial.printf("[event] SIP: profile=%d (%s), delta=%.1fg | Total sips: %lu\n",
                                      pidx, p->name, evt.data.sip.delta_g,
                                      (unsigned long)total_sips);
                    }
                    break;
                }

                case BLE_EVT_NFC_TAG:
                    ble_notify_nfc_tag(evt.data.nfc.uid, evt.data.nfc.len);
                    if (serial_mode == 0) {
                        Serial.printf("[event] NFC tag: UID=");
                        for (uint8_t i = 0; i < evt.data.nfc.len; i++) {
                            Serial.printf("%02X", evt.data.nfc.uid[i]);
                        }
                        Serial.println();
                    }
                    break;

                case BLE_EVT_STATUS:
                    ble_notify_status(evt.data.status_bits);
                    if (serial_mode == 0) {
                        Serial.printf("[event] Status: drink=%s, cal=%s, err=%s\n",
                                      (evt.data.status_bits & 0x01) ? "Y" : "N",
                                      (evt.data.status_bits & 0x04) ? "Y" : "N",
                                      (evt.data.status_bits & 0x08) ? "Y" : "N");
                    }
                    break;

                case BLE_EVT_ACTIVE_PROFILE: {
                    ble_notify_active_profile(evt.data.profile_idx);
                    DrinkProfile* active = profiles_get_active();
                    leds_set_profile_color(active->color_rgb);
                    if (weight_is_drink_present()) {
                        leds_set_base_state(LED_STATE_TRACKING);
                    }
                    if (serial_mode == 0) {
                        Serial.printf("[event] Profile switched: %d (%s)\n",
                                      evt.data.profile_idx, active->name);
                    }
                    break;
                }

                case BLE_EVT_CONNECTED: {
                    uint8_t status = (weight_is_drink_present() ? 0x01 : 0)
                                   | (weight_has_error() ? 0x08 : 0);
                    ble_notify_status(status);
                    ble_notify_active_profile(profiles_get_active_index());
                    ble_notify_weight(weight_get_grams());

                    leds_set_base_state(LED_STATE_TRACKING);

                    ble_flush_buffered_events();

                    if (serial_mode == 0) {
                        Serial.println("[event] BLE client connected");
                    }
                    break;
                }

                case BLE_EVT_DISCONNECTED:
                    leds_set_base_state(LED_STATE_BLE_DISCON);
                    if (serial_mode == 0) {
                        Serial.println("[event] BLE client disconnected");
                    }
                    break;
            }
        }
    }
}

// ─────────────────────────────────────────
//  Startup LED animation
// ─────────────────────────────────────────

static void startup_rainbow_sweep() {
    for (int frame = 0; frame < 25; frame++) {
        leds_set_custom(0x03, 0, 0, 0, 200);
        leds_update();
        delay(20);
    }
    leds_set_base_state(LED_STATE_BLE_DISCON);
}

// ─────────────────────────────────────────
//  Boot diagnostics
// ─────────────────────────────────────────

static void print_diagnostics() {
    Serial.println();
    Serial.println("--- Boot Diagnostics ---");

    // HX711
    Serial.printf("  HX711:    %s\n", weight_has_error() ? "NOT READY" : "ready");

    // NFC
    Serial.printf("  NFC:      %s\n", nfc_has_error() ? "not detected" : "ready");

    // LEDs
    Serial.printf("  LEDs:     %d WS2812B on GPIO%d\n", NUM_LEDS, LED_DATA_PIN);

    // BLE
    Serial.printf("  BLE:      advertising as %s...\n", BLE_DEVICE_NAME_PREFIX);

    // Profiles
    DrinkProfile* list = profiles_get_list();
    Serial.printf("  Profiles: %d loaded (", profiles_get_count());
    for (int i = 0; i < profiles_get_count(); i++) {
        if (i > 0) Serial.print(", ");
        Serial.print(list[i].name);
    }
    Serial.println(")");

    Serial.println("------------------------");
    Serial.println();
}

// ─────────────────────────────────────────
//  Arduino setup()
// ─────────────────────────────────────────

void setup() {
    // 1. Serial
    Serial.begin(115200);
    delay(100);
    Serial.println();
    Serial.println("========================================");
    Serial.println("  CaffTrak System Test (test_all_local)");
    Serial.println("  Firmware " FW_VERSION);
    Serial.println("========================================");

    // 2. Event queue
    bleEventQueue = xQueueCreate(BLE_EVENT_QUEUE_DEPTH, sizeof(BleEvent));
    if (bleEventQueue == NULL) {
        Serial.println("[FATAL] Failed to create BLE event queue");
        ESP.restart();
    }

    // 3. Initialize modules
    Serial.println("[boot] Initializing weight sensor...");
    weight_init();

    Serial.println("[boot] Initializing NFC reader...");
    nfc_init();

    Serial.println("[boot] Initializing LEDs...");
    leds_init();

    Serial.println("[boot] Initializing profiles...");
    profiles_init();

    // 4. Load default test profiles (Water, Coffee, Tea)
    Serial.println("[boot] Loading test profiles (Water, Coffee, Tea)...");
    profiles_sync(DEFAULT_TEST_PROFILES);
    leds_set_profile_color(profiles_get_active()->color_rgb);

    Serial.println("[boot] Initializing button...");
    button_init();

    Serial.println("[boot] Initializing BLE...");
    ble_init();

    // 5. Boot diagnostics
    print_diagnostics();

    // 6. Create FreeRTOS tasks
    xTaskCreatePinnedToCore(taskWeight,    "weight",    TASK_WEIGHT_STACK,     NULL, TASK_WEIGHT_PRIORITY,     NULL, 1);
    xTaskCreatePinnedToCore(taskNfc,       "nfc",       TASK_NFC_STACK,        NULL, TASK_NFC_PRIORITY,        NULL, 1);
    xTaskCreatePinnedToCore(taskLed,       "led",       TASK_LED_STACK,        NULL, TASK_LED_PRIORITY,        NULL, 1);
    xTaskCreatePinnedToCore(taskButton,    "button",    4096,                  NULL, TASK_BUTTON_PRIORITY,     NULL, 1);
    xTaskCreatePinnedToCore(taskSerialCmd, "serialCmd", 4096,                  NULL, 1,                        NULL, 1);
    xTaskCreatePinnedToCore(taskBleNotify, "bleNotify", TASK_BLE_NOTIFY_STACK, NULL, TASK_BLE_NOTIFY_PRIORITY, NULL, 0);

    // 7. Startup animation
    startup_rainbow_sweep();

    // 8. Usage instructions
    Serial.println("=== Controls ===");
    Serial.println("  Short press:  Cycle drink profile");
    Serial.println("  Long press:   Tare (zero scale)");
    Serial.println("  Triple press: Toggle serial mode (GENERAL <-> WEIGHT_FOCUS)");
    Serial.println("  Serial:       Type 'help' for commands");
    Serial.println();
    Serial.println("[boot] System ready. Mode: GENERAL");
    Serial.println();
}

// ─────────────────────────────────────────
//  Arduino loop() — empty, all work in tasks
// ─────────────────────────────────────────

void loop() {
    vTaskDelay(portMAX_DELAY);
}
