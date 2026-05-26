#include "profiles.h"
#include <Preferences.h>
#include <ArduinoJson.h>

// ─────────────────────────────────────────
//  Static state
// ─────────────────────────────────────────
static DrinkProfile profiles[MAX_PROFILES];
static uint8_t count        = 0;
static uint8_t active_index = 0;
static bool    nfc_override = false;

// ─────────────────────────────────────────
//  Helpers
// ─────────────────────────────────────────

// Hex character to nibble (0-15), returns 0 on invalid input
static uint8_t hex_nibble(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    return 0;
}

// Decode hex string (e.g. "A3F2018B") into byte buffer. Returns number of bytes decoded.
static uint8_t hex_decode(const char* hex, uint8_t* out, uint8_t max_len) {
    uint8_t len = 0;
    size_t slen = strlen(hex);
    for (size_t i = 0; i + 1 < slen && len < max_len; i += 2) {
        out[len++] = (hex_nibble(hex[i]) << 4) | hex_nibble(hex[i + 1]);
    }
    return len;
}

static void create_default_water_profile() {
    memset(&profiles[0], 0, sizeof(DrinkProfile));
    strncpy(profiles[0].name, DEFAULT_PROFILE_NAME, sizeof(profiles[0].name) - 1);
    profiles[0].caffeine_mg_per_ml = 0.0f;
    profiles[0].color_rgb = DEFAULT_PROFILE_COLOR;
    profiles[0].nfc_uid_len = 0;
    count = 1;
    active_index = 0;
}

static void save_profiles_to_nvs() {
    JsonDocument doc;
    JsonArray arr = doc.to<JsonArray>();

    for (uint8_t i = 0; i < count; i++) {
        JsonObject obj = arr.add<JsonObject>();
        obj["n"] = profiles[i].name;
        obj["c"] = profiles[i].caffeine_mg_per_ml;
        obj["r"] = profiles[i].color_rgb;

        // Encode NFC UID to hex string
        char hex_buf[21] = {0};
        for (uint8_t j = 0; j < profiles[i].nfc_uid_len; j++) {
            sprintf(&hex_buf[j * 2], "%02X", profiles[i].nfc_uid[j]);
        }
        obj["u"] = hex_buf;
        obj["l"] = profiles[i].nfc_uid_len;
    }

    char buf[512];
    size_t len = serializeJson(doc, buf, sizeof(buf));

    Preferences prefs;
    if (prefs.begin(NVS_NAMESPACE, false)) {
        prefs.putString(NVS_KEY_PROFILES, buf);
        prefs.end();
    }
}

// ─────────────────────────────────────────
//  Public API
// ─────────────────────────────────────────

void profiles_init() {
    Preferences prefs;
    if (!prefs.begin(NVS_NAMESPACE, true)) {
        Serial.println("[profiles] NVS open failed, using defaults");
        create_default_water_profile();
        return;
    }

    String json = prefs.getString(NVS_KEY_PROFILES, "");
    prefs.end();

    if (json.length() == 0) {
        Serial.println("[profiles] No saved profiles, creating default Water");
        create_default_water_profile();
        save_profiles_to_nvs();
        return;
    }

    // Parse stored JSON
    JsonDocument doc;
    DeserializationError err = deserializeJson(doc, json);
    if (err) {
        Serial.printf("[profiles] JSON parse error: %s, using defaults\n", err.c_str());
        create_default_water_profile();
        return;
    }

    JsonArray arr = doc.as<JsonArray>();
    count = 0;
    for (JsonObject obj : arr) {
        if (count >= MAX_PROFILES) break;

        memset(&profiles[count], 0, sizeof(DrinkProfile));
        strncpy(profiles[count].name, obj["n"] | "Unknown", sizeof(profiles[count].name) - 1);
        profiles[count].caffeine_mg_per_ml = obj["c"] | 0.0f;
        profiles[count].color_rgb = obj["r"] | 0x0077FFu;

        const char* uid_hex = obj["u"] | "";
        profiles[count].nfc_uid_len = hex_decode(uid_hex, profiles[count].nfc_uid, 10);

        // Validate uid_len against declared length
        uint8_t declared_len = obj["l"] | 0;
        if (declared_len > 0 && declared_len <= 10) {
            profiles[count].nfc_uid_len = declared_len;
        }

        count++;
    }

    // Enforce: index 0 must be Water
    if (count == 0) {
        create_default_water_profile();
    }

    active_index = 0;
    nfc_override = false;
    Serial.printf("[profiles] Loaded %d profiles from NVS\n", count);
}

DrinkProfile* profiles_get_active() {
    return &profiles[active_index];
}

uint8_t profiles_get_active_index() {
    return active_index;
}

void profiles_cycle_next() {
    active_index = (active_index + 1) % count;
    nfc_override = false;
    Serial.printf("[profiles] Cycled to profile %d: %s\n", active_index, profiles[active_index].name);
}

void profiles_set_active(uint8_t idx) {
    if (idx >= count) {
        idx = 0;
    }
    active_index = idx;
    Serial.printf("[profiles] Set active profile %d: %s\n", active_index, profiles[active_index].name);
}

bool profiles_match_nfc(uint8_t* uid, uint8_t len) {
    for (uint8_t i = 0; i < count; i++) {
        if (profiles[i].nfc_uid_len == len && len > 0) {
            if (memcmp(profiles[i].nfc_uid, uid, len) == 0) {
                active_index = i;
                nfc_override = true;
                Serial.printf("[profiles] NFC matched profile %d: %s\n", i, profiles[i].name);
                return true;
            }
        }
    }
    return false;
}

void profiles_sync(const char* json) {
    JsonDocument doc;
    DeserializationError err = deserializeJson(doc, json);
    if (err) {
        Serial.printf("[profiles] Sync parse error: %s\n", err.c_str());
        return;
    }

    JsonArray arr = doc.as<JsonArray>();
    count = 0;
    for (JsonObject obj : arr) {
        if (count >= MAX_PROFILES) break;

        memset(&profiles[count], 0, sizeof(DrinkProfile));
        strncpy(profiles[count].name, obj["n"] | "Unknown", sizeof(profiles[count].name) - 1);
        profiles[count].caffeine_mg_per_ml = obj["c"] | 0.0f;
        profiles[count].color_rgb = obj["r"] | 0x0077FFu;

        const char* uid_hex = obj["u"] | "";
        profiles[count].nfc_uid_len = hex_decode(uid_hex, profiles[count].nfc_uid, 10);

        uint8_t declared_len = obj["l"] | 0;
        if (declared_len > 0 && declared_len <= 10) {
            profiles[count].nfc_uid_len = declared_len;
        }

        count++;
    }

    // Enforce at least Water at index 0
    if (count == 0) {
        create_default_water_profile();
    }

    // Clamp active_index
    if (active_index >= count) {
        active_index = 0;
    }

    save_profiles_to_nvs();
    Serial.printf("[profiles] Synced %d profiles from app\n", count);
}

void profiles_reset_to_default() {
    active_index = 0;
    nfc_override = false;
}

uint8_t profiles_get_count() {
    return count;
}

DrinkProfile* profiles_get_list() {
    return profiles;
}
