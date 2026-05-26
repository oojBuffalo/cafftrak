#include "button.h"
#include "profiles.h"
#include "weight.h"
#include "leds.h"

// Declared in main.cpp
extern QueueHandle_t bleEventQueue;

// ─────────────────────────────────────────
//  Static state
// ─────────────────────────────────────────
static volatile bool     isr_flag      = false;
static volatile uint32_t isr_time      = 0;
static bool              button_pressed = false;
static uint32_t          press_start    = 0;
static uint32_t          last_event_time = 0;
static bool              long_fired     = false;

// ─────────────────────────────────────────
//  ISR — minimal, IRAM-safe
// ─────────────────────────────────────────
static void IRAM_ATTR button_isr() {
    isr_flag = true;
    isr_time = millis();
}

// ─────────────────────────────────────────
//  Helpers
// ─────────────────────────────────────────

static void enqueue_event(BleEvent& evt) {
    xQueueSend(bleEventQueue, &evt, 0);
}

// ─────────────────────────────────────────
//  Public API
// ─────────────────────────────────────────

void button_init() {
    pinMode(BUTTON_PIN, INPUT_PULLUP);
    attachInterrupt(digitalPinToInterrupt(BUTTON_PIN), button_isr, FALLING);
    Serial.println("[button] Initialized on GPIO " + String(BUTTON_PIN));
}

void button_check() {
    uint32_t now = millis();
    bool pin_low = (digitalRead(BUTTON_PIN) == LOW);

    // ISR flag: new press detected
    if (isr_flag) {
        isr_flag = false;

        // Debounce check
        if (now - last_event_time < BUTTON_DEBOUNCE_MS) {
            return;
        }

        if (!button_pressed) {
            button_pressed = true;
            press_start = isr_time;
            long_fired = false;
        }
    }

    if (button_pressed) {
        uint32_t held = now - press_start;

        // Long press detection while still held
        if (pin_low && held >= LONG_PRESS_MS && !long_fired) {
            long_fired = true;
            last_event_time = now;

            // Long press: tare
            weight_tare();
            leds_trigger_tare_confirm();

            BleEvent evt;
            evt.type = BLE_EVT_STATUS;
            enqueue_event(evt);

            Serial.println("[button] Long press → tare");
        }

        // Release detection
        if (!pin_low) {
            if (!long_fired && held >= BUTTON_DEBOUNCE_MS) {
                // Short press: cycle profile (LED feedback handled by taskBleNotify)
                last_event_time = now;
                profiles_cycle_next();

                BleEvent evt;
                evt.type = BLE_EVT_ACTIVE_PROFILE;
                evt.data.profile_idx = profiles_get_active_index();
                enqueue_event(evt);

                Serial.printf("[button] Short press → profile %d\n", profiles_get_active_index());
            }

            button_pressed = false;
        }
    }
}
