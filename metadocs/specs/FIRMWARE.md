# CaffTrak Smart Coaster — ESP32 Firmware Design

**ECE 5466 · Spring 2026 · Software Design Document — Embedded**

---

## 1 · Overview

This document describes the complete firmware running on the ESP32-DevKitC V4. The firmware is responsible for reading sensors (load cell, NFC, button), driving the WS2812B LED strip, managing drink profiles, and communicating with the Android companion app over BLE. It is written in C/C++ using the Arduino core for ESP32 and built with PlatformIO.

---

## 2 · Build Environment

| Item | Value |
|---|---|
| Framework | Arduino core for ESP32 v2.0.14+ |
| Build System | PlatformIO (espressif32 platform) |
| Board Target | `esp32dev` |
| Flash Mode | QIO, 80 MHz |
| Partition Scheme | Default 4MB (1.2 MB app, 1.5 MB SPIFFS, NVS) |
| Upload Speed | 921600 baud |
| Monitor Speed | 115200 baud |

**platformio.ini (key sections):**

```ini
[env:esp32dev]
platform = espressif32
board = esp32dev
framework = arduino
monitor_speed = 115200
upload_speed = 921600
lib_deps =
    bogde/HX711 @ ^0.7.5
    miguelbalboa/MFRC522 @ ^1.4.11
    fastled/FastLED @ ^3.6.0
    h2zero/NimBLE-Arduino @ ^1.4.0
    bblanchon/ArduinoJson @ ^7.0.0
build_flags =
    -D CONFIG_BT_NIMBLE_ROLE_PERIPHERAL=1
    -D CONFIG_BT_NIMBLE_ROLE_BROADCASTER=1
    -D CONFIG_BT_NIMBLE_MAX_CONNECTIONS=1
```

---

## 3 · Project File Structure

```
cafftrak-firmware/
├── platformio.ini
├── src/
│   ├── main.cpp              # Entry point: setup(), loop(), task creation
│   ├── config.h              # Pin definitions, UUIDs, constants, thresholds
│   ├── weight.h / weight.cpp # HX711 driver, filtering, sip detection
│   ├── nfc.h / nfc.cpp       # MFRC522 driver, tag polling, UID handling
│   ├── profiles.h / profiles.cpp  # Profile data structure, NVS persistence, cycling
│   ├── leds.h / leds.cpp     # FastLED driver, pattern state machine, animations
│   ├── ble_service.h / ble_service.cpp  # NimBLE GATT server, characteristics, callbacks
│   └── button.h / button.cpp # ISR, debounce, short/long press classification
├── include/
│   └── README                # PlatformIO include dir (unused; headers in src/)
└── test/
    └── README                # Unit test placeholder
```

---

## 4 · Configuration Constants (`config.h`)

```
─────────────────────────────────────────
 GPIO Pin Assignments
─────────────────────────────────────────
 HX711_DOUT_PIN          GPIO 16
 HX711_SCK_PIN           GPIO 17
 NFC_SS_PIN              GPIO 5
 NFC_RST_PIN             GPIO 22
 NFC_IRQ_PIN             GPIO 21
 LED_DATA_PIN            GPIO 27
 BUTTON_PIN              GPIO 32

─────────────────────────────────────────
 SPI Bus (VSPI — used by MFRC522)
─────────────────────────────────────────
 SPI_MOSI                GPIO 23
 SPI_MISO                GPIO 19
 SPI_SCK                 GPIO 18

─────────────────────────────────────────
 LED Configuration
─────────────────────────────────────────
 NUM_LEDS                12
 LED_TYPE                WS2812B
 COLOR_ORDER             GRB
 DEFAULT_BRIGHTNESS      128 (50%)
 MAX_BRIGHTNESS          255

─────────────────────────────────────────
 Weight Processing
─────────────────────────────────────────
 WEIGHT_SAMPLE_INTERVAL  100 ms (10 Hz)
 WEIGHT_AVG_SAMPLES      4
 SIP_THRESHOLD_G         5.0
 PLACE_THRESHOLD_G       50.0
 REMOVE_THRESHOLD_G      10.0
 OUT_OF_RANGE_LOW        -10.0
 OUT_OF_RANGE_HIGH       2000.0
 STABLE_WINDOW_MS        500
 MAX_CONSECUTIVE_ERRORS  10

─────────────────────────────────────────
 NFC
─────────────────────────────────────────
 NFC_POLL_INTERVAL       250 ms (4 Hz)
 NFC_DEBOUNCE_MS         1000 (suppress re-reads of same UID)

─────────────────────────────────────────
 Button
─────────────────────────────────────────
 DEBOUNCE_MS             50
 LONG_PRESS_MS           2000

─────────────────────────────────────────
 BLE
─────────────────────────────────────────
 SERVICE_UUID            "0000CAFF-0000-1000-8000-00805F9B34FB"
 CHAR_WEIGHT_UUID        "0000CAF1-..."
 CHAR_SIP_EVENT_UUID     "0000CAF2-..."
 CHAR_NFC_TAG_UUID       "0000CAF3-..."
 CHAR_LED_CMD_UUID       "0000CAF4-..."
 CHAR_STATUS_UUID        "0000CAF5-..."
 CHAR_TARE_CMD_UUID      "0000CAF6-..."
 CHAR_ACTIVE_PROF_UUID   "0000CAF7-..."
 CHAR_PROF_SYNC_UUID     "0000CAF8-..."
 DEVICE_NAME_PREFIX      "CaffTrak-"
 ADV_INTERVAL_FAST       100 ms
 ADV_INTERVAL_SLOW       500 ms
 NOTIFY_MIN_INTERVAL     100 ms
 NOTIFY_HEARTBEAT_MS     1000

─────────────────────────────────────────
 Profiles
─────────────────────────────────────────
 MAX_PROFILES            8
 DEFAULT_PROFILE_NAME    "Water"
 DEFAULT_PROFILE_COLOR   0x0077FF (blue)
 NVS_NAMESPACE           "cafftrak"
 NVS_KEY_PROFILES        "profiles"
 NVS_KEY_CAL_FACTOR      "cal_factor"
 NVS_KEY_TARE_OFFSET     "tare_off"
```

---

## 5 · Module Designs

### 5.1 · Weight Processing (`weight.h / weight.cpp`)

**Responsibilities:** Initialize HX711, read raw values, apply calibration, compute filtered weight, detect sip/place/remove events.

**Data Structures:**

```
WeightState {
    float  raw_value          // latest HX711 raw reading (24-bit as float)
    float  weight_g           // calibrated, filtered weight in grams
    float  prev_stable_g      // last stable weight reading (for sip delta)
    float  cal_factor         // stored calibration factor
    int32  tare_offset        // stored tare offset (raw units)
    bool   drink_present      // true when weight > PLACE_THRESHOLD
    bool   is_stable          // true when variance over STABLE_WINDOW < threshold
    int    error_count        // consecutive read failures
    float  ring_buffer[4]     // circular buffer for moving average
    int    ring_index         // current position in ring buffer
    uint32 last_stable_time   // timestamp of last stable reading
}
```

**Processing Pipeline (runs every 100 ms):**

```
┌──────────────────┐
│  Read HX711 raw  │ ← hx711.read() — blocks ~1 ms at 80 SPS
└────────┬─────────┘
         │ raw 24-bit value
         ▼
┌──────────────────┐
│  Range Check     │ ← if < OUT_OF_RANGE_LOW or > OUT_OF_RANGE_HIGH
│                  │   → increment error_count, discard, return
└────────┬─────────┘
         │ valid raw
         ▼
┌──────────────────┐
│  Apply Cal       │ ← weight_g = (raw - tare_offset) / cal_factor
└────────┬─────────┘
         │ weight in grams
         ▼
┌──────────────────┐
│  Moving Average  │ ← store in ring_buffer[ring_index++ % 4]
│  (4-sample)      │   compute average of buffer
└────────┬─────────┘
         │ filtered weight_g
         ▼
┌──────────────────┐
│  Stability Check │ ← variance of ring_buffer < 2.0 g²
│                  │   if stable for > STABLE_WINDOW_MS → update prev_stable_g
└────────┬─────────┘
         │
         ▼
┌──────────────────┐
│  Event Detection │ ← see state machine below
└──────────────────┘
```

**Drink Event State Machine:**

```
                          weight > PLACE_THRESHOLD
    ┌──────────┐          and was < REMOVE_THRESHOLD         ┌──────────────┐
    │  EMPTY   │ ──────────────────────────────────────────▶ │ DRINK_PRESENT│
    │          │                                              │              │
    │ drink_   │◀──────────────────────────────────────────── │ drink_       │
    │ present  │    weight < REMOVE_THRESHOLD                 │ present=true │
    │ = false  │    for > 1 second                            │              │
    └──────────┘    → fire DRINK_REMOVED event                └──────┬───────┘
                    → reset profile to default                       │
                                                                      │ stable weight
                                                                      │ decreases by
                                                                      │ > SIP_THRESHOLD
                                                                      ▼
                                                              ┌──────────────┐
                                                              │   SIP_EVENT  │
                                                              │              │
                                                              │ delta = prev │
                                                              │   - current  │
                                                              │              │
                                                              │ notify BLE   │
                                                              │ update prev  │
                                                              └──────┬───────┘
                                                                      │
                                                                      │ return to
                                                                      ▼
                                                              DRINK_PRESENT
```

**Public Functions:**

```
void  weight_init()                  // call hx711.begin(), load NVS cal/tare
void  weight_update()                // called by FreeRTOS task every 100 ms
float weight_get_grams()             // return current filtered weight
bool  weight_is_drink_present()      // return drink_present flag
void  weight_tare()                  // zero offset, save to NVS
void  weight_calibrate(float known)  // compute cal_factor from known weight, save
bool  weight_has_error()             // return error_count > MAX
```

---

### 5.2 · NFC Manager (`nfc.h / nfc.cpp`)

**Responsibilities:** Initialize MFRC522, poll for tags, extract UID, suppress duplicate reads, delegate profile matching.

**Data Structures:**

```
NfcState {
    byte     last_uid[10]        // UID of last detected tag
    byte     last_uid_len        // length of last UID (4, 7, or 10)
    bool     tag_present         // true while a tag is in range
    uint32   last_detect_time    // timestamp of last new detection
    bool     initialized         // true if PCD_Init succeeded
}
```

**Polling Logic (runs every 250 ms):**

```
┌───────────────────────┐
│ PICC_IsNewCardPresent │ ← returns true if RF field detects a tag
└───────────┬───────────┘
            │
      ┌─────┴─────┐
      │ no tag     │ yes, tag in field
      ▼            ▼
 tag_present    ┌───────────────────┐
 = false        │ PICC_ReadCardSerial│
 clear last_uid └───────────┬───────┘
                            │
                            ▼
                ┌───────────────────┐
                │  Compare UID to   │
                │  last_uid         │
                └───────┬───────────┘
                        │
                  ┌─────┴─────┐
                  │ same UID   │ different UID or first read
                  │ (suppress) │
                  ▼            ▼
                return    ┌───────────────────┐
                          │ Update last_uid   │
                          │ tag_present=true   │
                          │ Notify BLE (NFC   │
                          │  Tag char)         │
                          │ Call profile_match │
                          │  (uid)             │
                          └───────────────────┘
```

The NFC_DEBOUNCE_MS timer prevents the same UID from triggering multiple profile-match events if the tag stays in range across multiple poll cycles.

**Public Functions:**

```
void  nfc_init()                     // SPI.begin(), mfrc522.PCD_Init()
void  nfc_poll()                     // called by FreeRTOS task every 250 ms
bool  nfc_is_tag_present()           // return tag_present
byte* nfc_get_last_uid()             // pointer to last_uid
byte  nfc_get_last_uid_len()         // length of last UID
bool  nfc_has_error()                // init failed
```

---

### 5.3 · Profile Manager (`profiles.h / profiles.cpp`)

**Responsibilities:** Store and retrieve drink profiles, handle button cycling, match NFC UIDs, persist to NVS, accept profile sync from BLE.

**Data Structures:**

```
DrinkProfile {
    char    name[20]              // display name (null-terminated)
    float   caffeine_mg_per_ml    // caffeine concentration; 0 = uncaffeinated
    uint32  color_rgb             // packed 0x00RRGGBB
    byte    nfc_uid[10]           // bound NFC tag UID (all zeros = unbound)
    byte    nfc_uid_len           // 0 if unbound
}

ProfileManager {
    DrinkProfile  profiles[MAX_PROFILES]  // array of up to 8
    uint8         count                    // number of active profiles (≥ 1)
    uint8         active_index             // currently selected profile
    bool          nfc_override             // true if NFC auto-selected this profile
}
```

**Profile Selection Priority Flowchart:**

```
 ┌──────────────────┐
 │ NFC tag detected? │
 └────────┬─────────┘
          │
    ┌─────┴─────┐
    │ yes        │ no
    ▼            ▼
 ┌──────────┐  ┌──────────────────┐
 │ Match UID │  │ Button pressed?  │
 │ to profile│  └────────┬─────────┘
 └─────┬─────┘           │
       │           ┌─────┴─────┐
 ┌─────┴─────┐     │ yes        │ no
 │match found │     ▼            ▼
 │            │  Cycle to      Keep current
 │set active  │  next index    profile
 │nfc_override│  (wraps to 0)  (default="Water"
 │= true      │                 if none selected)
 └────────────┘
```

**Manual Override:** If the user presses the button after an NFC auto-select, `nfc_override` is set to `false` and the button-selected profile takes precedence. On drink removal, `active_index` resets to 0 ("Water") and `nfc_override` resets.

**NVS Serialization:** The profile array is serialized as a JSON array using ArduinoJson and stored under the key `"profiles"`. On boot, the firmware reads this key and deserializes into the `profiles[]` array. If the key is absent (first boot), only the default "Water" profile is created.

**JSON Schema (stored in NVS and received via BLE Profile Sync):**

```json
[
  {
    "n": "Water",
    "c": 0.0,
    "r": 30719,
    "u": "",
    "l": 0
  },
  {
    "n": "Coffee",
    "c": 0.4,
    "r": 6697728,
    "u": "A3F2018B",
    "l": 4
  }
]
```

Fields: `n` = name, `c` = caffeine_mg_per_ml, `r` = color_rgb (decimal), `u` = nfc_uid (hex string), `l` = uid length.

**Public Functions:**

```
void            profiles_init()                    // load from NVS
DrinkProfile*   profiles_get_active()              // return &profiles[active_index]
uint8           profiles_get_active_index()        // return active_index
void            profiles_cycle_next()              // active_index = (active_index+1) % count
void            profiles_set_active(uint8 idx)     // set active_index directly (from app)
bool            profiles_match_nfc(byte* uid, byte len)  // find matching profile; set active
void            profiles_sync(const char* json)    // deserialize JSON, update array, save NVS
void            profiles_reset_to_default()        // active_index = 0, nfc_override = false
uint8           profiles_get_count()               // return count
DrinkProfile*   profiles_get_list()                // return profiles[]
```

---

### 5.4 · LED Controller (`leds.h / leds.cpp`)

**Responsibilities:** Manage FastLED pixel buffer, run pattern state machine, handle transient animations (flashes, blinks), respond to LED commands from BLE.

**LED Pattern State Machine:**

```
                    ┌──────────────────────────────────────────┐
                    │                                          │
                    ▼                                          │
             ┌─────────────┐    BLE connected,          ┌─────┴──────┐
    Power ──▶│ BLE_DISCON  │    no drink               │  CUSTOM    │
    On       │ dim white   │ ──────────────────────┐    │ user color │
             │ breathe 4s  │                       │    │ user mode  │
             └─────────────┘                       │    └────────────┘
                                                    ▼          ▲
                                             ┌──────────┐      │ LED Command
                                             │  IDLE    │      │ from app
                                             │ blue     │──────┘
                                             │ breathe  │
                                             │ 2s       │
                                             └────┬─────┘
                                                   │ drink placed
                                                   ▼
                                             ┌──────────┐
                                             │ TRACKING │◀──── returns here
                                             │ profile  │      after transient
                                             │ color    │      animations
                                             │ solid    │
                                             └────┬─────┘
                                                   │
                              ┌────────┬───────┬───┴────┬──────────┐
                              ▼        ▼       ▼        ▼          ▼
                          SIP_FLASH  PROF_   TARE_   CAFFEINE   ERROR
                          white      SWITCH  CONFIRM WARNING    red
                          200ms      blink   green   fast       pulse
                                     2×500ms 300ms   pulse      1s
                                                      500ms
```

Each transient state has a timer. When the timer expires, the state machine returns to the base state (TRACKING if drink present, IDLE if not, BLE_DISCON if disconnected).

**Animation Tick:** The LED refresh task runs at 50 Hz. Each tick:
1. Check for pending transient animation (higher priority than base state).
2. If transient active, compute frame for that animation and decrement timer.
3. If transient expired, return to base state.
4. Compute base state frame (breathe sine wave, solid color, or custom pattern).
5. Call `FastLED.show()`.

**Breathe Algorithm:**

```
brightness = BASE + AMPLITUDE × sin(2π × millis() / PERIOD_MS)
```

Where `BASE` = 40, `AMPLITUDE` = 88, `PERIOD_MS` = 2000 (idle) or 4000 (disconnected). Applied to all 12 LEDs uniformly.

**Public Functions:**

```
void  leds_init()                                // FastLED.addLeds(), set brightness
void  leds_update()                              // called at 50 Hz; runs state machine
void  leds_set_profile_color(uint32 rgb)         // update tracking color
void  leds_trigger_sip_flash()                   // queue SIP_FLASH transient
void  leds_trigger_profile_switch(uint32 rgb)    // queue PROF_SWITCH transient
void  leds_trigger_tare_confirm()                // queue TARE_CONFIRM transient
void  leds_trigger_caffeine_warning()            // activate fast pulse overlay
void  leds_trigger_error()                       // activate ERROR state
void  leds_clear_error()                         // return to previous base state
void  leds_set_custom(uint8 mode, uint8 r, uint8 g, uint8 b, uint8 bright)
void  leds_set_base_state(LedBaseState state)    // BLE_DISCON, IDLE, TRACKING, CUSTOM
void  leds_set_calibration_mode(bool on)         // solid yellow when true
```

---

### 5.5 · BLE GATT Service (`ble_service.h / ble_service.cpp`)

**Responsibilities:** Initialize NimBLE server, define service and characteristics, handle client connections, push notifications, process write callbacks.

**Server Lifecycle:**

```
setup()
  │
  ├── NimBLEDevice::init("CaffTrak-XXXX")     // name from MAC
  ├── NimBLEDevice::setPower(ESP_PWR_LVL_P6)   // +6 dBm TX power
  ├── Create NimBLEServer
  │     └── Set connection callbacks (onConnect, onDisconnect)
  ├── Create NimBLEService (SERVICE_UUID)
  │     ├── Create Weight Characteristic       (Read, Notify)
  │     ├── Create Sip Event Characteristic    (Notify)
  │     ├── Create NFC Tag Characteristic      (Read, Notify)
  │     ├── Create LED Command Characteristic  (Write)      → callback
  │     ├── Create Device Status Characteristic(Read, Notify)
  │     ├── Create Tare Command Characteristic (Write)      → callback
  │     ├── Create Active Profile Characteristic(R, W, N)   → callback
  │     └── Create Profile Sync Characteristic (Write)      → callback
  ├── Service → start()
  └── Start advertising (ADV_INTERVAL_FAST)
```

**Write Callback Dispatch Table:**

| Characteristic | Payload | Action |
|---|---|---|
| LED Command (0xCAF4) | `[mode, R, G, B, brightness]` (5 bytes) | Call `leds_set_custom(mode, R, G, B, brightness)` |
| Tare Command (0xCAF6) | `0x01` = tare, `0x02` = enter calibration | Call `weight_tare()` or set calibration mode flag |
| Active Profile (0xCAF7) | `[index]` (1 byte) | Call `profiles_set_active(index)`, update LEDs |
| Profile Sync (0xCAF8) | JSON blob (≤128 bytes) | Call `profiles_sync(payload)` |

**Notification Logic:**

Notifications are pushed from the sensor/processing tasks. Each notifiable characteristic has a `last_notify_time` guard to prevent flooding:

```
void ble_notify_weight(float weight_g) {
    if (millis() - last_weight_notify < NOTIFY_MIN_INTERVAL) return;
    if (!client_subscribed_weight) return;
    uint8_t buf[4];
    memcpy(buf, &weight_g, 4);   // little-endian float32
    pWeightChar->setValue(buf, 4);
    pWeightChar->notify();
    last_weight_notify = millis();
}
```

The heartbeat mechanism sends a weight notification at least once per second (`NOTIFY_HEARTBEAT_MS`) while a drink is present, even if the weight hasn't changed by ≥1 g.

**Connection Callbacks:**

```
onConnect:
  → set connected flag
  → push current device status
  → push current active profile index
  → push current weight
  → switch advertising to slow interval
  → leds_set_base_state(IDLE or TRACKING)

onDisconnect:
  → clear connected flag
  → restart advertising at fast interval
  → leds_set_base_state(BLE_DISCON)
  → begin buffering sip events locally
```

**Sip Event Buffer:** When BLE is disconnected, sip events are stored in a circular buffer of 32 entries. On reconnect, buffered events are flushed to the app in order via Sip Event notifications with a 50 ms delay between each to avoid BLE congestion.

**Public Functions:**

```
void  ble_init()                            // full NimBLE setup
bool  ble_is_connected()                    // return connected flag
void  ble_notify_weight(float g)            // push weight
void  ble_notify_sip(uint8 prof_idx, uint32 timestamp, float delta_g)
void  ble_notify_nfc_tag(byte* uid, byte len)
void  ble_notify_status(uint8 status_bits)
void  ble_notify_active_profile(uint8 idx)
void  ble_flush_buffered_events()           // called on reconnect
```

---

### 5.6 · Button Handler (`button.h / button.cpp`)

**Responsibilities:** Register GPIO interrupt, debounce, classify short vs. long press, dispatch to profile manager and weight module.

**State Machine:**

```
             ┌──────────┐
             │  IDLE    │
             │ waiting  │
             │ for press│
             └────┬─────┘
                  │ GPIO 32 falling edge (ISR)
                  │ check: millis() - last_event > DEBOUNCE_MS?
                  │   no → return (bounce)
                  │   yes ↓
             ┌────┴──────────┐
             │  PRESSED      │
             │ start timer   │
             │ (LONG_PRESS_MS│
             │  = 2000 ms)   │
             └────┬──────────┘
                  │
        ┌─────────┴─────────┐
        │                   │
   GPIO rising edge     Timer expires
   before timer         (button still
   (released early)      held)
        │                   │
        ▼                   ▼
   ┌──────────┐      ┌──────────────┐
   │ SHORT    │      │ LONG PRESS   │
   │ PRESS    │      │              │
   │          │      │ weight_tare()│
   │ profiles_│      │ leds_trigger_│
   │ cycle_   │      │ tare_confirm │
   │ next()   │      │ ble_notify   │
   │ leds_    │      │   _status    │
   │ trigger_ │      └──────────────┘
   │ profile_ │
   │ switch() │
   │ ble_     │
   │ notify_  │
   │ active_  │
   │ profile  │
   └──────────┘
```

The ISR itself is minimal — it sets a flag and records the timestamp. Actual processing happens in the button task, which checks the flag every 10 ms. This avoids calling library functions (NVS, BLE) from ISR context.

**Public Functions:**

```
void  button_init()     // pinMode INPUT_PULLUP, attachInterrupt
void  button_check()    // called from task loop; processes state machine
```

---

## 6 · FreeRTOS Task Architecture

### Task Table

| Task Name | Function | Core | Priority | Stack | Trigger |
|---|---|---|---|---|---|
| `nimble_host` | NimBLE stack internal | 0 | 21 (high) | 4096 B | Event-driven (managed by NimBLE) |
| `taskWeight` | Weight sampling loop | 1 | 3 (above normal) | 4096 B | `vTaskDelay(100 ms)` |
| `taskNfc` | NFC polling loop | 1 | 2 (normal) | 4096 B | `vTaskDelay(250 ms)` |
| `taskLed` | LED refresh loop | 1 | 2 (normal) | 2048 B | `vTaskDelay(20 ms)` |
| `taskButton` | Button state machine | 1 | 4 (high) | 2048 B | `vTaskDelay(10 ms)` |
| `taskBleNotify` | Notification dispatcher | 0 | 1 (low) | 4096 B | Event-driven (queue) |

### Task Interaction Diagram

```
Core 0                                    Core 1
─────────────────────                     ──────────────────────────────
                                          
 ┌──────────────┐                          ┌──────────────┐
 │  NimBLE      │                          │  taskButton  │
 │  Host Task   │                          │  (10 ms)     │
 │              │◀── write callbacks ──────│  ISR flag    │
 │  onConnect   │                          └──────┬───────┘
 │  onDisconnect│                                 │ profiles_cycle_next()
 └──────┬───────┘                                 │ weight_tare()
        │                                         ▼
        │                                  ┌──────────────┐
 ┌──────┴───────┐    notify queue          │  taskWeight  │
 │ taskBleNotify│◀─────────────────────────│  (100 ms)    │
 │              │                          │              │
 │ sends weight,│                          │  sip detect  │──── event ──▶ queue
 │ sip events,  │                          │  place/remove│
 │ status, etc. │                          └──────────────┘
 └──────────────┘
                                           ┌──────────────┐
                                           │   taskNfc    │
                                           │  (250 ms)    │
                                           │              │
                                           │ profiles_    │
                                           │ match_nfc()  │──── event ──▶ queue
                                           └──────────────┘

                                           ┌──────────────┐
                                           │   taskLed    │
                                           │  (20 ms)     │
                                           │              │
                                           │ reads state  │
                                           │ from profiles│
                                           │ and weight   │
                                           │ modules      │
                                           └──────────────┘
```

**Inter-task Communication:** A FreeRTOS queue (`xQueueHandle bleEventQueue`, depth 32) connects Core 1 producers (weight, NFC, button, LED) to the Core 0 `taskBleNotify` consumer. Each queue item is a tagged union:

```
BleEvent {
    enum type { WEIGHT, SIP, NFC_TAG, STATUS, ACTIVE_PROFILE }
    union {
        float    weight_g;
        struct { uint8 prof_idx; uint32 timestamp; float delta_g; } sip;
        struct { byte uid[10]; byte len; } nfc;
        uint8    status_bits;
        uint8    profile_idx;
    } data;
}
```

---

## 7 · Boot Sequence

```
ESP32 power-on / reset
        │
        ▼
┌──────────────────┐
│ Arduino setup()  │
│                  │
│ 1. Serial.begin  │  (115200, debug)
│ 2. config pins   │  (INPUT_PULLUP for button, etc.)
│ 3. weight_init() │  → HX711 begin, load NVS cal/tare
│ 4. nfc_init()    │  → SPI begin, MFRC522 PCD_Init
│ 5. leds_init()   │  → FastLED setup, all LEDs off
│ 6. profiles_init()│ → load profiles from NVS
│ 7. button_init() │  → attachInterrupt
│ 8. ble_init()    │  → NimBLE full setup, start advertising
│ 9. Create tasks  │  → xTaskCreatePinnedToCore × 5
│10. Startup LED   │  → brief rainbow sweep (500 ms)
└──────────────────┘
        │
        ▼
┌──────────────────┐
│ Arduino loop()   │
│  (empty — all    │
│   work in tasks) │
└──────────────────┘
```

---

## 8 · Error Handling Strategy

| Error | Detection | Recovery |
|---|---|---|
| HX711 read failure | `hx711.is_ready()` returns false for 10 consecutive attempts | Set error flag, notify status, LED error pattern. Retry every 5 seconds. |
| MFRC522 init failure | `PCD_Init()` return check, version register != 0x91/0x92 | Set NFC disabled flag, skip polling, log warning. System continues with manual profile select. |
| NVS read failure | `Preferences.begin()` returns false | Use hardcoded defaults (Water profile, no calibration). Log error. |
| BLE stack failure | NimBLE init returns error code | Reboot ESP32 via `ESP.restart()` after 3 retries. |
| Watchdog timeout | FreeRTOS task watchdog (8s default) | Auto-reboot. Indicates a task is stuck — debug via serial. |
| Brownout | ESP32 brownout detector interrupt | Reduce LED brightness to 10%, log event. Recovers automatically if voltage stabilizes. |