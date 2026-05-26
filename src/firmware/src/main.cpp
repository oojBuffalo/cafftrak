#include <Arduino.h>
#include <esp_task_wdt.h>
#include "config.h"

// Module headers
#include "weight.h"
#include "nfc.h"
#include "profiles.h"
#include "leds.h"
#include "ble_service.h"
#include "button.h"

// Inter-core BLE event queue (Core 1 producers → Core 0 consumer)
QueueHandle_t bleEventQueue;

// ─────────────────────────────────────────
//  FreeRTOS Task Functions
// ─────────────────────────────────────────

// Weight sampling task (Core 1, 10 Hz)
static void taskWeight(void* param) {
    uint32_t last_heartbeat = 0;
#ifdef DEV_MODE
    uint32_t last_dev_log = 0;
#endif

    esp_task_wdt_add(NULL);
    for (;;) {
        esp_task_wdt_reset();
        weight_update();

#ifdef DEV_MODE
        if (millis() - last_dev_log > DEV_WEIGHT_LOG_INTERVAL_MS) {
            Serial.printf("[dev] Weight: %.1f g | Drink: %s\n",
                          weight_get_grams(),
                          weight_is_drink_present() ? "present" : "absent");
            last_dev_log = millis();
        }
#endif

        // Heartbeat: if drink present and >1s since last heartbeat, force weight notification
        if (weight_is_drink_present() && (millis() - last_heartbeat > NOTIFY_HEARTBEAT_MS)) {
            BleEvent evt;
            evt.type = BLE_EVT_WEIGHT;
            evt.data.weight_g = weight_get_grams();
            if (xQueueSend(bleEventQueue, &evt, 0) != pdTRUE) {
                Serial.println("[WARN] BLE event queue full, heartbeat event dropped");
            }
            last_heartbeat = millis();
        }

        vTaskDelay(pdMS_TO_TICKS(WEIGHT_SAMPLE_INTERVAL_MS));
    }
}

// NFC polling task (Core 1, 4 Hz)
static void taskNfc(void* param) {
    esp_task_wdt_add(NULL);
    for (;;) {
        esp_task_wdt_reset();
        nfc_poll();
        vTaskDelay(pdMS_TO_TICKS(NFC_POLL_INTERVAL_MS));
    }
}

// LED refresh task (Core 1, 50 Hz)
static void taskLed(void* param) {
    esp_task_wdt_add(NULL);
    for (;;) {
        esp_task_wdt_reset();
        leds_update();
        vTaskDelay(pdMS_TO_TICKS(20));
    }
}

// Button state machine task (Core 1, 100 Hz)
static void taskButton(void* param) {
    esp_task_wdt_add(NULL);
    for (;;) {
        esp_task_wdt_reset();
        button_check();
        vTaskDelay(pdMS_TO_TICKS(10));
    }
}

// BLE notification dispatcher (Core 0, event-driven)
static void taskBleNotify(void* param) {
    esp_task_wdt_add(NULL);
    BleEvent evt;

    for (;;) {
        // Use timeout instead of portMAX_DELAY so watchdog can be reset
        BaseType_t received = xQueueReceive(bleEventQueue, &evt, pdMS_TO_TICKS(WDT_IDLE_CHECK_MS));
        esp_task_wdt_reset();

        if (received != pdTRUE) continue;  // timeout, no event — just reset WDT

        switch (evt.type) {
            case BLE_EVT_WEIGHT:
                ble_notify_weight(evt.data.weight_g);
                break;

            case BLE_EVT_SIP:
                ble_notify_sip(evt.data.sip.prof_idx,
                               evt.data.sip.timestamp,
                               evt.data.sip.delta_g);
                leds_trigger_sip_flash();
                break;

            case BLE_EVT_NFC_TAG:
                ble_notify_nfc_tag(evt.data.nfc.uid, evt.data.nfc.len);
                break;

            case BLE_EVT_STATUS:
                ble_notify_status(ble_build_status_bits());
                break;

            case BLE_EVT_ACTIVE_PROFILE:
                ble_notify_active_profile(evt.data.profile_idx);
                {
                    DrinkProfile* active = profiles_get_active();
                    leds_set_profile_color(active->color_rgb);
                    leds_trigger_profile_switch(active->color_rgb);
                    if (weight_is_drink_present()) {
                        leds_set_base_state(LED_STATE_TRACKING);
                    }
                }
                break;

            case BLE_EVT_CONNECTED: {
                ble_notify_status(ble_build_status_bits());
                ble_notify_active_profile(profiles_get_active_index());
                ble_notify_weight(weight_get_grams());

                if (weight_is_drink_present()) {
                    leds_set_base_state(LED_STATE_TRACKING);
                } else {
                    leds_set_base_state(LED_STATE_IDLE);
                }

                ble_flush_buffered_events();
                break;
            }

            case BLE_EVT_DISCONNECTED:
                leds_set_base_state(LED_STATE_BLE_DISCON);
                break;
        }
    }
}

// ─────────────────────────────────────────
//  Startup LED animation
// ─────────────────────────────────────────

static void startup_rainbow_sweep() {
    // Use LED custom mode to show a brief rainbow, then clear
    for (int frame = 0; frame < 25; frame++) {  // ~500ms at 20ms per frame
        leds_set_custom(0x03, 0, 0, 0, 200);  // Rainbow mode
        leds_update();
        delay(20);
    }
    leds_set_base_state(LED_STATE_BLE_DISCON);
}

// ─────────────────────────────────────────
//  Arduino setup() — Boot Sequence
// ─────────────────────────────────────────

void setup() {
    // 1. Serial
    Serial.begin(115200);
    delay(100);
    Serial.println();
    Serial.println("================================");
    Serial.printf("  CaffTrak Firmware %s\n", FW_VERSION);
    Serial.println("================================");

    // 2. Create inter-core event queue
    bleEventQueue = xQueueCreate(BLE_EVENT_QUEUE_DEPTH, sizeof(BleEvent));
    if (bleEventQueue == NULL) {
        Serial.println("[FATAL] Failed to create BLE event queue");
        ESP.restart();
    }

    // 2b. Initialize task watchdog
    esp_task_wdt_init(WDT_TIMEOUT_S, true);
    Serial.printf("[boot] Task watchdog enabled (%ds timeout)\n", WDT_TIMEOUT_S);

    // 3. Initialize modules (order matches FIRMWARE.md section 7)
    Serial.println("[boot] Initializing weight sensor...");
    weight_init();

    Serial.println("[boot] Initializing NFC reader...");
    nfc_init();

    Serial.println("[boot] Initializing LEDs...");
    leds_init();

    Serial.println("[boot] Initializing profiles...");
    profiles_init();

    Serial.println("[boot] Initializing button...");
    button_init();

    Serial.println("[boot] Initializing BLE...");
    ble_init();

    // 4. Create FreeRTOS tasks
    xTaskCreatePinnedToCore(taskWeight,    "weight",    TASK_WEIGHT_STACK,     NULL, TASK_WEIGHT_PRIORITY,     NULL, 1);
    xTaskCreatePinnedToCore(taskNfc,       "nfc",       TASK_NFC_STACK,        NULL, TASK_NFC_PRIORITY,        NULL, 1);
    xTaskCreatePinnedToCore(taskLed,       "led",       TASK_LED_STACK,        NULL, TASK_LED_PRIORITY,        NULL, 1);
    xTaskCreatePinnedToCore(taskButton,    "button",    TASK_BUTTON_STACK,     NULL, TASK_BUTTON_PRIORITY,     NULL, 1);
    xTaskCreatePinnedToCore(taskBleNotify, "bleNotify", TASK_BLE_NOTIFY_STACK, NULL, TASK_BLE_NOTIFY_PRIORITY, NULL, 0);

    // 5. Startup LED animation
    startup_rainbow_sweep();

    Serial.println("[boot] All systems initialized");
    Serial.println("[boot] CaffTrak firmware ready.");
}

// ─────────────────────────────────────────
//  Arduino loop() — empty, all work in tasks
// ─────────────────────────────────────────

void loop() {
    vTaskDelay(portMAX_DELAY);
}
