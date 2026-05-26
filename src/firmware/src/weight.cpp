#include "weight.h"
#include "profiles.h"
#include "ble_service.h"
#include <HX711.h>
#include <Preferences.h>

// Declared in main.cpp
extern QueueHandle_t bleEventQueue;

// ─────────────────────────────────────────
//  Drink state machine
// ─────────────────────────────────────────
enum DrinkState {
    STATE_EMPTY,
    STATE_DRINK_PRESENT,
    STATE_CUP_LIFTED
};

// ─────────────────────────────────────────
//  Static state
// ─────────────────────────────────────────
static HX711    scale;
static float    cal_factor        = 1.0f;
static int32_t  tare_offset       = 0;

// Calibrated weight (for BLE display only)
static float    weight_g          = 0.0f;
static float    last_notified_g   = 0.0f;

// Raw processing
static long     last_raw          = 0;
static long     raw_ring[WEIGHT_AVG_SAMPLES] = {0};
static uint8_t  raw_ring_idx      = 0;
static long     raw_avg           = 0;

// Detection baselines
static long     prev_stable_raw   = 0;
static long     placed_raw        = 0;
static long     pre_lift_raw      = 0;

// State machine
static DrinkState drink_state     = STATE_EMPTY;
static bool     is_stable         = false;
static uint32_t last_stable_time  = 0;
static uint32_t lift_time         = 0;
static int      error_count       = 0;

// ─────────────────────────────────────────
//  Helpers
// ─────────────────────────────────────────

static long compute_raw_avg() {
    long sum = 0;
    for (int i = 0; i < WEIGHT_AVG_SAMPLES; i++) {
        sum += raw_ring[i];
    }
    return sum / WEIGHT_AVG_SAMPLES;
}

static long compute_raw_variance() {
    long avg = compute_raw_avg();
    long var = 0;
    for (int i = 0; i < WEIGHT_AVG_SAMPLES; i++) {
        long d = raw_ring[i] - avg;
        var += d * d;
    }
    return var / WEIGHT_AVG_SAMPLES;
}

static void enqueue_event(BleEvent& evt) {
    if (xQueueSend(bleEventQueue, &evt, 0) != pdTRUE) {
        Serial.println("[WARN] BLE event queue full, weight event dropped");
    }
}

// ─────────────────────────────────────────
//  Public API
// ─────────────────────────────────────────

void weight_init() {
    scale.begin(HX711_DOUT_PIN, HX711_SCK_PIN);

    Preferences prefs;
    if (prefs.begin(NVS_NAMESPACE, true)) {
        cal_factor  = prefs.getFloat(NVS_KEY_CAL_FACTOR, 1.0f);
        tare_offset = prefs.getLong(NVS_KEY_TARE_OFFSET, 0);
        prefs.end();

        // Validate calibration values
        bool corrected = false;
        if (cal_factor <= 0.0f) {
            Serial.printf("[weight] Invalid cal_factor %.2f from NVS, resetting to 1.0\n", cal_factor);
            cal_factor = 1.0f;
            corrected = true;
        }
        if (tare_offset > 10000000L || tare_offset < -10000000L) {
            Serial.printf("[weight] Invalid tare_offset %ld from NVS, resetting to 0\n", (long)tare_offset);
            tare_offset = 0;
            corrected = true;
        }
        if (corrected) {
            Serial.println("[weight] Corrected invalid calibration from NVS");
        } else {
            Serial.printf("[weight] Loaded cal=%.2f, tare=%ld from NVS\n", cal_factor, (long)tare_offset);
        }
    } else {
        Serial.println("[weight] NVS read failed, using defaults");
    }

    for (int i = 0; i < WEIGHT_AVG_SAMPLES; i++) {
        raw_ring[i] = tare_offset;
    }
    raw_avg = tare_offset;
    prev_stable_raw = tare_offset;

    Serial.println("[weight] HX711 initialized (3-state raw-based detection)");
}

void weight_update() {
    // 1. Check HX711 ready
    if (!scale.is_ready()) {
        error_count++;
        if (error_count > MAX_CONSECUTIVE_ERRORS) {
            BleEvent evt;
            evt.type = BLE_EVT_STATUS;
            enqueue_event(evt);
        }
        return;
    }

    // 2. Read raw value
    last_raw = scale.read();
    error_count = 0;

    // 3. Raw ring buffer + moving average
    raw_ring[raw_ring_idx % WEIGHT_AVG_SAMPLES] = last_raw;
    raw_ring_idx++;
    raw_avg = compute_raw_avg();

    // 4. Calibrated grams (for BLE display only, NOT used for detection)
    if (cal_factor != 0.0f) {
        weight_g = (float)(last_raw - tare_offset) / cal_factor;
    } else {
        weight_g = 0.0f;
    }

    // 5. During calibration: report weight but skip detection
    if (ble_is_calibrating()) {
        float w_delta = weight_g - last_notified_g;
        if (w_delta > 1.0f || w_delta < -1.0f) {
            BleEvent evt;
            evt.type = BLE_EVT_WEIGHT;
            evt.data.weight_g = weight_g;
            enqueue_event(evt);
            last_notified_g = weight_g;
        }
        return;
    }

    // 6. Raw variance + stability tracking
    long variance = compute_raw_variance();
    uint32_t now = millis();
    bool newly_stable = false;

    if (variance < RAW_STABLE_VARIANCE) {
        if (!is_stable) {
            last_stable_time = now;
            is_stable = true;
        }
        newly_stable = (now - last_stable_time > STABLE_WINDOW_MS);
    } else {
        is_stable = false;
    }

    // 7. Read configurable thresholds from BLE settings
    long place_threshold  = ble_get_place_threshold();
    long remove_threshold = ble_get_remove_threshold();
    long sip_threshold    = ble_get_sip_threshold();
    uint32_t removal_timeout_ms = (uint32_t)ble_get_removal_timeout() * 1000;

    // 8. State machine
    long raw_delta = raw_avg - prev_stable_raw;

    switch (drink_state) {

        case STATE_EMPTY: {
            if (newly_stable && raw_delta > place_threshold) {
                drink_state = STATE_DRINK_PRESENT;
                placed_raw = raw_avg;
                prev_stable_raw = raw_avg;

                BleEvent evt;
                evt.type = BLE_EVT_STATUS;
                enqueue_event(evt);

                Serial.printf("[weight] DRINK PLACED: raw_avg=%ld, delta=%ld\n", raw_avg, raw_delta);
            } else if (newly_stable) {
                prev_stable_raw = raw_avg;
            }
            break;
        }

        case STATE_DRINK_PRESENT: {
            long drop_from_placed = placed_raw - raw_avg;
            if (drop_from_placed > remove_threshold) {
                drink_state = STATE_CUP_LIFTED;
                pre_lift_raw = placed_raw;
                lift_time = now;
                Serial.printf("[weight] CUP LIFTED: drop=%ld from placed=%ld\n",
                              drop_from_placed, placed_raw);
            } else if (newly_stable) {
                prev_stable_raw = raw_avg;
            }
            break;
        }

        case STATE_CUP_LIFTED: {
            // Cup returned?
            if (newly_stable && (raw_avg - prev_stable_raw) > place_threshold) {
                drink_state = STATE_DRINK_PRESENT;
                long sip_raw = pre_lift_raw - raw_avg;
                placed_raw = raw_avg;
                prev_stable_raw = raw_avg;

                if (sip_raw > sip_threshold) {
                    float approx_delta_g = 0.0f;
                    if (cal_factor != 0.0f) {
                        approx_delta_g = (float)(sip_raw) / cal_factor;
                    }

                    BleEvent evt;
                    evt.type = BLE_EVT_SIP;
                    evt.data.sip.prof_idx  = profiles_get_active_index();
                    evt.data.sip.timestamp = now / 1000;
                    evt.data.sip.delta_g   = approx_delta_g;
                    enqueue_event(evt);

                    Serial.printf("[weight] SIP: raw_delta=%ld (~%.1fg)\n", sip_raw, approx_delta_g);
                } else {
                    Serial.printf("[weight] CUP RETURNED — no sip (delta=%ld < %ld)\n",
                                  sip_raw, sip_threshold);
                }
            }
            // Timeout → true removal
            else if (now - lift_time > removal_timeout_ms) {
                drink_state = STATE_EMPTY;
                prev_stable_raw = raw_avg;
                placed_raw = 0;
                pre_lift_raw = 0;

                BleEvent evt;
                evt.type = BLE_EVT_STATUS;
                enqueue_event(evt);

                Serial.printf("[weight] DRINK REMOVED (timeout %ds)\n", ble_get_removal_timeout());
            }
            // While lifted, keep updating baseline for return detection
            else if (newly_stable) {
                prev_stable_raw = raw_avg;
            }
            break;
        }
    }

    // 9. BLE weight notification (calibrated grams, >=1g change)
    float w_delta = weight_g - last_notified_g;
    if (w_delta > 1.0f || w_delta < -1.0f) {
        BleEvent evt;
        evt.type = BLE_EVT_WEIGHT;
        evt.data.weight_g = weight_g;
        enqueue_event(evt);
        last_notified_g = weight_g;
    }
}

float weight_get_grams() {
    return weight_g;
}

bool weight_is_drink_present() {
    return drink_state != STATE_EMPTY;
}

void weight_tare() {
    if (scale.is_ready()) {
        long sum = 0;
        for (int i = 0; i < 10; i++) {
            sum += scale.read();
            delay(10);
        }
        tare_offset = sum / 10;

        Preferences prefs;
        if (prefs.begin(NVS_NAMESPACE, false)) {
            prefs.putLong(NVS_KEY_TARE_OFFSET, tare_offset);
            prefs.end();
        }

        for (int i = 0; i < WEIGHT_AVG_SAMPLES; i++) {
            raw_ring[i] = tare_offset;
        }
        raw_avg = tare_offset;
        prev_stable_raw = tare_offset;
        placed_raw = 0;
        pre_lift_raw = 0;
        weight_g = 0;
        last_notified_g = 0;
        drink_state = STATE_EMPTY;
        lift_time = 0;
        is_stable = false;

        Serial.printf("[weight] Tared, offset=%ld\n", (long)tare_offset);
    }
}

void weight_calibrate(float known_g) {
    if (known_g <= 0 || !scale.is_ready()) return;

    long sum = 0;
    for (int i = 0; i < 10; i++) {
        sum += scale.read();
        delay(10);
    }
    long avg_raw = sum / 10;

    cal_factor = (float)(avg_raw - tare_offset) / known_g;

    Preferences prefs;
    if (prefs.begin(NVS_NAMESPACE, false)) {
        prefs.putFloat(NVS_KEY_CAL_FACTOR, cal_factor);
        prefs.end();
    }

    Serial.printf("[weight] Calibrated: factor=%.2f for %.1fg\n", cal_factor, known_g);
}

bool weight_has_error() {
    return error_count > MAX_CONSECUTIVE_ERRORS;
}

// ─────────────────────────────────────────
//  Debug APIs (DEV_MODE only)
// ─────────────────────────────────────────
#ifdef DEV_MODE
long weight_get_raw() {
    return last_raw;
}

long weight_get_raw_avg() {
    return raw_avg;
}
#endif
