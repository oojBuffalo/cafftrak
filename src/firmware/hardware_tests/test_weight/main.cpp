#include <Arduino.h>
#include <HX711.h>
#include <Preferences.h>

// ─────────────────────────────────────────
//  Pin assignments (self-contained)
// ─────────────────────────────────────────
#define HX711_DOUT_PIN  16
#define HX711_SCK_PIN   17
#define BUTTON_PIN      27

// ─────────────────────────────────────────
//  Button config
// ─────────────────────────────────────────
#define BUTTON_DEBOUNCE_MS   50
#define LONG_PRESS_MS      2000

// ─────────────────────────────────────────
//  NVS keys (shared with production firmware)
// ─────────────────────────────────────────
#define NVS_NAMESPACE       "cafftrak"
#define NVS_KEY_CAL_FACTOR  "cal_factor"
#define NVS_KEY_TARE_OFFSET "tare_off"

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
//  Weight state
// ─────────────────────────────────────────
static HX711   scale;
static float   cal_factor  = 1.0f;
static int32_t tare_offset = 0;
static bool    cal_mode    = false;
static uint32_t last_read  = 0;

// ─────────────────────────────────────────
//  Button ISR
// ─────────────────────────────────────────
static void IRAM_ATTR button_isr() {
    isr_flag = true;
    isr_time = millis();
}

// ─────────────────────────────────────────
//  Helpers
// ─────────────────────────────────────────
static void do_tare() {
    if (!scale.is_ready()) {
        Serial.println("[weight] HX711 not ready, cannot tare");
        return;
    }

    Serial.println("[weight] Taring... (averaging 10 readings)");
    long sum = 0;
    for (int i = 0; i < 100; i++) {
        sum += scale.read();
        delay(100);
    }
    tare_offset = sum / 100;

    Preferences prefs;
    if (prefs.begin(NVS_NAMESPACE, false)) {
        prefs.putLong(NVS_KEY_TARE_OFFSET, tare_offset);
        prefs.end();
    }

    Serial.printf("[weight] Tared, offset=%ld (saved to NVS)\n", (long)tare_offset);
}

static void process_cal_input() {
    if (!Serial.available()) return;

    String input = Serial.readStringUntil('\n');
    input.trim();

    if (input.length() == 0) return;

    float known_g = input.toFloat();
    if (known_g <= 0) {
        Serial.println("[cal] Invalid weight — enter a positive number in grams");
        return;
    }

    if (!scale.is_ready()) {
        Serial.println("[cal] HX711 not ready");
        return;
    }

    Serial.printf("[cal] Calibrating with %.1f g reference...\n", known_g);

    // Average 100 readings
    long sum = 0;
    for (int i = 0; i < 100; i++) {
        sum += scale.read();
        delay(100);
    }
    long avg_raw = sum / 100;

    cal_factor = (float)(avg_raw - tare_offset) / known_g;

    Preferences prefs;
    if (prefs.begin(NVS_NAMESPACE, false)) {
        prefs.putFloat(NVS_KEY_CAL_FACTOR, cal_factor);
        prefs.end();
    }

    Serial.printf("[cal] Calibrated: factor=%.2f (saved to NVS)\n", cal_factor);
    Serial.printf("[cal] Verify: place the same weight and check the reading\n");
}

// ─────────────────────────────────────────
//  setup()
// ─────────────────────────────────────────
void setup() {
    Serial.begin(115200);
    delay(500);
    Serial.println();
    Serial.println("========================================");
    Serial.println("  CaffTrak Weight Test");
    Serial.println("========================================");
    Serial.println("Short press: tare (zero the scale)");
    Serial.println("Long press:  enter/exit calibration mode");
    Serial.println();

    // Button
    pinMode(BUTTON_PIN, INPUT_PULLUP);
    attachInterrupt(digitalPinToInterrupt(BUTTON_PIN), button_isr, FALLING);

    // HX711
    scale.begin(HX711_DOUT_PIN, HX711_SCK_PIN);

    // Load calibration from NVS
    Preferences prefs;
    if (prefs.begin(NVS_NAMESPACE, true)) {
        cal_factor  = prefs.getFloat(NVS_KEY_CAL_FACTOR, 1.0f);
        tare_offset = prefs.getLong(NVS_KEY_TARE_OFFSET, 0);
        prefs.end();
        Serial.printf("[weight] Loaded from NVS: cal=%.2f, tare=%ld\n", cal_factor, (long)tare_offset);
    } else {
        Serial.println("[weight] NVS read failed, using defaults");
    }

    // Check HX711
    if (scale.is_ready()) {
        Serial.println("[weight] HX711 ready");
    } else {
        Serial.println("[weight] HX711 NOT READY — check DOUT/SCK wiring and 5V power!");
    }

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

        // Long press: toggle calibration mode
        if (pin_low && held >= LONG_PRESS_MS && !long_fired) {
            long_fired = true;
            last_event_time = now;

            cal_mode = !cal_mode;
            Serial.println();
            if (cal_mode) {
                Serial.println("========================================");
                Serial.println("  CALIBRATION MODE");
                Serial.println("========================================");
                Serial.println("1. Remove all weight from the scale");
                Serial.println("2. Short press to tare");
                Serial.println("3. Place a known weight on the scale");
                Serial.println("4. Type the weight in grams + Enter");
                Serial.println("Long press again to exit cal mode");
                Serial.println("========================================");
            } else {
                Serial.println("[cal] Exited calibration mode");
                Serial.printf("[weight] Current cal=%.2f, tare=%ld\n", cal_factor, (long)tare_offset);
            }
            Serial.println();
        }

        // Release
        if (!pin_low) {
            if (!long_fired && held >= BUTTON_DEBOUNCE_MS) {
                last_event_time = now;
                Serial.println();
                do_tare();
                Serial.println();
            }
            button_pressed = false;
        }
    }

    // ── Calibration serial input ─────────
    if (cal_mode) {
        process_cal_input();
    }

    // ── Weight reading (every 100ms) ─────
    if (now - last_read >= 100) {
        last_read = now;

        if (!scale.is_ready()) {
            Serial.println("[weight] Raw: NOT READY");
            return;
        }

        long raw = scale.read();
        float calibrated = 0.0f;
        if (cal_factor != 0.0f) {
            calibrated = (float)(raw - tare_offset) / cal_factor;
        }

        Serial.printf("[weight] Raw: %ld | Calibrated: %.1f g\n", raw, calibrated);
    }
}
