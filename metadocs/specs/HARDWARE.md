# CaffTrak Smart Coaster — Wiring Diagrams

**ESP32-DevKitC V4 (WROOM-32E) · All Peripherals**

---

## 1 · Simplified Logical Diagram

Shows components and the type of connection between them. No pin numbers.

```
                                ┌──────────────┐
                                │   USB-C 5V   │
                                │   Adapter    │
                                └──────┬───────┘
                                       │
                                       │ USB cable
                                       ▼
                          ┌─────────────────────────┐
                          │    ESP32-DevKitC V4     │
                          │    (WROOM-32E)          │
                          │                         │
                          │  ┌─────┐    ┌───────┐   │
                          │  │3.3V │    │  5V   │   │
                          │  │ LDO │    │ VBUS  │   │
                          │  └──┬──┘    └───┬───┘   │
                          │     │           │       │
                          └──┬──┼──┬──┬──┬──┼──┬────┘
                             │  │  │  │  │  │  │
              ┌──────────────┘  │  │  │  │  │  └───────────────┐
              │                 │  │  │  │  │                  │
         SPI (4 wire)       3.3V│  │  │  │  │              5V + GND
              │                 │  │  │  │  │                  │
              ▼                 │  │  │  │  │                  ▼
     ┌────────────────┐         │  │  │  │  │        ┌──────────────────┐
     │  MFRC522 NFC   │◀────────┘  │  │  │  │        │  WS2812B LED     │
     │  Reader        │            │  │  │  │        │  Strip           │
     │  (3.3V)        │            │  │  │  │        │  (2020SMD, 5V)   │
     └────────────────┘            │  │  │  │        └────────▲─────────┘
                                   │  │  │  │                 │
                     GPIO (2 wire) │  │  │  │           330 Ω + GPIO
                                   │  │  │  │          (direct drive)
                                   ▼  │  │  │
                          ┌───────────┐  │  │
                          │  HX711    │  │  │
                          │  ADC      │◀─┘  │
                          │  (5V)     │ 5V  │
                          └─────┬─────┘     │     GPIO (interrupt)
                                │           │             │
                           Wheatstone       └─────────────┤
                            bridge                        │
                                │                         │
                                ▼                         ▼
                          ┌───────────┐          ┌──────────┐
                          │  YZC-133  │          │ Tactile  │
                          │  Load     │          │ Switch   │
                          │  Cell     │          │ (to GND) │
                          └───────────┘          └──────────┘
```

**Connection summary:**

```
ESP32 ──── SPI ──────────── MFRC522 NFC Reader (3.3V)
ESP32 ──── 2× GPIO ──────── HX711 ADC (5V) ──── analog ──── YZC-133 Load Cell
ESP32 ──── 1× GPIO ──────── 330Ω ──── WS2812B-2020 Strip (5V, direct drive)
ESP32 ──── 1× GPIO (INT) ── Tactile Switch (to GND)
USB-C ──── 5V ─────────────┬── ESP32 (power + programming)
                           ├── WS2812B VCC (strip, direct)
                           └── HX711 VCC
ESP32 ──── 3.3V LDO ──────── MFRC522 VCC
```

---

## 2 · Detailed Pin-Level Wiring Diagram

### GPIO Assignment Table

| Function | ESP32 GPIO | Direction | Bus | Notes |
|---|---|---|---|---|
| NFC SPI — MOSI | **GPIO 23** | Output | VSPI | Default VSPI MOSI |
| NFC SPI — MISO | **GPIO 19** | Input | VSPI | Default VSPI MISO |
| NFC SPI — SCK | **GPIO 18** | Output | VSPI | Default VSPI CLK |
| NFC SPI — SS | **GPIO 5** | Output | VSPI | Chip select (active-low) |
| NFC — RST | **GPIO 22** | Output | — | Reader hardware reset |
| NFC — IRQ | **GPIO 21** | Input | — | Optional; interrupt on tag detect |
| HX711 — DOUT | **GPIO 16** | Input | — | Data ready / serial data |
| HX711 — SCK | **GPIO 17** | Output | — | Serial clock (bit-bang) |
| WS2812B — Data | **GPIO 27** | Output | RMT Ch0 | 330 Ω series resistor → strip (80 LEDs, direct drive) |
| Tactile Switch | **GPIO 32** | Input | — | Internal pull-up; active-low to GND |
| UART TX (debug) | **GPIO 1** | Output | UART0 | Via USB bridge (onboard) |
| UART RX (debug) | **GPIO 3** | Input | UART0 | Via USB bridge (onboard) |

**Pins intentionally avoided:**
- GPIO 6–11: internal SPI flash — must not use.
- GPIO 34–39: input-only — no internal pull-up (switch needs pull-up).
- GPIO 0, 2, 15: strapping pins — usable but can interfere with boot.
- GPIO 12: strapping pin (MTDI) — affects flash voltage; avoid.

### Full Wiring Diagram

```
                                 ESP32-DevKitC V4
                          ┌─────────────┬──────────────┐
                          │             │ micro-USB /  │
                          │             │ USB-C adapter│
                          │             └──────────────┤
                          │                            │
                     3V3 ─┤01                        38├─ GND
                      EN ─┤02                        37├─ GPIO 23 ──── NFC MOSI
                 GPIO 36 ─┤03                        36├─ GPIO 22 ──── NFC RST
                 GPIO 39 ─┤04                        35├─ GPIO  1 ──── (TX0 / debug)
                 GPIO 34 ─┤05                        34├─ GPIO  3 ──── (RX0 / debug)
                 GPIO 35 ─┤06                        33├─ GPIO 21 ──── NFC IRQ
  Tactile Switch GPIO 32 ─┤07                        32├─ GND
                          │                            │
                 GPIO 33 ─┤08                        31├─ GPIO 19 ──── NFC MISO
                 GPIO 25 ─┤09                        30├─ GPIO 18 ──── NFC SCK
                 GPIO 26 ─┤10                        29├─ GPIO  5 ──── NFC SS
    WS2812B Data GPIO 27 ─┤11                        28├─ GPIO 17 ──── HX711 SCK
            (330 Ω)        │                            │
                 GPIO 14 ─┤12                        27├─ GPIO 16 ──── HX711 DOUT
                 GPIO 12 ─┤13                        26├─ GPIO  4
                          │                            │
                     GND ─┤14                        25├─ GPIO  0
                 GPIO 13 ─┤15                        24├─ GPIO  2
                  GPIO 9 ─┤16  (flash — do not use)  23├─ GPIO 15
                 GPIO 10 ─┤17  (flash — do not use)  22├─ GPIO  8  (flash)
                 GPIO 11 ─┤18  (flash — do not use)  21├─ GPIO  7  (flash)
                  GPIO 6 ─┤19  (flash — do not use)  20├─ GPIO  6  (flash)
                          │                            │
                      5V ─┤                            ├─ (see pin 20)
                          │                            │
                     GND ─┤                            ├─ (see pin 14)
                          └────────────────────────────┘

        GPIO 32 (pin 7) ──── Tactile Switch ──── GND (pin 14)
                              (internal pull-up enabled in firmware)
```

### Component-Level Connections

**MFRC522 NFC Reader → ESP32**

```
    MFRC522              ESP32-DevKitC
  ┌──────────┐
  │ SDA (SS) │──────────── GPIO 5
  │ SCK      │──────────── GPIO 18
  │ MOSI     │──────────── GPIO 23
  │ MISO     │──────────── GPIO 19
  │ IRQ      │──────────── GPIO 21 (optional)
  │ GND      │──────────── GND
  │ RST      │──────────── GPIO 22
  │ 3.3V     │──────────── 3V3
  └──────────┘
```

**HX711 ADC → ESP32 + Load Cell**

```
    YZC-133                  HX711                   ESP32-DevKitC
  ┌───────────┐          ┌───────────┐
  │ Red  (E+) │─────────▶│ E+        │
  │ Blk  (E-) │─────────▶│ E-        │
  │ Wht  (A-) │─────────▶│ A-        │
  │ Grn  (A+) │─────────▶│ A+        │
  └───────────┘          │           │
                         │ DOUT      │──────────── GPIO 16
                         │ SCK       │──────────── GPIO 17
                         │ GND       │──────────── GND
                         │ VCC       │──────────── 5V
                         └───────────┘
```

**WS2812B-2020 LED Strip → ESP32 (direct drive)**

The ESP32 outputs 3.3V logic but WS2812B LEDs on a 5V rail expect V_IH ≥ 3.5V (0.7 × 5V).
The 3.3V signal is technically out of spec, but works reliably in practice with a clean RMT
signal on short runs. If you see first-pixel glitches, add a level shifter (e.g. SN74HCT125)
or revert to the sacrificial-LED technique (see git history).

```
    SIGNAL PATH
    ───────────────────────────────────────────────────────────────

    ESP32                 LED STRIP
                          (WS2812B-2020, indices 0–79)
                          ┌────────────────────────────────────┐
               330 Ω      │                                    │
    GPIO 27 ──[===]──────▶│ DIN   [0]──[1]──[2]── ··· ──[79]  │
                          │       (all 80 LEDs visible)        │
                          └────────────────────────────────────┘

    POWER
    ───────────────────────────────────────────────────────────────

    5V ───────────────────────────── Strip VCC (full 5V)
    (USB)                                 │
                                     ┌────┴────┐
                                     │ 1000 µF │  electrolytic cap
                                     │   cap   │  (prevents inrush)
                                     └────┬────┘
                                          │
    GND ─────────────────────────────────┘
    (common ground — 5V also powers ESP32, HX711, etc.)
```

**Tactile Switch → ESP32**

```
  ┌──────────┐
  │  Switch  │
  │          │
  │  Pin A  ─┼──────────── GPIO 32 (internal pull-up to 3.3V)
  │  Pin B  ─┼──────────── GND
  └──────────┘
```

---

## 3 · Power Wiring

```
                      USB-C Cable
                          │
                          ▼
               ┌─────────────────────┐
               │  ESP32-DevKitC V4   │
               │                     │
               │  VBUS ──┬── 5V pin ─┼──────┬──────────────────────┐
               │         │           │      │                      │
               │         ▼           │      ▼                      ▼
               │    ┌─────────┐      │   HX711 VCC          WS2812B-2020 VCC
               │    │ AMS1117 │      │                    (full 5V, direct)
               │    │  3.3V   │      │                    (1000 µF cap here)
               │    │  LDO    │      │
               │    └────┬────┘      │
               │         │           │
               │     3V3 pin ────────┼──────── MFRC522 VCC
               │                     │
               │     GND ────────────┼──────── All component GNDs
               └─────────────────────┘         (common ground)
```

**Current budget (worst case) — 5V/2A USB supply:**

Non-LED consumers (fixed):

| Consumer | Estimated Draw |
|---|---|
| ESP32 (Wi-Fi off, BLE active) | ~130 mA |
| MFRC522 NFC reader | ~50 mA |
| HX711 ADC | ~1.5 mA |
| **Subtotal (non-LED)** | **~182 mA** |

LED budget (~1818 mA remaining from 2A):

| Option | LEDs | Brightness | LED Draw | Total Draw |
|---|---|---|---|---|
| **A — Fewer LEDs** | 50 | 100 % (255) | ~1800 mA | **~1982 mA** |
| **B — Capped brightness** | 80 | 60 % (153) | ~1728 mA | **~1910 mA** |

Either option stays within the 2A budget of a standard 5V/2A USB adapter. Choose one in firmware:

```cpp
// Option A — 50 LEDs at full brightness
#define NUM_LEDS        50
#define MAX_BRIGHTNESS  255

// Option B — 80 LEDs capped to 60 % brightness (current choice)
#define NUM_LEDS        80
#define MAX_BRIGHTNESS  153   // 60 % of 255
```

All 80 LEDs are visible (indices 0–79). No sacrificial LED is used.

---

## 4 · Notes and Cautions

**WS2812B-2020 LED strip:** BTF-LIGHTING WS2812B 2020SMD, 5 mm ultra-narrow, 160 LEDs/m, IP30 (non-waterproof), DC 5V. The 2020 package draws ~12 mA per color channel (~36 mA per LED at full white) — roughly 60 % of the standard 5050 package's 60 mA. To stay within a 5V/2A USB power budget, use either **50 LEDs at full brightness** (Option A) or **80 LEDs capped to 60 % brightness** via `FastLED.setBrightness(153)` (Option B).

**WS2812B 3.3V direct drive:** The ESP32's GPIO outputs 3.3V, but WS2812B LEDs on a 5V rail require V_IH ≥ 0.7 × VDD = 3.5V — the 3.3V signal is technically out of spec. In practice, the ESP32's clean RMT-generated signal works reliably on short runs (< 1 m). If you see first-pixel glitches, options include: (1) add a dedicated level shifter (SN74HCT125 or similar), or (2) revert to the sacrificial-LED technique used previously (see git history for the 1N4148 diode approach).

**WS2812B data line:** The 330 Ω series resistor between GPIO 27 and the strip's data-in pin prevents signal ringing and protects against voltage spikes. Place it as close to the LED as possible.

**WS2812B bulk capacitor:** The 1000 µF electrolytic capacitor across 5V and GND at the LED strip prevents inrush current from damaging the LEDs on power-up. This is strongly recommended by the WS2812B datasheet.

**HX711 power rail:** The HX711 is spec'd for 2.6–5.5V. Powering it from 5V gives better analog performance (higher excitation voltage to the load cell). Its digital outputs (DOUT) are compatible with the ESP32's 3.3V GPIO inputs.

**Level shifting — other components (not required):** The MFRC522 runs at 3.3V and connects directly to the ESP32's 3.3V SPI bus — no level shifter needed. The HX711 DOUT output swings to VCC (5V) but the ESP32 GPIO is 5V-tolerant on input pins in practice, though not officially spec'd. If reliability is a concern, a simple voltage divider (10 kΩ / 20 kΩ) on the DOUT line can drop it to ~3.3V. WS2812B uses direct drive from GPIO 27 (see note above).

**Tactile switch:** No external pull-up resistor is needed. The ESP32's internal pull-up (enabled in firmware via `INPUT_PULLUP`) pulls GPIO 32 high; pressing the switch shorts it to GND.

**Strapping pins:** GPIO 5 is used as NFC chip select. It is a strapping pin (controls debug log output at boot) but functions normally after boot. The default pull-up state is acceptable for our use — SS is active-low, so the NFC reader stays deselected during boot.
