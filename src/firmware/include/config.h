#ifndef CAFFTRAK_CONFIG_H
#define CAFFTRAK_CONFIG_H

#include <Arduino.h>

// ─────────────────────────────────────────
//  GPIO Pin Assignments
// ─────────────────────────────────────────
#define HX711_DOUT_PIN      16
#define HX711_SCK_PIN       17
#define NFC_SS_PIN           5
#define NFC_RST_PIN         22
#define NFC_IRQ_PIN         21
#define LED_DATA_PIN        27
#define BUTTON_PIN          32

// ─────────────────────────────────────────
//  SPI Bus (VSPI — used by MFRC522)
// ─────────────────────────────────────────
#define SPI_MOSI_PIN        23
#define SPI_MISO_PIN        19
#define SPI_SCK_PIN         18

// ─────────────────────────────────────────
//  LED Configuration
// ─────────────────────────────────────────
#define NUM_LEDS            79
#define DEFAULT_BRIGHTNESS  153
#define MAX_BRIGHTNESS      153
#define FW_VERSION          "3.0-sprint5"

// ─────────────────────────────────────────
//  Weight Processing
// ─────────────────────────────────────────
#define WEIGHT_SAMPLE_INTERVAL_MS   100   // 10 Hz
#define WEIGHT_AVG_SAMPLES            4
#define MAX_CONSECUTIVE_ERRORS      10

// Raw ADC thresholds (detection uses raw values, not calibrated grams)
#define RAW_PLACE_DELTA         30000L  // raw increase to detect drink placed
#define RAW_REMOVE_DELTA        30000L  // raw decrease to detect cup lifted
#define RAW_SIP_DELTA            4000L  // raw decrease to register as sip
#define RAW_STABLE_VARIANCE       500L  // max raw variance for stability
#define STABLE_WINDOW_MS           200  // ms of stable readings before acting

// Calibrated-gram range check (for BLE display only)
#define OUT_OF_RANGE_LOW          -10.0f
#define OUT_OF_RANGE_HIGH        2000.0f

// ─────────────────────────────────────────
//  NFC
// ─────────────────────────────────────────
#define NFC_POLL_INTERVAL_MS       250   // 4 Hz
#define NFC_DEBOUNCE_MS           1000
#define NFC_REINIT_INTERVAL_MS 30000  // 30s between re-init attempts

// ─────────────────────────────────────────
//  Button
// ─────────────────────────────────────────
#define BUTTON_DEBOUNCE_MS          50
#define LONG_PRESS_MS             2000

// ─────────────────────────────────────────
//  BLE
// ─────────────────────────────────────────
#define BLE_SERVICE_UUID        "0000CAFF-0000-1000-8000-00805F9B34FB"
#define CHAR_WEIGHT_UUID        "0000CAF1-0000-1000-8000-00805F9B34FB"
#define CHAR_SIP_EVENT_UUID     "0000CAF2-0000-1000-8000-00805F9B34FB"
#define CHAR_NFC_TAG_UUID       "0000CAF3-0000-1000-8000-00805F9B34FB"
#define CHAR_LED_CMD_UUID       "0000CAF4-0000-1000-8000-00805F9B34FB"
#define CHAR_STATUS_UUID        "0000CAF5-0000-1000-8000-00805F9B34FB"
#define CHAR_TARE_CMD_UUID      "0000CAF6-0000-1000-8000-00805F9B34FB"
#define CHAR_ACTIVE_PROF_UUID   "0000CAF7-0000-1000-8000-00805F9B34FB"
#define CHAR_PROF_SYNC_UUID     "0000CAF8-0000-1000-8000-00805F9B34FB"
#define CHAR_SETTINGS_UUID      "0000CAF9-0000-1000-8000-00805F9B34FB"

#define BLE_DEVICE_NAME_PREFIX  "CaffTrak-"
#define ADV_INTERVAL_FAST_MS     100
#define ADV_INTERVAL_SLOW_MS     500
#define NOTIFY_MIN_INTERVAL_MS   100
#define NOTIFY_HEARTBEAT_MS         1000
#define DEV_WEIGHT_LOG_INTERVAL_MS  10000  // 10s serial weight report (DEV_MODE only)

// ─────────────────────────────────────────
//  Profiles
// ─────────────────────────────────────────
#define MAX_PROFILES             8
#define DEFAULT_PROFILE_NAME     "Water"
#define DEFAULT_PROFILE_COLOR    0x0077FF
#define NVS_NAMESPACE            "cafftrak"
#define NVS_KEY_PROFILES         "profiles"
#define NVS_KEY_CAL_FACTOR       "cal_factor"
#define NVS_KEY_TARE_OFFSET      "tare_off"
#define NVS_KEY_SETTINGS         "settings"

// ─────────────────────────────────────────
//  Coaster Settings (CAF9) Defaults
// ─────────────────────────────────────────
#define DEFAULT_REMOVAL_TIMEOUT_S    10
#define DEFAULT_SIP_SENSITIVITY       1   // 0=low, 1=medium, 2=high
#define DEFAULT_PLACE_SENSITIVITY     1
#define SETTINGS_PAYLOAD_SIZE         6

// ─────────────────────────────────────────
//  FreeRTOS Task Config
// ─────────────────────────────────────────
#define TASK_WEIGHT_STACK       4096
#define TASK_NFC_STACK          4096
#define TASK_LED_STACK          2048
#define TASK_BUTTON_STACK       2048
#define TASK_BLE_NOTIFY_STACK   4096

#define TASK_WEIGHT_PRIORITY       3
#define TASK_NFC_PRIORITY          2
#define TASK_LED_PRIORITY          2
#define TASK_BUTTON_PRIORITY       4
#define TASK_BLE_NOTIFY_PRIORITY   1

#define BLE_EVENT_QUEUE_DEPTH     32
#define WDT_TIMEOUT_S             8   // Task watchdog timeout (auto-reboot)
#define WDT_IDLE_CHECK_MS      5000   // bleNotify queue receive timeout for WDT reset

// ─────────────────────────────────────────
//  Data Structures
// ─────────────────────────────────────────

// Drink profile stored in NVS and synced via BLE
struct DrinkProfile {
    char     name[20];              // display name (null-terminated)
    float    caffeine_mg_per_ml;    // caffeine concentration; 0 = uncaffeinated
    uint32_t color_rgb;             // packed 0x00RRGGBB
    uint8_t  nfc_uid[10];           // bound NFC tag UID (all zeros = unbound)
    uint8_t  nfc_uid_len;           // 0 if unbound
};

// Tagged union for inter-core BLE event queue
enum BleEventType {
    BLE_EVT_WEIGHT,
    BLE_EVT_SIP,
    BLE_EVT_NFC_TAG,
    BLE_EVT_STATUS,
    BLE_EVT_ACTIVE_PROFILE,
    BLE_EVT_CONNECTED,
    BLE_EVT_DISCONNECTED
};

struct BleEvent {
    BleEventType type;
    union {
        float weight_g;
        struct {
            uint8_t  prof_idx;
            uint32_t timestamp;
            float    delta_g;
        } sip;
        struct {
            uint8_t uid[10];
            uint8_t len;
        } nfc;
        uint8_t status_bits;
        uint8_t profile_idx;
    } data;
};

// LED base states for the pattern state machine
enum LedBaseState {
    LED_STATE_BLE_DISCON,
    LED_STATE_IDLE,
    LED_STATE_TRACKING,
    LED_STATE_CUSTOM
};

#endif // CAFFTRAK_CONFIG_H
