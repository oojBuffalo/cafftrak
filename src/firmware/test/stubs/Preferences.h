// Stub Preferences (ESP32 NVS) for native unit testing.
// All operations are no-ops — tests verify logic, not persistence.

#ifndef PREFERENCES_STUB_H
#define PREFERENCES_STUB_H

#include <cstdint>

class Preferences {
public:
    bool begin(const char*, bool = false) { return true; }
    void end() {}
    float getFloat(const char*, float def = 0.0f) { return def; }
    int32_t getLong(const char*, int32_t def = 0) { return def; }
    size_t putString(const char*, const char*) { return 0; }
    size_t putFloat(const char*, float) { return 0; }
    size_t putLong(const char*, int32_t) { return 0; }
    String getString(const char*, const char* def = "") { return String(def); }
};

#endif // PREFERENCES_STUB_H
