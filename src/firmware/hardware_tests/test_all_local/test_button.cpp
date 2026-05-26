#include "button.h"
#include "profiles.h"
#include "weight.h"
#include "leds.h"
#include "ble_service.h"

// Declared in main.cpp
extern QueueHandle_t bleEventQueue;
extern void toggle_serial_mode();
extern int  get_serial_mode();

// ─────────────────────────────────────────
//  Triple-press config
// ─────────────────────────────────────────
static const uint32_t MULTI_PRESS_WINDOW_MS = 600;

// ─────────────────────────────────────────
//  State
// ─────────────────────────────────────────
enum ButtonState {
    BTN_IDLE,
    BTN_PRESSED,
    BTN_COUNTING
};

static volatile bool     isr_flag          = false;
static volatile uint32_t isr_time          = 0;
static ButtonState       btn_state         = BTN_IDLE;
static uint32_t          press_start       = 0;
static uint32_t          last_event_time   = 0;
static bool              long_fired        = false;
static uint8_t           short_press_count = 0;

// ─────────────────────────────────────────
//  ISR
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

static void restore_led_state() {
    if (!ble_is_connected()) {
        leds_set_base_state(LED_STATE_BLE_DISCON);
    } else {
        leds_set_base_state(LED_STATE_TRACKING);
    }
}

static void handle_single_press() {
    profiles_cycle_next();

    DrinkProfile* active = profiles_get_active();
    leds_trigger_profile_switch(active->color_rgb);
    leds_set_profile_color(active->color_rgb);

    BleEvent evt;
    evt.type = BLE_EVT_ACTIVE_PROFILE;
    evt.data.profile_idx = profiles_get_active_index();
    enqueue_event(evt);

    Serial.printf("[button] Short press -> profile %d (%s)\n",
                  profiles_get_active_index(), active->name);
}

static void handle_triple_press() {
    toggle_serial_mode();
    int mode = get_serial_mode();

    if (mode == 1) {
        // Cyan flash for WEIGHT_FOCUS
        leds_set_custom(0x01, 0, 255, 255, 200);
        vTaskDelay(pdMS_TO_TICKS(300));
        restore_led_state();
        Serial.println();
        Serial.println("[mode] === WEIGHT FOCUS MODE ===");
        Serial.println("[mode] Raw | AvgRaw | Cal | Drink | Stable");
        Serial.println("[mode] Triple-press again to return to GENERAL");
        Serial.println();
    } else {
        // Magenta flash for GENERAL
        leds_set_custom(0x01, 255, 0, 255, 200);
        vTaskDelay(pdMS_TO_TICKS(300));
        restore_led_state();
        Serial.println();
        Serial.println("[mode] === GENERAL MODE ===");
        Serial.println("[mode] Verbose event logging active");
        Serial.println();
    }
}

// ─────────────────────────────────────────
//  Public API (button.h contract)
// ─────────────────────────────────────────

void button_init() {
    pinMode(BUTTON_PIN, INPUT_PULLUP);
    attachInterrupt(digitalPinToInterrupt(BUTTON_PIN), button_isr, FALLING);
    Serial.println("[button] Initialized on GPIO " + String(BUTTON_PIN) + " (triple-press enabled)");
}

void button_check() {
    uint32_t now = millis();
    bool pin_low = (digitalRead(BUTTON_PIN) == LOW);

    // Handle ISR flag
    if (isr_flag) {
        isr_flag = false;

        if (now - last_event_time < BUTTON_DEBOUNCE_MS) {
            return;
        }

        if (btn_state == BTN_IDLE || btn_state == BTN_COUNTING) {
            btn_state = BTN_PRESSED;
            press_start = isr_time;
            long_fired = false;
        }
    }

    // Handle button currently pressed
    if (btn_state == BTN_PRESSED) {
        uint32_t held = now - press_start;

        // Long press while held
        if (pin_low && held >= LONG_PRESS_MS && !long_fired) {
            long_fired = true;
            last_event_time = now;
            short_press_count = 0;

            weight_tare();
            leds_trigger_tare_confirm();

            BleEvent evt;
            evt.type = BLE_EVT_STATUS;
            evt.data.status_bits = (weight_is_drink_present() ? 0x01 : 0);
            enqueue_event(evt);

            Serial.println("[button] Long press -> tare");
            btn_state = BTN_IDLE;
        }

        // Released
        if (!pin_low) {
            if (!long_fired && held >= BUTTON_DEBOUNCE_MS) {
                short_press_count++;
                last_event_time = now;
            }
            btn_state = (long_fired) ? BTN_IDLE : BTN_COUNTING;
        }
    }

    // Handle counting window timeout
    if (btn_state == BTN_COUNTING && !pin_low && short_press_count > 0) {
        if (now - last_event_time >= MULTI_PRESS_WINDOW_MS) {
            switch (short_press_count) {
                case 1:
                    handle_single_press();
                    break;

                case 2:
                    // Double press: cycle profile twice
                    handle_single_press();
                    handle_single_press();
                    break;

                case 3:
                    handle_triple_press();
                    break;

                default:
                    // 4+: ignore
                    Serial.printf("[button] %d presses ignored\n", short_press_count);
                    break;
            }

            short_press_count = 0;
            btn_state = BTN_IDLE;
        }
    }
}
