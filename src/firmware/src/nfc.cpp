#include "nfc.h"
#include "profiles.h"
#include <SPI.h>
#include <MFRC522.h>

// Declared in main.cpp
extern QueueHandle_t bleEventQueue;

// ─────────────────────────────────────────
//  Static state
// ─────────────────────────────────────────
static MFRC522  mfrc522(NFC_SS_PIN, NFC_RST_PIN);
static uint8_t  last_uid[10]     = {0};
static uint8_t  last_uid_len     = 0;
static bool     tag_present      = false;
static uint32_t last_detect_time = 0;
static bool     initialized      = false;
static uint32_t last_init_attempt = 0;

// ─────────────────────────────────────────
//  Helpers
// ─────────────────────────────────────────

static void enqueue_event(BleEvent& evt) {
    if (xQueueSend(bleEventQueue, &evt, 0) != pdTRUE) {
        Serial.println("[WARN] BLE event queue full, NFC event dropped");
    }
}

static bool uid_matches(uint8_t* a, uint8_t a_len, uint8_t* b, uint8_t b_len) {
    if (a_len != b_len) return false;
    return memcmp(a, b, a_len) == 0;
}

// ─────────────────────────────────────────
//  Public API
// ─────────────────────────────────────────

void nfc_init() {
    SPI.begin(SPI_SCK_PIN, SPI_MISO_PIN, SPI_MOSI_PIN, NFC_SS_PIN);
    mfrc522.PCD_Init();

    // Version check: valid MFRC522 should report 0x91 or 0x92
    byte version = mfrc522.PCD_ReadRegister(MFRC522::VersionReg);
    if (version == 0x91 || version == 0x92) {
        initialized = true;
        Serial.printf("[nfc] MFRC522 v%d.0 initialized\n", version == 0x92 ? 2 : 1);
    } else if (version == 0x00 || version == 0xFF) {
        initialized = false;
        Serial.println("[nfc] MFRC522 not detected (check wiring)");
    } else {
        initialized = true;
        Serial.printf("[nfc] MFRC522 unknown version 0x%02X, proceeding\n", version);
    }

    last_init_attempt = millis();
}

void nfc_poll() {
    if (!initialized) {
        if (millis() - last_init_attempt >= NFC_REINIT_INTERVAL_MS) {
            Serial.println("[nfc] Attempting re-initialization...");
            nfc_init();  // nfc_init() sets last_init_attempt
        }
        return;
    }

    // 1. Check for tag presence
    if (!mfrc522.PICC_IsNewCardPresent()) {
        tag_present = false;
        return;
    }

    // 2. Read card serial
    if (!mfrc522.PICC_ReadCardSerial()) {
        return;
    }

    uint8_t uid[10];
    uint8_t uid_len = mfrc522.uid.size;
    if (uid_len > 10) uid_len = 10;
    memcpy(uid, mfrc522.uid.uidByte, uid_len);

    // 3. Debounce: same UID within NFC_DEBOUNCE_MS → suppress
    if (uid_matches(uid, uid_len, last_uid, last_uid_len) &&
        (millis() - last_detect_time < NFC_DEBOUNCE_MS)) {
        mfrc522.PICC_HaltA();
        return;
    }

    // 4. New tag detected
    memcpy(last_uid, uid, uid_len);
    last_uid_len = uid_len;
    tag_present = true;
    last_detect_time = millis();

    Serial.printf("[nfc] Tag detected, UID (%d bytes): ", uid_len);
    for (uint8_t i = 0; i < uid_len; i++) {
        Serial.printf("%02X", uid[i]);
    }
    Serial.println();

    // Enqueue NFC tag event
    BleEvent nfc_evt;
    nfc_evt.type = BLE_EVT_NFC_TAG;
    memcpy(nfc_evt.data.nfc.uid, uid, uid_len);
    nfc_evt.data.nfc.len = uid_len;
    enqueue_event(nfc_evt);

    // Try to match profile
    if (profiles_match_nfc(uid, uid_len)) {
        BleEvent prof_evt;
        prof_evt.type = BLE_EVT_ACTIVE_PROFILE;
        prof_evt.data.profile_idx = profiles_get_active_index();
        enqueue_event(prof_evt);
    }

    // 5. Halt the card
    mfrc522.PICC_HaltA();
}

bool nfc_is_tag_present() {
    return tag_present;
}

uint8_t* nfc_get_last_uid() {
    return last_uid;
}

uint8_t nfc_get_last_uid_len() {
    return last_uid_len;
}

bool nfc_has_error() {
    return !initialized;
}
