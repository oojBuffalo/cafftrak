// Minimal Arduino API stubs for native unit testing.
// Provides just enough to compile firmware modules without hardware.

#ifndef ARDUINO_STUB_H
#define ARDUINO_STUB_H

#include <cstdint>
#include <cstdio>
#include <cstring>
#include <cstdlib>
#include <cstdarg>

// Arduino types
typedef uint8_t byte;

// millis() stub — returns 0 (tests don't depend on real timing)
static inline uint32_t millis() { return 0; }

// Serial stub — prints go to stdout
struct SerialStub {
    void begin(int) {}
    void println(const char* s = "") { printf("%s\n", s); }
    void print(const char* s) { printf("%s", s); }
    void printf(const char* fmt, ...) {
        va_list args;
        va_start(args, fmt);
        vprintf(fmt, args);
        va_end(args);
    }
};

static SerialStub Serial;

// String stub (just enough for Preferences)
class String {
    char* buf;
    size_t len;
    size_t pos;  // read position for ArduinoJson Reader
public:
    String() : buf(nullptr), len(0), pos(0) {}
    String(const char* s) : pos(0) {
        len = strlen(s);
        buf = (char*)malloc(len + 1);
        strcpy(buf, s);
    }
    ~String() { free(buf); }
    String(const String& o) : pos(0) {
        len = o.len;
        buf = (char*)malloc(len + 1);
        memcpy(buf, o.buf, len + 1);
    }
    String& operator=(const String& o) {
        if (this != &o) {
            free(buf);
            len = o.len;
            pos = 0;
            buf = (char*)malloc(len + 1);
            memcpy(buf, o.buf, len + 1);
        }
        return *this;
    }
    size_t length() const { return len; }
    const char* c_str() const { return buf ? buf : ""; }
    int read() { return (pos < len) ? buf[pos++] : -1; }
};

#endif // ARDUINO_STUB_H
