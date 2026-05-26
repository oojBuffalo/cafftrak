#include "ble_service.h"
#include "profiles.h"
#include "weight.h"
#include "leds.h"
#include <NimBLEDevice.h>
#include <Preferences.h>
#include <esp_mac.h>

// ─────────────────────────────────────────
//  Static state
// ─────────────────────────────────────────
static NimBLEServer*         pServer      = nullptr;
static NimBLECharacteristic* pWeightChar  = nullptr;  // CAF1
static NimBLECharacteristic* pSipChar     = nullptr;  // CAF2
static NimBLECharacteristic* pNfcChar     = nullptr;  // CAF3
static NimBLECharacteristic* pLedCmdChar  = nullptr;  // CAF4
static NimBLECharacteristic* pStatusChar  = nullptr;  // CAF5
static NimBLECharacteristic* pTareCmdChar = nullptr;  // CAF6
static NimBLECharacteristic* pActiveProfChar = nullptr; // CAF7
static NimBLECharacteristic* pProfSyncChar   = nullptr; // CAF8

static volatile bool connected        = false;

// Declared in main.cpp
extern QueueHandle_t bleEventQueue;
static uint32_t last_weight_notify   = 0;

// Sip event ring buffer for offline buffering
struct BufferedSip {
    uint8_t  prof_idx;
    uint32_t timestamp;
    float    delta_g;
};
static const uint8_t SIP_BUFFER_SIZE = 32;
static BufferedSip   sip_buffer[32];
static uint8_t       sip_buf_head = 0;
static uint8_t       sip_buf_tail = 0;
static uint8_t       sip_buf_count = 0;

// Calibration state (managed by tare command callback)
static bool cal_active = false;

// ─────────────────────────────────────────
//  Coaster settings (CAF9)
// ─────────────────────────────────────────
static NimBLECharacteristic* pSettingsChar = nullptr;  // CAF9

struct CoasterSettings {
    uint8_t removal_timeout_s;
    uint8_t sip_sensitivity;
    uint8_t place_sensitivity;
    uint8_t reserved[3];
};

static CoasterSettings settings = {
    DEFAULT_REMOVAL_TIMEOUT_S,
    DEFAULT_SIP_SENSITIVITY,
    DEFAULT_PLACE_SENSITIVITY,
    {0, 0, 0}
};

// Sensitivity → raw threshold mapping
static const long SIP_THRESHOLDS[3]   = {6000, 4000, 2000};
static const long PLACE_THRESHOLDS[3] = {40000, 30000, 20000};

static void settings_load_from_nvs() {
    Preferences prefs;
    if (prefs.begin(NVS_NAMESPACE, true)) {
        size_t len = prefs.getBytesLength(NVS_KEY_SETTINGS);
        if (len == SETTINGS_PAYLOAD_SIZE) {
            prefs.getBytes(NVS_KEY_SETTINGS, &settings, SETTINGS_PAYLOAD_SIZE);
        } else if (len > 0) {
            Serial.printf("[ble] Settings NVS size mismatch (%d != %d), using defaults\n",
                          (int)len, SETTINGS_PAYLOAD_SIZE);
        }
        prefs.end();
    }

    // Validate and clamp
    bool corrected = false;
    if (settings.removal_timeout_s < 1 || settings.removal_timeout_s > 60) {
        settings.removal_timeout_s = DEFAULT_REMOVAL_TIMEOUT_S;
        corrected = true;
    }
    if (settings.sip_sensitivity > 2) {
        settings.sip_sensitivity = DEFAULT_SIP_SENSITIVITY;
        corrected = true;
    }
    if (settings.place_sensitivity > 2) {
        settings.place_sensitivity = DEFAULT_PLACE_SENSITIVITY;
        corrected = true;
    }

    if (corrected) {
        Serial.println("[ble] Corrected invalid settings from NVS");
    }
    Serial.printf("[ble] Settings loaded: timeout=%ds, sip_sens=%d, place_sens=%d\n",
                  settings.removal_timeout_s, settings.sip_sensitivity, settings.place_sensitivity);
}

static void settings_save_to_nvs() {
    Preferences prefs;
    if (prefs.begin(NVS_NAMESPACE, false)) {
        prefs.putBytes(NVS_KEY_SETTINGS, &settings, SETTINGS_PAYLOAD_SIZE);
        prefs.end();
    }
}

// ─────────────────────────────────────────
//  Helpers
// ─────────────────────────────────────────

uint8_t ble_build_status_bits() {
    return (weight_is_drink_present() ? 0x01 : 0)
         | (cal_active ? 0x04 : 0)
         | (weight_has_error() ? 0x08 : 0);
}

bool ble_is_calibrating() {
    return cal_active;
}

static void sip_buffer_push(uint8_t prof_idx, uint32_t timestamp, float delta_g) {
    sip_buffer[sip_buf_head].prof_idx  = prof_idx;
    sip_buffer[sip_buf_head].timestamp = timestamp;
    sip_buffer[sip_buf_head].delta_g   = delta_g;
    sip_buf_head = (sip_buf_head + 1) % SIP_BUFFER_SIZE;
    if (sip_buf_count < SIP_BUFFER_SIZE) {
        sip_buf_count++;
    } else {
        // Overwrite oldest
        sip_buf_tail = (sip_buf_tail + 1) % SIP_BUFFER_SIZE;
    }
}

static void start_advertising(bool fast) {
    NimBLEAdvertising* pAdvertising = NimBLEDevice::getAdvertising();
    // NimBLE uses 0.625ms units
    uint16_t interval = fast ? 160 : 800;  // 100ms or 500ms
    pAdvertising->setMinInterval(interval);
    pAdvertising->setMaxInterval(interval);
    pAdvertising->start();
}

// ─────────────────────────────────────────
//  Connection callbacks
// ─────────────────────────────────────────

class ServerCallbacks : public NimBLEServerCallbacks {
    void onConnect(NimBLEServer* pServer, ble_gap_conn_desc* desc) override {
        connected = true;
        Serial.printf("[ble] Client connected — addr: %s\n",
                      NimBLEAddress(desc->peer_ota_addr).toString().c_str());

        // All GATT work moves to taskBleNotify via queue
        BleEvent evt;
        evt.type = BLE_EVT_CONNECTED;
        if (xQueueSend(bleEventQueue, &evt, 0) != pdTRUE) {
            Serial.println("[WARN] BLE event queue full, connect event dropped");
        }
    }

    void onDisconnect(NimBLEServer* pServer) override {
        connected = false;
        Serial.println("[ble] Client disconnected");

        // Restart fast advertising (safe — no GATT ops)
        start_advertising(true);

        BleEvent evt;
        evt.type = BLE_EVT_DISCONNECTED;
        if (xQueueSend(bleEventQueue, &evt, 0) != pdTRUE) {
            Serial.println("[WARN] BLE event queue full, disconnect event dropped");
        }
    }
};

// ─────────────────────────────────────────
//  Write callbacks
// ─────────────────────────────────────────

// CAF4: LED Command [mode, R, G, B, brightness]
class LedCmdCallback : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* pChar) override {
        NimBLEAttValue val = pChar->getValue();
        if (val.size() >= 5) {
            const uint8_t* d = val.data();
            leds_set_custom(d[0], d[1], d[2], d[3], d[4]);
            Serial.printf("[ble] LED cmd: mode=%d rgb=(%d,%d,%d) bright=%d\n",
                          d[0], d[1], d[2], d[3], d[4]);
        }
    }
};

// CAF6: Tare / Calibration commands
class TareCmdCallback : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* pChar) override {
        NimBLEAttValue val = pChar->getValue();
        if (val.size() < 1) return;
        const uint8_t* d = val.data();

        switch (d[0]) {
            case 0x01:  // Tare
                weight_tare();
                leds_trigger_tare_confirm();
                Serial.println("[ble] Tare command");
                break;

            case 0x02:  // Enter calibration mode
                cal_active = true;
                leds_set_calibration_mode(true);
                Serial.println("[ble] Enter calibration mode");
                break;

            case 0x03:  // Confirm calibration with known weight
                if (val.size() >= 5) {
                    float known_g;
                    memcpy(&known_g, &d[1], 4);
                    weight_calibrate(known_g);
                    cal_active = false;
                    leds_set_calibration_mode(false);
                    Serial.printf("[ble] Calibrate with %.1fg\n", known_g);
                }
                break;

            case 0x04:  // Cancel calibration
                cal_active = false;
                leds_set_calibration_mode(false);
                Serial.println("[ble] Cancel calibration");
                break;
        }

        // Notify updated status
        uint8_t status = ble_build_status_bits();
        pStatusChar->setValue(&status, 1);
        pStatusChar->notify();
    }
};

// CAF7: Active Profile index
class ActiveProfCallback : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* pChar) override {
        NimBLEAttValue val = pChar->getValue();
        if (val.size() >= 1) {
            uint8_t idx = val.data()[0];
            profiles_set_active(idx);

            DrinkProfile* active = profiles_get_active();
            leds_set_profile_color(active->color_rgb);
            if (weight_is_drink_present()) {
                leds_set_base_state(LED_STATE_TRACKING);
            }

            // Notify back to confirm
            uint8_t confirmed = profiles_get_active_index();
            pActiveProfChar->setValue(&confirmed, 1);
            pActiveProfChar->notify();

            Serial.printf("[ble] Active profile set to %d\n", confirmed);
        }
    }
};

// CAF8: Profile Sync (JSON, Write With Response)
class ProfSyncCallback : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* pChar) override {
        NimBLEAttValue val = pChar->getValue();
        if (val.size() > 0) {
            // Null-terminate the JSON string
            char json[513];
            size_t len = val.size();
            if (len > 512) len = 512;
            memcpy(json, val.data(), len);
            json[len] = '\0';

            profiles_sync(json);

            // Notify updated active profile
            uint8_t idx = profiles_get_active_index();
            pActiveProfChar->setValue(&idx, 1);
            pActiveProfChar->notify();

            // Update LED color
            DrinkProfile* active = profiles_get_active();
            leds_set_profile_color(active->color_rgb);

            Serial.printf("[ble] Profile sync received (%d bytes)\n", (int)len);
        }
    }
};

// CAF9: Coaster Settings (Write With Response)
class SettingsCallback : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* pChar) override {
        NimBLEAttValue val = pChar->getValue();
        if (val.size() >= SETTINGS_PAYLOAD_SIZE) {
            memcpy(&settings, val.data(), SETTINGS_PAYLOAD_SIZE);

            // Clamp
            if (settings.removal_timeout_s < 1) settings.removal_timeout_s = 1;
            if (settings.removal_timeout_s > 60) settings.removal_timeout_s = 60;
            if (settings.sip_sensitivity > 2) settings.sip_sensitivity = DEFAULT_SIP_SENSITIVITY;
            if (settings.place_sensitivity > 2) settings.place_sensitivity = DEFAULT_PLACE_SENSITIVITY;

            settings_save_to_nvs();

            // Update characteristic value so future reads return the new settings
            pSettingsChar->setValue((uint8_t*)&settings, SETTINGS_PAYLOAD_SIZE);

            Serial.printf("[ble] Settings updated: timeout=%ds, sip_sens=%d, place_sens=%d\n",
                          settings.removal_timeout_s, settings.sip_sensitivity, settings.place_sensitivity);
        }
    }
};

// Static callback instances
static ServerCallbacks    serverCb;
static LedCmdCallback     ledCmdCb;
static TareCmdCallback    tareCmdCb;
static ActiveProfCallback activeProfCb;
static ProfSyncCallback   profSyncCb;
static SettingsCallback   settingsCb;

// ─────────────────────────────────────────
//  Public API
// ─────────────────────────────────────────

void ble_init() {
    settings_load_from_nvs();

    // Build device name from MAC
    uint8_t mac[6];
    esp_read_mac(mac, ESP_MAC_BT);
    char name[20];
    snprintf(name, sizeof(name), "%s%02X%02X", BLE_DEVICE_NAME_PREFIX, mac[4], mac[5]);

    NimBLEDevice::init(name);
    NimBLEDevice::setPower(ESP_PWR_LVL_P6);

    // Create server
    pServer = NimBLEDevice::createServer();
    pServer->setCallbacks(&serverCb);

    // Create service
    NimBLEService* pService = pServer->createService(BLE_SERVICE_UUID);

    // Create characteristics
    pWeightChar = pService->createCharacteristic(
        CHAR_WEIGHT_UUID,
        NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::NOTIFY
    );

    pSipChar = pService->createCharacteristic(
        CHAR_SIP_EVENT_UUID,
        NIMBLE_PROPERTY::NOTIFY
    );

    pNfcChar = pService->createCharacteristic(
        CHAR_NFC_TAG_UUID,
        NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::NOTIFY
    );

    pLedCmdChar = pService->createCharacteristic(
        CHAR_LED_CMD_UUID,
        NIMBLE_PROPERTY::WRITE_NR
    );
    pLedCmdChar->setCallbacks(&ledCmdCb);

    pStatusChar = pService->createCharacteristic(
        CHAR_STATUS_UUID,
        NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::NOTIFY
    );

    pTareCmdChar = pService->createCharacteristic(
        CHAR_TARE_CMD_UUID,
        NIMBLE_PROPERTY::WRITE_NR
    );
    pTareCmdChar->setCallbacks(&tareCmdCb);

    pActiveProfChar = pService->createCharacteristic(
        CHAR_ACTIVE_PROF_UUID,
        NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::NOTIFY
    );
    pActiveProfChar->setCallbacks(&activeProfCb);

    pProfSyncChar = pService->createCharacteristic(
        CHAR_PROF_SYNC_UUID,
        NIMBLE_PROPERTY::WRITE
    );
    pProfSyncChar->setCallbacks(&profSyncCb);

    pSettingsChar = pService->createCharacteristic(
        CHAR_SETTINGS_UUID,
        NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::WRITE
    );
    pSettingsChar->setCallbacks(&settingsCb);
    pSettingsChar->setValue((uint8_t*)&settings, SETTINGS_PAYLOAD_SIZE);

    // Start service
    pService->start();

    // Start advertising (fast interval)
    NimBLEAdvertising* pAdvertising = NimBLEDevice::getAdvertising();
    pAdvertising->addServiceUUID(BLE_SERVICE_UUID);
    start_advertising(true);

    Serial.printf("[ble] GATT server started as '%s'\n", name);
}

bool ble_is_connected() {
    return connected;
}

void ble_notify_weight(float g) {
    if (!connected) return;
    if (millis() - last_weight_notify < NOTIFY_MIN_INTERVAL_MS) return;

    uint8_t buf[4];
    memcpy(buf, &g, 4);
    pWeightChar->setValue(buf, 4);
    pWeightChar->notify();
    last_weight_notify = millis();
}

void ble_notify_sip(uint8_t prof_idx, uint32_t timestamp, float delta_g) {
    if (!connected) {
        // Buffer for later
        sip_buffer_push(prof_idx, timestamp, delta_g);
        return;
    }

    uint8_t buf[9];
    buf[0] = prof_idx;
    memcpy(&buf[1], &timestamp, 4);
    memcpy(&buf[5], &delta_g, 4);
    pSipChar->setValue(buf, 9);
    pSipChar->notify();
}

void ble_notify_nfc_tag(uint8_t* uid, uint8_t len) {
    if (!connected) return;
    if (len > 10) len = 10;
    pNfcChar->setValue(uid, len);
    pNfcChar->notify();
}

void ble_notify_status(uint8_t status_bits) {
    if (!connected) return;
    pStatusChar->setValue(&status_bits, 1);
    pStatusChar->notify();
}

void ble_notify_active_profile(uint8_t idx) {
    if (!connected) return;
    pActiveProfChar->setValue(&idx, 1);
    pActiveProfChar->notify();
}

void ble_flush_buffered_events() {
    if (sip_buf_count == 0) return;

    Serial.printf("[ble] Flushing %d buffered sip events\n", sip_buf_count);

    while (sip_buf_count > 0) {
        if (!connected) {
            Serial.printf("[ble] Disconnected during flush, %d events preserved\n", sip_buf_count);
            return;
        }

        // Copy by value and advance tail BEFORE notify to prevent
        // duplicate sends if disconnect occurs between notify and advance
        BufferedSip sip = sip_buffer[sip_buf_tail];
        sip_buf_tail = (sip_buf_tail + 1) % SIP_BUFFER_SIZE;
        sip_buf_count--;

        uint8_t buf[9];
        buf[0] = sip.prof_idx;
        memcpy(&buf[1], &sip.timestamp, 4);
        memcpy(&buf[5], &sip.delta_g, 4);
        pSipChar->setValue(buf, 9);
        pSipChar->notify();

        // 50ms delay between each to avoid BLE congestion
        vTaskDelay(pdMS_TO_TICKS(50));
    }
}

uint8_t ble_get_removal_timeout() {
    return settings.removal_timeout_s;
}

long ble_get_sip_threshold() {
    return SIP_THRESHOLDS[settings.sip_sensitivity];
}

long ble_get_place_threshold() {
    return PLACE_THRESHOLDS[settings.place_sensitivity];
}

long ble_get_remove_threshold() {
    return PLACE_THRESHOLDS[settings.place_sensitivity];
}
