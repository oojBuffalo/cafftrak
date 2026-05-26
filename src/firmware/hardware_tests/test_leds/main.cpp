#include <Arduino.h>
#include <FastLED.h>

// ─────────────────────────────────────────
//  Pin assignments (self-contained)
// ─────────────────────────────────────────
#define LED_DATA_PIN  32
#define BUTTON_PIN    27

// ─────────────────────────────────────────
//  LED config  (direct drive — no sacrificial LED / level shifter)
//  NOTE: ESP32 3.3V output is below WS2812B V_IH spec (3.5V).
//        Works in practice with clean RMT signal on short runs.
//        If you see glitches, add a level shifter or revert to
//        the sacrificial-LED technique.
// ─────────────────────────────────────────
#define NUM_LEDS            80
#define DEFAULT_BRIGHTNESS 153

// ─────────────────────────────────────────
//  Button config
// ─────────────────────────────────────────
#define BUTTON_DEBOUNCE_MS   50
#define LONG_PRESS_MS      2000

// ─────────────────────────────────────────
//  Pattern enum
// ─────────────────────────────────────────
enum Pattern {
    PAT_SOLID_RED,
    PAT_SOLID_GREEN,
    PAT_SOLID_BLUE,
    PAT_SOLID_WHITE,
    PAT_RAINBOW,
    PAT_CHASE,
    PAT_COUNT
};

static const char* pattern_names[] = {
    "Solid Red",
    "Solid Green",
    "Solid Blue",
    "Solid White",
    "Rainbow",
    "Chase"
};

// ─────────────────────────────────────────
//  Brightness steps
// ─────────────────────────────────────────
static const uint8_t brightness_steps[] = {
    DEFAULT_BRIGHTNESS / 4,   // 25%
    DEFAULT_BRIGHTNESS / 2,   // 50%
    (DEFAULT_BRIGHTNESS * 3) / 4, // 75%
    DEFAULT_BRIGHTNESS        // 100%
};
#define NUM_BRIGHTNESS_STEPS 4

// ─────────────────────────────────────────
//  Button state
// ─────────────────────────────────────────
static volatile bool     isr_flag       = false;
static volatile uint32_t isr_time       = 0;
static bool              button_pressed = false;
static uint32_t          press_start    = 0;
static uint32_t          last_event_time = 0;
static bool              long_fired     = false;

// ─────────────────────────────────────────
//  LED state
// ─────────────────────────────────────────
static CRGB     leds[NUM_LEDS];
static Pattern  current_pattern   = PAT_SOLID_RED;
static uint8_t  brightness_idx    = NUM_BRIGHTNESS_STEPS - 1; // start at 100%
static uint32_t last_auto_advance = 0;
static uint8_t  rainbow_hue      = 0;
static uint8_t  chase_pos        = 0;
static uint32_t last_chase_step  = 0;

// ─────────────────────────────────────────
//  Button ISR
// ─────────────────────────────────────────
static void IRAM_ATTR button_isr() {
    isr_flag = true;
    isr_time = millis();
}

// ─────────────────────────────────────────
//  Pattern rendering
// ─────────────────────────────────────────
static void render_pattern() {
    switch (current_pattern) {
        case PAT_SOLID_RED:
            for (int i = 0; i < NUM_LEDS; i++) leds[i] = CRGB::Red;
            break;

        case PAT_SOLID_GREEN:
            for (int i = 0; i < NUM_LEDS; i++) leds[i] = CRGB::Green;
            break;

        case PAT_SOLID_BLUE:
            for (int i = 0; i < NUM_LEDS; i++) leds[i] = CRGB::Blue;
            break;

        case PAT_SOLID_WHITE:
            for (int i = 0; i < NUM_LEDS; i++) leds[i] = CRGB::White;
            break;

        case PAT_RAINBOW:
            fill_rainbow(leds, NUM_LEDS, rainbow_hue, 256 / NUM_LEDS);
            rainbow_hue++;
            break;

        case PAT_CHASE: {
            // Theater-chase on indices 0-79
            for (int i = 0; i < NUM_LEDS; i++) {
                if (i % 6 == chase_pos % 6) {
                    leds[i] = CRGB::White;
                } else {
                    leds[i] = CRGB::Black;
                }
            }
            if (millis() - last_chase_step >= 100) {
                chase_pos = (chase_pos + 1) % 6;
                last_chase_step = millis();
            }
            break;
        }

        default:
            break;
    }

    FastLED.show();
}

static void switch_pattern(Pattern pat) {
    current_pattern = pat;
    last_auto_advance = millis();
    Serial.printf("[leds] Pattern: %s\n", pattern_names[pat]);
}

// ─────────────────────────────────────────
//  setup()
// ─────────────────────────────────────────
void setup() {
    Serial.begin(115200);
    delay(500);
    Serial.println();
    Serial.println("========================================");
    Serial.println("  CaffTrak LED Test");
    Serial.println("========================================");
    Serial.println("Short press: next pattern");
    Serial.println("Long press:  cycle brightness (25/50/75/100%)");
    Serial.println("Auto-advance every 5 seconds");
    Serial.println();

    // Button
    pinMode(BUTTON_PIN, INPUT_PULLUP);
    attachInterrupt(digitalPinToInterrupt(BUTTON_PIN), button_isr, FALLING);

    // FastLED
    FastLED.addLeds<WS2812B, LED_DATA_PIN, GRB>(leds, NUM_LEDS);
    FastLED.setBrightness(DEFAULT_BRIGHTNESS);
    FastLED.clear(true);

    Serial.printf("[leds] %d LEDs initialized (direct drive, no level shifter)\n", NUM_LEDS);
    Serial.printf("[leds] Brightness: %d (100%%)\n", DEFAULT_BRIGHTNESS);
    switch_pattern(PAT_SOLID_RED);
    last_auto_advance = millis();
    Serial.println();
}

// ─────────────────────────────────────────
//  loop()
// ─────────────────────────────────────────
void loop() {
    uint32_t now = millis();

    // ── Button handling ──────────────────
    bool pin_low = (digitalRead(BUTTON_PIN) == LOW);

    if (isr_flag) {
        isr_flag = false;
        if (now - last_event_time < BUTTON_DEBOUNCE_MS) {
            // debounce
        } else if (!button_pressed) {
            button_pressed = true;
            press_start = isr_time;
            long_fired = false;
        }
    }

    if (button_pressed) {
        uint32_t held = now - press_start;

        // Long press: cycle brightness
        if (pin_low && held >= LONG_PRESS_MS && !long_fired) {
            long_fired = true;
            last_event_time = now;

            brightness_idx = (brightness_idx + 1) % NUM_BRIGHTNESS_STEPS;
            uint8_t bright = brightness_steps[brightness_idx];
            FastLED.setBrightness(bright);
            uint8_t pct = (uint8_t)((brightness_idx + 1) * 25);
            Serial.printf("[leds] Brightness: %d (%d%%)\n", bright, pct);
        }

        // Release
        if (!pin_low) {
            if (!long_fired && held >= BUTTON_DEBOUNCE_MS) {
                last_event_time = now;
                Pattern next = (Pattern)((current_pattern + 1) % PAT_COUNT);
                switch_pattern(next);
            }
            button_pressed = false;
        }
    }

    // ── Auto-advance every 5 seconds ────
    if (now - last_auto_advance >= 5000) {
        Pattern next = (Pattern)((current_pattern + 1) % PAT_COUNT);
        switch_pattern(next);
    }

    // ── Render ───────────────────────────
    render_pattern();

    delay(20); // ~50 FPS
}