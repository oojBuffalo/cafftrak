// Native unit tests for profiles.cpp
// Tests JSON parsing, hex decoding, profile cycling, NFC matching, and edge cases.
// Run with: pio test -e native

#include <unity.h>

// Include the source file directly (common pattern for embedded native tests).
// Stubs for Arduino.h and Preferences.h are provided via -I test/stubs.
#include "../../src/profiles.cpp"

// Provide the bleEventQueue symbol that profiles.cpp references indirectly
// (only needed if profiles.cpp enqueues events — it doesn't, but config.h
// defines the struct, so the linker is happy).

// ─────────────────────────────────────────
//  Unity setUp/tearDown — run before/after each test
// ─────────────────────────────────────────
void setUp(void) {
    // Reset to clean Water-only state before every test
    profiles_sync("[]");
}

void tearDown(void) {}

// ─────────────────────────────────────────
//  hex_decode tests
// ─────────────────────────────────────────

void test_hex_decode_4byte_uid(void) {
    uint8_t out[10] = {0};
    uint8_t len = hex_decode("A3F2018B", out, 10);
    TEST_ASSERT_EQUAL(4, len);
    TEST_ASSERT_EQUAL_HEX8(0xA3, out[0]);
    TEST_ASSERT_EQUAL_HEX8(0xF2, out[1]);
    TEST_ASSERT_EQUAL_HEX8(0x01, out[2]);
    TEST_ASSERT_EQUAL_HEX8(0x8B, out[3]);
}

void test_hex_decode_7byte_uid(void) {
    uint8_t out[10] = {0};
    uint8_t len = hex_decode("042EAFC9780000", out, 10);
    TEST_ASSERT_EQUAL(7, len);
    TEST_ASSERT_EQUAL_HEX8(0x04, out[0]);
    TEST_ASSERT_EQUAL_HEX8(0x2E, out[1]);
    TEST_ASSERT_EQUAL_HEX8(0xAF, out[2]);
}

void test_hex_decode_empty_string(void) {
    uint8_t out[10] = {0};
    uint8_t len = hex_decode("", out, 10);
    TEST_ASSERT_EQUAL(0, len);
}

void test_hex_decode_lowercase(void) {
    uint8_t out[10] = {0};
    uint8_t len = hex_decode("a3f2", out, 10);
    TEST_ASSERT_EQUAL(2, len);
    TEST_ASSERT_EQUAL_HEX8(0xA3, out[0]);
    TEST_ASSERT_EQUAL_HEX8(0xF2, out[1]);
}

void test_hex_decode_max_length_clamp(void) {
    uint8_t out[4] = {0};
    // 10 hex bytes but buffer only holds 4
    uint8_t len = hex_decode("0102030405060708090A", out, 4);
    TEST_ASSERT_EQUAL(4, len);
}

// ─────────────────────────────────────────
//  profiles_sync — valid payloads
// ─────────────────────────────────────────

void test_sync_valid_two_profiles(void) {
    const char* json =
        "[{\"n\":\"Water\",\"c\":0.0,\"r\":30719,\"u\":\"\",\"l\":0},"
         "{\"n\":\"Coffee\",\"c\":0.4,\"r\":6697728,\"u\":\"A3F2018B\",\"l\":4}]";

    profiles_sync(json);

    TEST_ASSERT_EQUAL(2, profiles_get_count());

    DrinkProfile* list = profiles_get_list();
    TEST_ASSERT_EQUAL_STRING("Water", list[0].name);
    TEST_ASSERT_FLOAT_WITHIN(0.01, 0.0, list[0].caffeine_mg_per_ml);
    TEST_ASSERT_EQUAL(0, list[0].nfc_uid_len);

    TEST_ASSERT_EQUAL_STRING("Coffee", list[1].name);
    TEST_ASSERT_FLOAT_WITHIN(0.01, 0.4, list[1].caffeine_mg_per_ml);
    TEST_ASSERT_EQUAL(4, list[1].nfc_uid_len);
    TEST_ASSERT_EQUAL_HEX8(0xA3, list[1].nfc_uid[0]);
    TEST_ASSERT_EQUAL_HEX8(0x8B, list[1].nfc_uid[3]);
}

void test_sync_single_water(void) {
    profiles_sync("[{\"n\":\"Water\",\"c\":0.0,\"r\":255,\"u\":\"\",\"l\":0}]");
    TEST_ASSERT_EQUAL(1, profiles_get_count());
    TEST_ASSERT_EQUAL_STRING("Water", profiles_get_list()[0].name);
}

void test_sync_max_profiles(void) {
    // Build JSON with MAX_PROFILES (8) entries
    char json[1024] = "[";
    for (int i = 0; i < MAX_PROFILES; i++) {
        char entry[128];
        snprintf(entry, sizeof(entry),
                 "%s{\"n\":\"P%d\",\"c\":%.1f,\"r\":%d,\"u\":\"\",\"l\":0}",
                 (i > 0) ? "," : "", i, (float)i * 0.1f, i * 100);
        strcat(json, entry);
    }
    strcat(json, "]");

    profiles_sync(json);
    TEST_ASSERT_EQUAL(MAX_PROFILES, profiles_get_count());
}

// ─────────────────────────────────────────
//  profiles_sync — edge cases
// ─────────────────────────────────────────

void test_sync_empty_array_creates_water(void) {
    profiles_sync("[]");
    TEST_ASSERT_EQUAL(1, profiles_get_count());
    TEST_ASSERT_EQUAL_STRING(DEFAULT_PROFILE_NAME, profiles_get_list()[0].name);
    TEST_ASSERT_FLOAT_WITHIN(0.01, 0.0, profiles_get_list()[0].caffeine_mg_per_ml);
}

void test_sync_malformed_json_preserves_state(void) {
    // First load valid data
    profiles_sync("[{\"n\":\"Coffee\",\"c\":0.4,\"r\":0,\"u\":\"\",\"l\":0}]");
    TEST_ASSERT_EQUAL(1, profiles_get_count());
    TEST_ASSERT_EQUAL_STRING("Coffee", profiles_get_list()[0].name);

    // Now send garbage — should be rejected, previous state preserved
    profiles_sync("{{{invalid json!!");
    TEST_ASSERT_EQUAL(1, profiles_get_count());
    TEST_ASSERT_EQUAL_STRING("Coffee", profiles_get_list()[0].name);
}

void test_sync_oversized_array_capped(void) {
    // Build JSON with MAX_PROFILES + 4 entries
    char json[2048] = "[";
    for (int i = 0; i < MAX_PROFILES + 4; i++) {
        char entry[128];
        snprintf(entry, sizeof(entry),
                 "%s{\"n\":\"P%d\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0}",
                 (i > 0) ? "," : "", i);
        strcat(json, entry);
    }
    strcat(json, "]");

    profiles_sync(json);
    TEST_ASSERT_EQUAL(MAX_PROFILES, profiles_get_count());
}

void test_sync_missing_fields_use_defaults(void) {
    // Minimal object — missing c, r, u, l fields
    profiles_sync("[{\"n\":\"Bare\"}]");
    DrinkProfile* p = profiles_get_list();
    TEST_ASSERT_EQUAL_STRING("Bare", p[0].name);
    TEST_ASSERT_FLOAT_WITHIN(0.01, 0.0, p[0].caffeine_mg_per_ml);  // default 0
    TEST_ASSERT_EQUAL(0, p[0].nfc_uid_len);  // default 0
}

void test_sync_missing_name_uses_unknown(void) {
    profiles_sync("[{\"c\":0.5,\"r\":0,\"u\":\"\",\"l\":0}]");
    TEST_ASSERT_EQUAL_STRING("Unknown", profiles_get_list()[0].name);
}

// ─────────────────────────────────────────
//  Profile cycling
// ─────────────────────────────────────────

void test_cycle_wraps_around(void) {
    profiles_sync(
        "[{\"n\":\"Water\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"Coffee\",\"c\":0.4,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"Tea\",\"c\":0.2,\"r\":0,\"u\":\"\",\"l\":0}]");

    TEST_ASSERT_EQUAL(0, profiles_get_active_index());

    profiles_cycle_next();
    TEST_ASSERT_EQUAL(1, profiles_get_active_index());

    profiles_cycle_next();
    TEST_ASSERT_EQUAL(2, profiles_get_active_index());

    profiles_cycle_next();  // wraps to 0
    TEST_ASSERT_EQUAL(0, profiles_get_active_index());
}

// ─────────────────────────────────────────
//  profiles_set_active — index clamping
// ─────────────────────────────────────────

void test_set_active_valid_index(void) {
    profiles_sync(
        "[{\"n\":\"Water\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"Coffee\",\"c\":0.4,\"r\":0,\"u\":\"\",\"l\":0}]");

    profiles_set_active(1);
    TEST_ASSERT_EQUAL(1, profiles_get_active_index());
    TEST_ASSERT_EQUAL_STRING("Coffee", profiles_get_active()->name);
}

void test_set_active_out_of_range_clamps_to_zero(void) {
    profiles_sync("[{\"n\":\"Water\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0}]");

    profiles_set_active(99);
    TEST_ASSERT_EQUAL(0, profiles_get_active_index());
}

// ─────────────────────────────────────────
//  profiles_match_nfc
// ─────────────────────────────────────────

void test_nfc_match_found(void) {
    profiles_sync(
        "[{\"n\":\"Water\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"Coffee\",\"c\":0.4,\"r\":0,\"u\":\"A3F2018B\",\"l\":4}]");

    uint8_t uid[] = {0xA3, 0xF2, 0x01, 0x8B};
    bool matched = profiles_match_nfc(uid, 4);
    TEST_ASSERT_TRUE(matched);
    TEST_ASSERT_EQUAL(1, profiles_get_active_index());
}

void test_nfc_match_not_found(void) {
    profiles_sync(
        "[{\"n\":\"Water\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"Coffee\",\"c\":0.4,\"r\":0,\"u\":\"A3F2018B\",\"l\":4}]");

    uint8_t uid[] = {0x00, 0x00, 0x00, 0x00};
    bool matched = profiles_match_nfc(uid, 4);
    TEST_ASSERT_FALSE(matched);
    TEST_ASSERT_EQUAL(0, profiles_get_active_index());  // unchanged
}

void test_nfc_match_wrong_length(void) {
    profiles_sync(
        "[{\"n\":\"Water\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"Coffee\",\"c\":0.4,\"r\":0,\"u\":\"A3F2018B\",\"l\":4}]");

    // Same bytes but 7-byte UID — should NOT match a 4-byte binding
    uint8_t uid[] = {0xA3, 0xF2, 0x01, 0x8B, 0x00, 0x00, 0x00};
    bool matched = profiles_match_nfc(uid, 7);
    TEST_ASSERT_FALSE(matched);
}

void test_nfc_match_unbound_profile_skipped(void) {
    profiles_sync(
        "[{\"n\":\"Water\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0}]");

    uint8_t uid[] = {0xA3, 0xF2, 0x01, 0x8B};
    bool matched = profiles_match_nfc(uid, 4);
    TEST_ASSERT_FALSE(matched);
}

// ─────────────────────────────────────────
//  profiles_reset_to_default
// ─────────────────────────────────────────

void test_reset_to_default(void) {
    profiles_sync(
        "[{\"n\":\"Water\",\"c\":0.0,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"Coffee\",\"c\":0.4,\"r\":0,\"u\":\"\",\"l\":0}]");

    profiles_set_active(1);
    TEST_ASSERT_EQUAL(1, profiles_get_active_index());

    profiles_reset_to_default();
    TEST_ASSERT_EQUAL(0, profiles_get_active_index());
}

// ─────────────────────────────────────────
//  Active index clamped after sync reduces count
// ─────────────────────────────────────────

void test_sync_clamps_active_index(void) {
    // Start with 3 profiles, select index 2
    profiles_sync(
        "[{\"n\":\"A\",\"c\":0,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"B\",\"c\":0,\"r\":0,\"u\":\"\",\"l\":0},"
         "{\"n\":\"C\",\"c\":0,\"r\":0,\"u\":\"\",\"l\":0}]");
    profiles_set_active(2);
    TEST_ASSERT_EQUAL(2, profiles_get_active_index());

    // Sync with only 1 profile — active_index should clamp to 0
    profiles_sync("[{\"n\":\"OnlyOne\",\"c\":0,\"r\":0,\"u\":\"\",\"l\":0}]");
    TEST_ASSERT_EQUAL(0, profiles_get_active_index());
}

// ─────────────────────────────────────────
//  Runner
// ─────────────────────────────────────────

int main(int argc, char** argv) {
    UNITY_BEGIN();

    // hex_decode
    RUN_TEST(test_hex_decode_4byte_uid);
    RUN_TEST(test_hex_decode_7byte_uid);
    RUN_TEST(test_hex_decode_empty_string);
    RUN_TEST(test_hex_decode_lowercase);
    RUN_TEST(test_hex_decode_max_length_clamp);

    // profiles_sync — valid
    RUN_TEST(test_sync_valid_two_profiles);
    RUN_TEST(test_sync_single_water);
    RUN_TEST(test_sync_max_profiles);

    // profiles_sync — edge cases
    RUN_TEST(test_sync_empty_array_creates_water);
    RUN_TEST(test_sync_malformed_json_preserves_state);
    RUN_TEST(test_sync_oversized_array_capped);
    RUN_TEST(test_sync_missing_fields_use_defaults);
    RUN_TEST(test_sync_missing_name_uses_unknown);

    // Cycling
    RUN_TEST(test_cycle_wraps_around);

    // set_active
    RUN_TEST(test_set_active_valid_index);
    RUN_TEST(test_set_active_out_of_range_clamps_to_zero);

    // NFC matching
    RUN_TEST(test_nfc_match_found);
    RUN_TEST(test_nfc_match_not_found);
    RUN_TEST(test_nfc_match_wrong_length);
    RUN_TEST(test_nfc_match_unbound_profile_skipped);

    // Reset
    RUN_TEST(test_reset_to_default);

    // Sync clamps active index
    RUN_TEST(test_sync_clamps_active_index);

    return UNITY_END();
}
