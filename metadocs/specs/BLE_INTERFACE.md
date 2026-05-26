# CaffTrak — BLE Interface Spec

---

## Connection

- Device name: `CaffTrak-XXXX` (last 4 hex of MAC, uppercase)
- MTU: app requests ≥ 64
- Byte order: **little-endian everywhere**
- No bonding/pairing
- Profile Sync (0xCAF8): Write With Response. All others: Write Without Response.

---

## Service UUID

`0000CAFF-0000-1000-8000-00805F9B34FB`

Characteristic base: `0000CAFx-0000-1000-8000-00805F9B34FB`

---

## Characteristics

### CAF1 · Weight · Read, Notify · 4 B

```
[0–3]  float32   weight in grams
```

Notifies on ≥ 1 g change. Heartbeat 1 Hz while drink present. Clamp negatives to 0 for display.

### CAF2 · Sip Event · Notify · 9 B

```
[0]    uint8     profile index
[1–4]  uint32    seconds since boot (for ordering only)
[5–8]  float32   delta grams (positive)
```

App assigns wall-clock timestamp on receipt. Caffeine = `delta_g × profile.caffeine_mg_per_ml`. Buffered events flush on reconnect (oldest first, 50 ms apart).

### CAF3 · NFC Tag · Read, Notify · 1–10 B

```
[0–n]  byte[]    raw UID (4, 7, or 10 bytes)
```

Fires once per new tag. App converts to hex string: `"A3:F2:01:8B"`.

### CAF4 · LED Command · Write · 5 B

```
[0]    uint8     mode
[1]    uint8     R
[2]    uint8     G
[3]    uint8     B
[4]    uint8     brightness
```

Modes: `0x00` = profile-mapped (R/G/B ignored), `0x01` = solid, `0x02` = pulse, `0x03` = rainbow (R/G/B ignored). Brightness `0` = off.

### CAF5 · Device Status · Read, Notify · 1 B

```
[0]    uint8     bitfield
```

| Bit | Mask | Meaning |
|---|---|---|
| 0 | `0x01` | Drink present |
| 2 | `0x04` | Calibration active |
| 3 | `0x08` | Error |

### CAF6 · Tare / Calibration · Write · 1 or 5 B

| Write | Action |
|---|---|
| `[0x01]` | Tare |
| `[0x02]` | Enter calibration mode |
| `[0x03, f0, f1, f2, f3]` | Confirm calibration (float32 LE = known weight in grams) |
| `[0x04]` | Cancel calibration |

### CAF7 · Active Profile · Read, Write, Notify · 1 B

```
[0]    uint8     profile index (0–7)
```

Index 0 = Water (always). Firmware notifies on button cycle, NFC auto-select, or app write. Out-of-range writes clamp to 0.

### CAF8 · Profile Sync · Write · variable

UTF-8 JSON array. Full replace — send entire list every time.

```json
[{"n":"Water","c":0.0,"r":30719,"u":"","l":0},
 {"n":"Coffee","c":0.4,"r":6697728,"u":"A3F2018B","l":4}]
```

| Key | Type | Description |
|---|---|---|
| `n` | string | Name (max 19 chars) |
| `c` | float | Caffeine mg/mL |
| `r` | int | Color: `(R<<16)\|(G<<8)\|B` |
| `u` | string | NFC UID hex, no colons. `""` = unbound. |
| `l` | int | UID byte length (0/4/7/10) |

Sync on: every connect, every profile add/edit/delete, every NFC bind.

### CAF9 · Coaster Settings · Read, Write · 6 B

```
[0]    uint8     removal_timeout_s (1–60, default 10)
[1]    uint8     sip_sensitivity   (0=low, 1=medium, 2=high, default 1)
[2]    uint8     place_sensitivity (0=low, 1=medium, 2=high, default 1)
[3–5]  uint8[3]  reserved (0x00)
```

Persisted to NVS. Invalid values clamped to defaults. App reads on connect to discover current coaster config.

---

## Connect Sequence

```
1. Connect + requestMtu(64)
2. Discover service, cache all 9 characteristics
3. Subscribe: CAF1, CAF2, CAF3, CAF5, CAF7
4. Read: CAF5 (status), CAF7 (active profile), CAF1 (weight), CAF9 (settings)
5. Write: CAF8 (full profile JSON)
```

---

## Shared Rules

- Index 0 is always "Water." Both sides enforce.
- Drink present: weight crosses above 50 g. Removed: weight drops below detection threshold for > `removal_timeout_s` (default 10s, configurable via CAF9).
- On removal: firmware clears drink-present status. Active profile is preserved.
- On profile delete: app must sync new list AND write index 0 to CAF7.
- NFC UIDs: raw bytes in CAF3, hex-no-colons in CAF8 JSON.
- ESP32 has no RTC. App owns wall-clock time.


## How It Works

The coaster is a BLE peripheral (server) and the phone is the central (client). The ESP32 boots up and starts advertising its name — the app scans, finds it, and connects. After connection, the app discovers the single GATT service and its 9 characteristics, which are basically shared mailboxes with different rules about who can read, write, or subscribe.

Communication flows in two directions, but through different mechanisms.

### Firmware → App (Notifications)

The firmware pushes data to the app without the app asking for it. When the app connects, it subscribes to five characteristics (weight, sip event, NFC tag, device status, active profile). From that point on, whenever something happens on the coaster — weight changes, someone takes a sip, an NFC tag is scanned, the button is pressed — the firmware writes the new value into the relevant characteristic and the BLE stack automatically pushes it to the phone. The app just sits there receiving callbacks. It never needs to poll. For weight specifically, the firmware sends updates at least once per second while a drink is on the coaster, so the dashboard feels "live."

### App → Firmware (Writes)

When the user does something in the app — taps tare, picks an LED color, switches profiles, edits a drink profile — the app writes bytes directly into the appropriate characteristic. The firmware has a callback registered on each writable characteristic, so as soon as the bytes arrive, it reacts: zeroes the load cell, changes the LED color, updates the active profile index, or deserializes a new profile list from JSON. Most writes are fire-and-forget (Write Without Response) since the payloads are tiny and latency matters more than guaranteed delivery. The one exception is Profile Sync, which uses Write With Response because the JSON payload can be larger and you want confirmation it arrived intact.

### Profile Sync

The profile sync is the most important coordination point. The app is the source of truth for drink profiles. Every time a profile is created, edited, deleted, or bound to an NFC tag, the app serializes the entire profile list as a compact JSON array and writes it to the Profile Sync characteristic. The firmware receives it, saves it to flash (NVS), and rebuilds its in-memory array. This means the coaster can still cycle through profiles via the button and match NFC tags even if the phone disconnects — it has a local copy.

### Disconnect Behavior

On disconnect, the firmware keeps running normally — sensing weight, detecting sips, cycling profiles with the button, driving LEDs. The difference is that sip events get buffered in a ring buffer (up to 32) instead of being sent over BLE. When the app reconnects, the firmware flushes those buffered events as a burst of notifications so the app's history stays complete.

### Timestamps

The ESP32 has no real-time clock, so sip event timestamps are just seconds-since-boot — useful for ordering events relative to each other, but not for wall-clock time. The app is the authoritative clock. When it receives a sip notification, it stamps it with `System.currentTimeMillis()` and that's what goes into the database.