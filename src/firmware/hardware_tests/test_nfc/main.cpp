#include <Arduino.h>
#include <SPI.h>
#include <MFRC522.h>

// ─────────────────────────────────────────
//  Pin assignments (self-contained)
// ─────────────────────────────────────────
#define SPI_SCK_PIN   18
#define SPI_MISO_PIN  19
#define SPI_MOSI_PIN  23
#define NFC_SS_PIN     5
#define NFC_RST_PIN   22
#define BUTTON_PIN    27

// ─────────────────────────────────────────
//  Button config
// ─────────────────────────────────────────
#define BUTTON_DEBOUNCE_MS   50
#define LONG_PRESS_MS      2000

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
//  NFC state
// ─────────────────────────────────────────
static MFRC522  mfrc522(NFC_SS_PIN, NFC_RST_PIN);
static uint32_t scan_count    = 0;
static uint32_t last_poll     = 0;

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
static void print_diagnostics() {
    byte version = mfrc522.PCD_ReadRegister(MFRC522::VersionReg);
    if (version == 0x91) {
        Serial.println("[nfc] MFRC522 v1.0 detected");
    } else if (version == 0x92) {
        Serial.println("[nfc] MFRC522 v2.0 detected");
    } else if (version == 0x00 || version == 0xFF) {
        Serial.printf("[nfc] MFRC522 NOT DETECTED (version=0x%02X) — check SPI wiring!\n", version);
    } else {
        Serial.printf("[nfc] MFRC522 unknown version 0x%02X\n", version);
    }

    // Antenna status: TxControlReg bits 0-1 enable antenna driver pins
    byte txControl = mfrc522.PCD_ReadRegister(MFRC522::TxControlReg);
    Serial.printf("[nfc] Antenna: %s (TxControl=0x%02X)\n",
                  (txControl & 0x03) == 0x03 ? "ON" : "OFF", txControl);

    // Receiver gain
    byte gain = mfrc522.PCD_ReadRegister(MFRC522::RFCfgReg) & 0x70;
    Serial.printf("[nfc] Rx gain: 0x%02X (%s)\n", gain,
                  gain == 0x70 ? "max (48dB)" :
                  gain == 0x40 ? "mid (33dB)" :
                  gain == 0x00 ? "min (18dB)" : "other");
}

static void enable_antenna() {
    // PCD_Init() calls PCD_AntennaOn() internally, but on some clones
    // the write doesn't stick on the first try.  Force it explicitly and
    // verify with a read-back.
    for (int attempt = 0; attempt < 3; attempt++) {
        mfrc522.PCD_AntennaOn();
        delay(10);
        byte val = mfrc522.PCD_ReadRegister(MFRC522::TxControlReg);
        if ((val & 0x03) == 0x03) {
            Serial.printf("[nfc] Antenna enabled on attempt %d (TxControl=0x%02X)\n",
                          attempt + 1, val);
            return;
        }
        Serial.printf("[nfc] Antenna enable attempt %d failed (TxControl=0x%02X), retrying...\n",
                      attempt + 1, val);
        // Try a direct write (bypass read-modify-write)
        mfrc522.PCD_WriteRegister(MFRC522::TxControlReg, val | 0x03);
        delay(10);
    }

    // Final check
    byte val = mfrc522.PCD_ReadRegister(MFRC522::TxControlReg);
    Serial.printf("[nfc] WARNING: antenna still OFF after 3 attempts (TxControl=0x%02X)\n", val);
    Serial.println("[nfc] Possible hardware issue — check antenna solder joints and 3.3V supply");
}

static void init_reader() {
    mfrc522.PCD_Init();
    delay(50);

    // Set antenna gain to maximum — critical for clone modules and
    // breadboard setups where antenna coupling is weak
    mfrc522.PCD_SetAntennaGain(mfrc522.RxGain_max);

    // Increase communication timeout from default 25ms to 50ms.
    // 7-byte UID tags (NTAG215) need two anticollision cascade levels,
    // which takes longer — especially with a weak RF field (low VCC).
    // PCD_Init sets TPreScaler=169 → 40kHz (25µs period).
    // Reload 0x07D0 = 2000 → 2000 × 25µs = 50ms timeout.
    mfrc522.PCD_WriteRegister(MFRC522::TReloadRegH, 0x07);
    mfrc522.PCD_WriteRegister(MFRC522::TReloadRegL, 0xD0);

    enable_antenna();
    print_diagnostics();
}

// ─────────────────────────────────────────
//  setup()
// ─────────────────────────────────────────
void setup() {
    Serial.begin(115200);
    delay(500);
    Serial.println();
    Serial.println("========================================");
    Serial.println("  CaffTrak NFC Test");
    Serial.println("========================================");
    Serial.println("Short press: re-init reader");
    Serial.println("Long press:  self-test + diagnostics");
    Serial.println();

    // Button
    pinMode(BUTTON_PIN, INPUT_PULLUP);
    attachInterrupt(digitalPinToInterrupt(BUTTON_PIN), button_isr, FALLING);

    // SPI + MFRC522
    SPI.begin(SPI_SCK_PIN, SPI_MISO_PIN, SPI_MOSI_PIN, NFC_SS_PIN);
    init_reader();

    Serial.println("[nfc] Ready — present a tag...");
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

        // Long press: self-test
        if (pin_low && held >= LONG_PRESS_MS && !long_fired) {
            long_fired = true;
            last_event_time = now;

            Serial.println();
            Serial.println("[button] Long press — running self-test...");
            print_diagnostics();
            bool result = mfrc522.PCD_PerformSelfTest();
            Serial.printf("[nfc] Self-test: %s\n", result ? "PASS" : "FAIL");
            if (!result) {
                Serial.println("[nfc] NOTE: clone modules commonly fail self-test but work fine for tag I/O");
            }
            // Self-test leaves reader in test mode, must re-init
            init_reader();
            Serial.println("[nfc] Reader re-initialized after self-test");
            Serial.println();
        }

        // Release
        if (!pin_low) {
            if (!long_fired && held >= BUTTON_DEBOUNCE_MS) {
                last_event_time = now;
                Serial.println();
                Serial.println("[button] Short press — re-initializing reader...");
                init_reader();
                Serial.println();
            }
            button_pressed = false;
        }
    }

    // ── NFC polling (every 250ms) ────────
    if (now - last_poll >= 250) {
        last_poll = now;

        // Step 1: REQA — any ISO 14443-3A tag (MIFARE Classic, NTAG, Ultralight) responds
        byte atqa[2];
        byte atqa_size = sizeof(atqa);
        MFRC522::StatusCode reqStatus = mfrc522.PICC_RequestA(atqa, &atqa_size);

        if (reqStatus != MFRC522::STATUS_OK) {
            // No tag in field — try WUPA to also wake halted tags
            reqStatus = mfrc522.PICC_WakeupA(atqa, &atqa_size);
            if (reqStatus != MFRC522::STATUS_OK) {
                return;
            }
        }

        // Step 2: Anticollision + Select (handles 4-byte and 7-byte UIDs)
        // Retry up to 3 times — 7-byte UID cascade is marginal at low VCC
        bool selected = false;
        for (int attempt = 0; attempt < 3; attempt++) {
            if (mfrc522.PICC_ReadCardSerial()) {
                selected = true;
                break;
            }
        }
        if (!selected) {
            Serial.printf("[nfc] ATQA=%02X%02X but Select failed (3 attempts)\n",
                          atqa[0], atqa[1]);
            return;
        }

        scan_count++;

        // UID
        Serial.printf("[nfc] Tag #%lu  UID(%d): ", (unsigned long)scan_count, mfrc522.uid.size);
        for (uint8_t i = 0; i < mfrc522.uid.size; i++) {
            Serial.printf("%02X", mfrc522.uid.uidByte[i]);
        }

        // ATQA + SAK + type name
        MFRC522::PICC_Type type = mfrc522.PICC_GetType(mfrc522.uid.sak);
        Serial.printf("  SAK=%02X  ATQA=%02X%02X  Type: %s",
                      mfrc522.uid.sak, atqa[0], atqa[1],
                      mfrc522.PICC_GetTypeName(type));

        // Annotate known tag families
        if (mfrc522.uid.size == 7 && mfrc522.uid.sak == 0x00) {
            Serial.print("  [NTAG/Ultralight family]");
        } else if (mfrc522.uid.size == 4 && mfrc522.uid.sak == 0x08) {
            Serial.print("  [MIFARE Classic 1K]");
        } else if (mfrc522.uid.size == 4 && mfrc522.uid.sak == 0x18) {
            Serial.print("  [MIFARE Classic 4K]");
        }
        Serial.println();

        mfrc522.PICC_HaltA();
        mfrc522.PCD_StopCrypto1();
    }
}
