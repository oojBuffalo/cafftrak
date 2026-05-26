#include "leds.h"
#include <FastLED.h>

// LED config (direct drive — no sacrificial LED / level shifter)
// NOTE: ESP32 3.3V output is below WS2812B V_IH spec (3.5V).
//       Works in practice with clean RMT signal on short runs.
//       If you see glitches, add a level shifter or revert to
//       the sacrificial-LED technique.

// ─────────────────────────────────────────
//  Transient overlay types
// ─────────────────────────────────────────
enum TransientType {
    TRANSIENT_NONE,
    TRANSIENT_SIP_FLASH,        // white 200ms
    TRANSIENT_PROF_SWITCH,      // blink 2×500ms
    TRANSIENT_TARE_CONFIRM,     // green 300ms
    TRANSIENT_CAFFEINE_WARNING, // fast pulse 500ms
    TRANSIENT_ERROR             // red pulse 1s
};

// Custom mode types (from BLE CAF4)
enum CustomMode {
    CUSTOM_PROFILE_MAPPED = 0x00,
    CUSTOM_SOLID          = 0x01,
    CUSTOM_PULSE          = 0x02,
    CUSTOM_RAINBOW        = 0x03
};

// ─────────────────────────────────────────
//  Static state
// ─────────────────────────────────────────
static CRGB        leds_array[NUM_LEDS];
static volatile LedBaseState   base_state        = LED_STATE_BLE_DISCON;
static uint32_t                profile_color      = DEFAULT_PROFILE_COLOR;
static volatile TransientType  transient_type     = TRANSIENT_NONE;
static uint32_t                transient_start    = 0;
static uint32_t                transient_duration = 0;
static volatile bool           calibration_mode   = false;

// Custom mode state
static CustomMode  custom_mode        = CUSTOM_SOLID;
static uint8_t     custom_r           = 0;
static uint8_t     custom_g           = 0;
static uint8_t     custom_b           = 0;
static uint8_t     custom_brightness  = DEFAULT_BRIGHTNESS;

// Profile switch transient needs the new color
static uint32_t    switch_color       = 0;

// ─────────────────────────────────────────
//  Helpers
// ─────────────────────────────────────────

static CRGB rgb_from_packed(uint32_t packed) {
    return CRGB((packed >> 16) & 0xFF, (packed >> 8) & 0xFF, packed & 0xFF);
}

static uint8_t breathe_brightness(uint32_t period_ms) {
    float phase = (float)(millis() % period_ms) / (float)period_ms;
    float sine_val = sin(2.0f * PI * phase);
    return (uint8_t)(40 + 88 * (sine_val * 0.5f + 0.5f));
}

static void fill_solid_color(CRGB color) {
    for (int i = 0; i < NUM_LEDS; i++) {
        leds_array[i] = color;
    }
}

static void fill_breathe(CRGB color, uint32_t period_ms) {
    uint8_t bright = breathe_brightness(period_ms);
    CRGB dimmed = color;
    dimmed.nscale8(bright);
    fill_solid_color(dimmed);
}

// ─────────────────────────────────────────
//  Transient rendering
// ─────────────────────────────────────────

static bool render_transient() {
    if (transient_type == TRANSIENT_NONE) return false;

    uint32_t elapsed = millis() - transient_start;
    if (elapsed >= transient_duration) {
        transient_type = TRANSIENT_NONE;
        return false;
    }

    switch (transient_type) {
        case TRANSIENT_SIP_FLASH:
            fill_solid_color(CRGB::White);
            break;

        case TRANSIENT_PROF_SWITCH: {
            // Blink on/off 2 times in 1000ms (500ms per blink)
            uint32_t cycle = elapsed % 500;
            if (cycle < 250) {
                fill_solid_color(rgb_from_packed(switch_color));
            } else {
                fill_solid_color(CRGB::Black);
            }
            break;
        }

        case TRANSIENT_TARE_CONFIRM:
            fill_solid_color(CRGB::Green);
            break;

        case TRANSIENT_CAFFEINE_WARNING: {
            // Fast pulse: on/off at ~100ms intervals
            uint32_t cycle = elapsed % 200;
            if (cycle < 100) {
                fill_solid_color(CRGB::Red);
            } else {
                fill_solid_color(CRGB::Black);
            }
            break;
        }

        case TRANSIENT_ERROR: {
            // Red pulse: on/off at 250ms intervals
            uint32_t cycle = elapsed % 500;
            if (cycle < 250) {
                fill_solid_color(CRGB::Red);
            } else {
                fill_solid_color(CRGB::Black);
            }
            break;
        }

        default:
            return false;
    }

    return true;
}

// ─────────────────────────────────────────
//  Base state rendering
// ─────────────────────────────────────────

static void render_base_state() {
    switch (base_state) {
        case LED_STATE_BLE_DISCON:
            fill_breathe(CRGB::White, 4000);
            break;

        case LED_STATE_IDLE:
            fill_breathe(CRGB::Blue, 2000);
            break;

        case LED_STATE_TRACKING:
            fill_solid_color(rgb_from_packed(profile_color));
            break;

        case LED_STATE_CUSTOM:
            switch (custom_mode) {
                case CUSTOM_PROFILE_MAPPED:
                    fill_solid_color(rgb_from_packed(profile_color));
                    break;
                case CUSTOM_SOLID:
                    fill_solid_color(CRGB(custom_r, custom_g, custom_b));
                    break;
                case CUSTOM_PULSE:
                    fill_breathe(CRGB(custom_r, custom_g, custom_b), 2000);
                    break;
                case CUSTOM_RAINBOW: {
                    uint8_t hue = (millis() / 10) & 0xFF;
                    fill_rainbow(leds_array, NUM_LEDS, hue, 256 / NUM_LEDS);
                    break;
                }
            }
            break;
    }
}

// ─────────────────────────────────────────
//  Public API
// ─────────────────────────────────────────

void leds_init() {
    FastLED.addLeds<WS2812B, LED_DATA_PIN, GRB>(leds_array, NUM_LEDS);
    FastLED.setBrightness(DEFAULT_BRIGHTNESS);
    FastLED.clear(true);
    Serial.println("[leds] FastLED initialized");
}

void leds_update() {
    // Calibration override takes priority
    if (calibration_mode) {
        fill_solid_color(CRGB::Yellow);
        FastLED.show();
        return;
    }

    // Try transient first, fall back to base state
    if (!render_transient()) {
        render_base_state();
    }

    FastLED.show();
}

void leds_set_profile_color(uint32_t rgb) {
    profile_color = rgb;
}

void leds_trigger_sip_flash() {
    transient_type     = TRANSIENT_SIP_FLASH;
    transient_start    = millis();
    transient_duration = 200;
}

void leds_trigger_profile_switch(uint32_t rgb) {
    switch_color       = rgb;
    transient_type     = TRANSIENT_PROF_SWITCH;
    transient_start    = millis();
    transient_duration = 1000;
}

void leds_trigger_tare_confirm() {
    transient_type     = TRANSIENT_TARE_CONFIRM;
    transient_start    = millis();
    transient_duration = 300;
}

void leds_trigger_caffeine_warning() {
    transient_type     = TRANSIENT_CAFFEINE_WARNING;
    transient_start    = millis();
    transient_duration = 500;
}

void leds_trigger_error() {
    transient_type     = TRANSIENT_ERROR;
    transient_start    = millis();
    transient_duration = 1000;
}

void leds_clear_error() {
    if (transient_type == TRANSIENT_ERROR) {
        transient_type = TRANSIENT_NONE;
    }
}

void leds_set_custom(uint8_t mode, uint8_t r, uint8_t g, uint8_t b, uint8_t bright) {
    if (mode > CUSTOM_RAINBOW) mode = CUSTOM_SOLID;
    custom_mode = (CustomMode)mode;
    custom_r = r;
    custom_g = g;
    custom_b = b;
    custom_brightness = bright;
    FastLED.setBrightness(bright);
    base_state = LED_STATE_CUSTOM;
}

void leds_set_base_state(LedBaseState state) {
    base_state = state;
    if (state != LED_STATE_CUSTOM) {
        FastLED.setBrightness(DEFAULT_BRIGHTNESS);
    }
}

void leds_set_calibration_mode(bool on) {
    calibration_mode = on;
}
