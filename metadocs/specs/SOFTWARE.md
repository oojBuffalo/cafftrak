# CaffTrak Smart Coaster — Android App Design

**ECE 5466 · Spring 2026 · Software Design Document — Android**

---

## 1 · Overview

The CaffTrak Android companion app connects to the ESP32 coaster over BLE, displays real-time drink weight and consumption data, manages drink profiles with NFC bindings, controls the LED strip, and maintains a persistent history of hydration and caffeine intake. It is written in Java using Android Studio with a single-Activity, multi-Fragment architecture.

---

## 2 · Development Environment

| Item | Value |
|---|---|
| Language | Java 17 |
| IDE | Android Studio Hedgehog (2023.1+) or later |
| Min SDK | 26 (Android 8.0 Oreo) |
| Target SDK | 34 (Android 14) |
| Build System | Gradle 8.x with AGP 8.x |
| Architecture | MVVM (Model–View–ViewModel) with LiveData |
| Navigation | Jetpack Navigation Component (single Activity, 5 Fragments) |

---

## 3 · Dependencies

| Library | Coordinates | Purpose |
|---|---|---|
| Nordic BLE Library | `no.nordicsemi.android:ble:2.7.+` | BLE connection manager, GATT operations, auto-reconnect |
| Room | `androidx.room:room-runtime:2.6.+` | Local SQLite database ORM |
| Room Compiler | `androidx.room:room-compiler:2.6.+` (annotationProcessor) | Code generation for DAOs |
| Lifecycle ViewModel | `androidx.lifecycle:lifecycle-viewmodel:2.7.+` | ViewModel with lifecycle awareness |
| Lifecycle LiveData | `androidx.lifecycle:lifecycle-livedata:2.7.+` | Observable data holders |
| Navigation Fragment | `androidx.navigation:navigation-fragment:2.7.+` | Fragment transactions, back stack |
| Navigation UI | `androidx.navigation:navigation-ui:2.7.+` | BottomNavigationView integration |
| Material Components | `com.google.android.material:material:1.11.+` | Material Design 3 widgets |
| ColorPickerView | `com.github.skydoves:colorpickerview:2.3.0` | HSV/RGB color picker wheel |
| MPAndroidChart | `com.github.PhilJay:MPAndroidChart:v3.1.0` | Bar and line charts for history |
| Gson | `com.google.code.gson:gson:2.10.+` | JSON serialization for profile sync |

---

## 4 · Project Structure

```
app/src/main/java/com/cafftrak/
├── CaffTrakApp.java                 # Application subclass; Room DB singleton
├── MainActivity.java                # Single Activity; hosts NavHostFragment + BottomNav
│
├── ble/
│   ├── CaffTrakBleManager.java      # Extends Nordic BleManager; GATT operations
│   ├── CaffTrakBleService.java      # Foreground Service; owns BleManager lifecycle
│   └── BleEvent.java                # Data class: weight, sip, nfc, status events
│
├── data/
│   ├── AppDatabase.java             # Room database (profiles, sip_events tables)
│   ├── ProfileDao.java              # DAO interface for profiles table
│   ├── SipEventDao.java             # DAO interface for sip_events table
│   ├── Profile.java                 # Room Entity: id, name, caffeine, color, nfc_uid
│   ├── SipEvent.java                # Room Entity: id, profile_id, timestamp, delta_g, caffeine_mg
│   ├── ProfileRepository.java       # Abstracts DAO + BLE sync; single source of truth
│   └── HistoryRepository.java       # Abstracts SipEvent DAO; daily/weekly aggregates
│
├── ui/
│   ├── dashboard/
│   │   ├── DashboardFragment.java   # Live weight, hydration bar, caffeine counter
│   │   └── DashboardViewModel.java  # Observes BLE events; computes display state
│   ├── history/
│   │   ├── HistoryFragment.java     # Event list + charts
│   │   ├── HistoryViewModel.java    # Queries Room; exposes filtered LiveData
│   │   └── SipEventAdapter.java     # RecyclerView adapter for event rows
│   ├── profiles/
│   │   ├── ProfilesFragment.java    # Profile list + add/edit/delete
│   │   ├── ProfilesViewModel.java   # CRUD operations via ProfileRepository
│   │   ├── ProfileAdapter.java      # RecyclerView adapter for profile cards
│   │   └── ProfileEditDialog.java   # DialogFragment for add/edit form
│   ├── led/
│   │   ├── LedControlFragment.java  # Color picker, pattern selector, brightness
│   │   └── LedControlViewModel.java # Sends LED commands via BLE
│   └── settings/
│       ├── SettingsFragment.java     # Goals, units, calibration wizard
│       └── SettingsViewModel.java    # Reads/writes SharedPreferences; triggers BLE calibration
│
├── util/
│   ├── UnitConverter.java           # g↔oz, mL↔fl oz
│   ├── CaffeineCalculator.java      # delta_g × density × caffeine_mg_per_ml
│   └── PrefsManager.java            # SharedPreferences wrapper (goals, units, thresholds)
│
└── res/
    ├── layout/                      # Fragment layouts (XML)
    ├── navigation/
    │   └── nav_graph.xml            # Navigation graph for 5 fragments
    ├── menu/
    │   └── bottom_nav_menu.xml      # BottomNavigationView items
    ├── values/
    │   ├── strings.xml
    │   ├── colors.xml
    │   └── themes.xml               # Material 3 theme
    └── drawable/                    # Icons, backgrounds
```

---

## 5 · Navigation Architecture

```
┌──────────────────────────────────────────────────────────┐
│                     MainActivity                          │
│                                                          │
│  ┌────────────────────────────────────────────────────┐  │
│  │              NavHostFragment                       │  │
│  │                                                    │  │
│  │   ┌────────────┐  ┌─────────┐  ┌──────────────┐  │  │
│  │   │ Dashboard  │  │ History │  │   Profiles   │  │  │
│  │   │ Fragment   │  │ Fragment│  │   Fragment   │  │  │
│  │   └────────────┘  └─────────┘  └──────┬───────┘  │  │
│  │                                        │          │  │
│  │   ┌────────────┐  ┌─────────┐  ┌──────┴───────┐  │  │
│  │   │ LED Control│  │Settings │  │ProfileEdit   │  │  │
│  │   │ Fragment   │  │Fragment │  │Dialog        │  │  │
│  │   └────────────┘  └─────────┘  └──────────────┘  │  │
│  └────────────────────────────────────────────────────┘  │
│                                                          │
│  ┌────────────────────────────────────────────────────┐  │
│  │   🏠 Dashboard  📊 History  ☕ Profiles  💡 LED  ⚙ │  │
│  │              BottomNavigationView                  │  │
│  └────────────────────────────────────────────────────┘  │
└──────────────────────────────────────────────────────────┘
```

The five bottom tabs correspond to the five top-level fragments. `ProfileEditDialog` is launched as a `DialogFragment` overlay from `ProfilesFragment`. The `SettingsFragment` calibration wizard uses a step-by-step dialog flow within the fragment.

---

## 6 · Screen Wireframes

### 6.1 · Dashboard

```
┌──────────────────────────────┐
│  CaffTrak          ● Connected│
│──────────────────────────────│
│                              │
│         ╔══════════╗         │
│         ║          ║         │
│         ║  342.5   ║         │
│         ║    g     ║         │
│         ║          ║         │
│         ╚══════════╝         │
│                              │
│  ┌─ ☕ Coffee ──────── ⟳ ──┐ │
│  │  0.4 mg/mL   ■ #663300 │ │
│  └─────────────────────────┘ │
│                              │
│  Hydration Today             │
│  ████████████░░░░░░  1250 mL │
│                     / 2000   │
│                              │
│  Caffeine Today              │
│  ██████░░░░░░░░░░░░  180 mg  │
│                     / 400    │
│                              │
│         ┌──────────┐         │
│         │   TARE   │         │
│         └──────────┘         │
│                              │
│──────────────────────────────│
│ 🏠    📊    ☕    💡    ⚙   │
└──────────────────────────────┘
```

**Element Descriptions:**

| Element | Widget | Behavior |
|---|---|---|
| Connection indicator | Toolbar icon / text | Green dot = connected; red dot = disconnected; pulsing = scanning |
| Weight readout | Large `TextView` | Updated via LiveData from BLE weight characteristic; 1 decimal place |
| Active profile card | `CardView` | Shows name, caffeine concentration, color swatch; tap ⟳ icon to cycle profile (sends BLE write) |
| Hydration bar | `ProgressBar` (horizontal) | Cumulative mL consumed today (sip deltas assuming 1 g ≈ 1 mL); goal from SharedPreferences |
| Caffeine bar | `ProgressBar` (horizontal) | Sum of (sip delta × profile caffeine_mg_per_ml) for today; limit from SharedPreferences |
| Tare button | `MaterialButton` | Sends `0x01` to Tare Command characteristic |

**ViewModel State:**

```
DashboardViewModel {
    LiveData<Float>          currentWeight      // from BLE notify
    LiveData<Profile>        activeProfile       // from BLE notify + Room lookup
    LiveData<Float>          todayHydrationMl    // Room query: SUM(delta_g) WHERE date=today
    LiveData<Float>          todayCaffeineMg     // Room query: SUM(caffeine_mg) WHERE date=today
    LiveData<ConnectionState> connectionState    // from BleService binding
    LiveData<Integer>        hydrationGoalMl     // from SharedPreferences
    LiveData<Integer>        caffeineLimitMg     // from SharedPreferences

    void onTarePressed()                         // sends BLE tare command
    void onCycleProfile()                        // sends BLE active profile write
}
```

---

### 6.2 · History

```
┌──────────────────────────────┐
│  History                     │
│──────────────────────────────│
│                              │
│  ┌──────────────────────────┐│
│  │  Today    This Week  All ││
│  └──────────────────────────┘│
│                              │
│  ┌──────────────────────────┐│
│  │  ┌───┐                   ││
│  │  │   │ ┌───┐             ││
│  │  │   │ │   │ ┌───┐      ││
│  │  │   │ │   │ │   │ ···  ││
│  │  └───┘ └───┘ └───┘      ││
│  │  Mon   Tue   Wed        ││
│  │                          ││
│  │  ■ Hydration  ■ Caffeine││
│  └──────────────────────────┘│
│                              │
│  Mar 4, 2026                 │
│  ┌──────────────────────────┐│
│  │ 2:34 PM  Coffee          ││
│  │ -45.2 g     18.1 mg     ││
│  ├──────────────────────────┤│
│  │ 2:21 PM  Coffee          ││
│  │ -32.8 g     13.1 mg     ││
│  ├──────────────────────────┤│
│  │ 1:05 PM  Water           ││
│  │ -120.3 g    0.0 mg      ││
│  ├──────────────────────────┤│
│  │ 11:22 AM  Coffee         ││
│  │ -52.1 g     20.8 mg     ││
│  ├──────────────────────────┤│
│  │          ···              ││
│  └──────────────────────────┘│
│                              │
│──────────────────────────────│
│ 🏠    📊    ☕    💡    ⚙   │
└──────────────────────────────┘
```

**Element Descriptions:**

| Element | Widget | Behavior |
|---|---|---|
| Time filter tabs | `TabLayout` | Switches between Today, This Week, All; updates chart and list |
| Chart | `BarChart` (MPAndroidChart) | Grouped bars: blue = hydration (mL), brown = caffeine (mg); X-axis = date |
| Event list | `RecyclerView` | Sorted by timestamp descending; each row shows time, profile name, delta weight, caffeine |
| Date headers | Sticky section headers | Group events by calendar date |

**ViewModel State:**

```
HistoryViewModel {
    LiveData<List<SipEvent>>     events         // filtered by tab selection
    LiveData<List<DailySummary>> chartData       // aggregated per day
    MutableLiveData<FilterMode>  filterMode      // TODAY, WEEK, ALL

    void setFilter(FilterMode mode)              // triggers Room re-query
}

DailySummary {
    String date            // "Mar 4"
    float  totalMl
    float  totalCaffeineMg
}
```

---

### 6.3 · Profiles

```
┌──────────────────────────────┐
│  Drink Profiles         [＋] │
│──────────────────────────────│
│                              │
│  ┌──────────────────────────┐│
│  │ ■ Water                  ││
│  │   0.0 mg/mL              ││
│  │   NFC: not bound         ││
│  │                   [edit] ││
│  ├──────────────────────────┤│
│  │ ■ Coffee                 ││
│  │   0.4 mg/mL              ││
│  │   NFC: A3:F2:01:8B       ││
│  │              [edit] [🗑] ││
│  ├──────────────────────────┤│
│  │ ■ Green Tea              ││
│  │   0.15 mg/mL             ││
│  │   NFC: not bound         ││
│  │              [edit] [🗑] ││
│  ├──────────────────────────┤│
│  │ ■ Coca-Cola              ││
│  │   0.096 mg/mL            ││
│  │   NFC: 7E:1A:CC:02       ││
│  │              [edit] [🗑] ││
│  └──────────────────────────┘│
│                              │
│                              │
│                              │
│──────────────────────────────│
│ 🏠    📊    ☕    💡    ⚙   │
└──────────────────────────────┘
```

**Profile Edit Dialog (opened by [＋] or [edit]):**

```
┌──────────────────────────────┐
│                              │
│    ┌─────────────────────┐   │
│    │                     │   │
│    │   Add Drink Profile │   │
│    │                     │   │
│    │  Name               │   │
│    │  ┌─────────────────┐│   │
│    │  │ Espresso        ││   │
│    │  └─────────────────┘│   │
│    │                     │   │
│    │  Caffeine (mg/mL)   │   │
│    │  ┌─────────────────┐│   │
│    │  │ 2.12            ││   │
│    │  └─────────────────┘│   │
│    │                     │   │
│    │  Profile Color      │   │
│    │  ┌───┐              │   │
│    │  │   │  #4A2800     │   │
│    │  └───┘  [Pick]      │   │
│    │                     │   │
│    │  NFC Tag            │   │
│    │  Not bound           │   │
│    │  [Bind NFC Tag]     │   │
│    │                     │   │
│    │  ┌──────┐ ┌──────┐  │   │
│    │  │Cancel│ │ Save │  │   │
│    │  └──────┘ └──────┘  │   │
│    │                     │   │
│    └─────────────────────┘   │
│                              │
└──────────────────────────────┘
```

**NFC Bind Flow (triggered by [Bind NFC Tag]):**

```
┌──────────────────────────────┐
│                              │
│    ┌─────────────────────┐   │
│    │                     │   │
│    │   Bind NFC Tag      │   │
│    │                     │   │
│    │   Place the NFC tag │   │
│    │   on the coaster    │   │
│    │   now...            │   │
│    │                     │   │
│    │      ┌───────┐      │   │
│    │      │  (●)  │      │   │
│    │      │  NFC  │      │   │
│    │      └───────┘      │   │
│    │                     │   │
│    │   Waiting for tag...│   │
│    │   ████░░░░░ timeout │   │
│    │                     │   │
│    │      [Cancel]       │   │
│    │                     │   │
│    └─────────────────────┘   │
│                              │
└──────────────────────────────┘
```

When the NFC Tag BLE characteristic notifies with a new UID, the dialog captures it, displays the UID for confirmation, and saves the binding on user confirmation.

**Element Descriptions:**

| Element | Widget | Behavior |
|---|---|---|
| Profile list | `RecyclerView` | Each card shows color swatch, name, caffeine concentration, NFC status |
| Add button [＋] | `FloatingActionButton` or Toolbar icon | Opens `ProfileEditDialog` in add mode |
| Edit button | `ImageButton` per row | Opens `ProfileEditDialog` in edit mode with pre-filled fields |
| Delete button | `ImageButton` per row | Confirmation dialog → Room delete → BLE profile sync |
| Color swatch | `View` with background color | Shown in list and edit dialog |
| Color picker | ColorPickerView (skydoves) | Opened from [Pick] button in edit dialog |
| NFC bind button | `MaterialButton` | Opens bind flow dialog; listens for NFC Tag BLE notification |
| Water profile | Non-deletable | Edit button only (no delete); name and caffeine fields disabled |

**ViewModel State:**

```
ProfilesViewModel {
    LiveData<List<Profile>>  allProfiles     // Room query, ordered by id
    
    void addProfile(Profile p)               // Room insert → BLE sync
    void updateProfile(Profile p)            // Room update → BLE sync
    void deleteProfile(int id)               // Room delete → BLE sync
    void bindNfcTag(int profileId, String uid) // update profile nfc_uid → BLE sync
    
    // BLE sync serializes all profiles to JSON and writes to Profile Sync characteristic
}
```

---

### 6.4 · LED Control

```
┌──────────────────────────────┐
│  LED Control                 │
│──────────────────────────────│
│                              │
│  Mode                        │
│  ┌──────────────────────────┐│
│  │ ● Profile-mapped         ││
│  │ ○ Solid color            ││
│  │ ○ Pulse                  ││
│  │ ○ Rainbow cycle          ││
│  └──────────────────────────┘│
│                              │
│  Color                       │
│      ╭─────────────╮        │
│     ╱    ·          ╲       │
│    │   ╱  ╲   ●      │      │
│    │  │    │          │      │
│    │   ╲  ╱           │      │
│     ╲        ·       ╱       │
│      ╰─────────────╯        │
│                              │
│  R [███████░░░] 180          │
│  G [██░░░░░░░░]  45          │
│  B [████░░░░░░] 102          │
│                              │
│  Brightness                  │
│  🔅 [██████████░░░░░] 🔆    │
│     ◄────── 180 ──────►     │
│                              │
│  ┌──────────────────────────┐│
│  │    Preview: ■■■■■■■■     ││
│  │    #B42D66               ││
│  └──────────────────────────┘│
│                              │
│──────────────────────────────│
│ 🏠    📊    ☕    💡    ⚙   │
└──────────────────────────────┘
```

**Element Descriptions:**

| Element | Widget | Behavior |
|---|---|---|
| Mode selector | `RadioGroup` | Profile-mapped = LEDs follow active profile color automatically; Solid/Pulse/Rainbow = manual override |
| Color picker wheel | `ColorPickerView` | HSV wheel; disabled when mode is Profile-mapped |
| RGB sliders | 3 × `SeekBar` | Alternative to wheel; values sync bidirectionally with the picker |
| Brightness slider | `SeekBar` (0–255) | Controls global brightness; updates in real time |
| Preview strip | Row of colored `View` elements | Simulates what the 12 LEDs will look like |
| Hex value | `TextView` | Displays current color as hex |

All changes are sent immediately to the ESP32 via the LED Command characteristic (5-byte packet: `[mode, R, G, B, brightness]`).

**Mode Byte Encoding:**

| Value | Mode |
|---|---|
| `0x00` | Profile-mapped (ESP32 controls color based on active profile) |
| `0x01` | Solid color (use R, G, B from payload) |
| `0x02` | Pulse (solid color with sine-wave brightness modulation) |
| `0x03` | Rainbow cycle (ignore R, G, B; use brightness) |

**ViewModel State:**

```
LedControlViewModel {
    MutableLiveData<Integer>  mode           // 0–3
    MutableLiveData<Integer>  red            // 0–255
    MutableLiveData<Integer>  green          // 0–255
    MutableLiveData<Integer>  blue           // 0–255
    MutableLiveData<Integer>  brightness     // 0–255
    
    void sendLedCommand()                    // pack 5 bytes, write to BLE
    // called on any slider/picker/mode change
}
```

---

### 6.5 · Settings

```
┌──────────────────────────────┐
│  Settings                    │
│──────────────────────────────│
│                              │
│  ── Goals ──────────────     │
│                              │
│  Daily hydration goal        │
│  ┌──────────┐                │
│  │ 2000  mL │                │
│  └──────────┘                │
│                              │
│  Daily caffeine limit        │
│  ┌──────────┐                │
│  │  400  mg │                │
│  └──────────┘                │
│                              │
│  ── Display ─────────────    │
│                              │
│  Weight unit                 │
│  ┌──────────────────────┐    │
│  │  ● Grams    ○ Ounces │    │
│  └──────────────────────┘    │
│                              │
│  ── Detection ───────────    │
│                              │
│  Sip threshold               │
│  ┌──────────┐                │
│  │   5    g │                │
│  └──────────┘                │
│                              │
│  ── Calibration ─────────    │
│                              │
│  ┌──────────────────────────┐│
│  │   Start Calibration      ││
│  │   Wizard                 ││
│  └──────────────────────────┘│
│                              │
│  ── About ───────────────    │
│                              │
│  Device: CaffTrak-A3F2       │
│  Firmware: —                 │
│  App version: 1.0.0          │
│                              │
│──────────────────────────────│
│ 🏠    📊    ☕    💡    ⚙   │
└──────────────────────────────┘
```

**Calibration Wizard Flow (4-step dialog sequence):**

```
Step 1                         Step 2
┌─────────────────────┐       ┌─────────────────────┐
│ Calibration Wizard  │       │ Calibration Wizard  │
│                     │       │                     │
│ Remove everything   │       │ Place a known       │
│ from the coaster.   │       │ weight on the       │
│                     │       │ coaster.            │
│ The coaster must be │       │                     │
│ completely empty.   │       │ Enter the weight:   │
│                     │       │ ┌──────────┐        │
│                     │       │ │  200   g │        │
│    [Cancel] [Next]  │       │ └──────────┘        │
└─────────────────────┘       │                     │
                              │    [Back]  [Next]   │
  → sends Tare command        └─────────────────────┘
                                → sends Calibrate cmd
                                  with known weight

Step 3                         Step 4
┌─────────────────────┐       ┌─────────────────────┐
│ Calibration Wizard  │       │ Calibration Wizard  │
│                     │       │                     │
│ Calibrating...      │       │ ✓ Calibration       │
│                     │       │   complete!         │
│    ████████░░░░     │       │                     │
│                     │       │ Current reading:    │
│ Please wait while   │       │   200.1 g           │
│ the coaster         │       │                     │
│ stabilizes.         │       │ Expected:           │
│                     │       │   200.0 g           │
│    [Cancel]         │       │                     │
└─────────────────────┘       │ Error: ±0.1 g       │
                              │                     │
  → waits for stable          │    [Done]           │
    weight reading            └─────────────────────┘
```

**ViewModel State:**

```
SettingsViewModel {
    MutableLiveData<Integer>  hydrationGoalMl
    MutableLiveData<Integer>  caffeineLimitMg
    MutableLiveData<String>   weightUnit           // "g" or "oz"
    MutableLiveData<Integer>  sipThresholdG
    LiveData<String>          deviceName            // from BLE
    LiveData<String>          connectionStatus

    void saveGoals()                                // write to SharedPreferences
    void startCalibration()                         // initiate wizard; sends BLE commands
    void sendCalibrateCommand(float knownWeight)    // BLE write to Tare Command char
}
```

---

## 7 · BLE Communication Layer

### 7.1 · CaffTrakBleManager

Extends `no.nordicsemi.android.ble.BleManager`. Handles GATT service discovery, characteristic caching, notification subscriptions, and write operations.

**GATT Characteristic References (cached after discovery):**

```
BluetoothGattCharacteristic charWeight;        // 0xCAF1
BluetoothGattCharacteristic charSipEvent;      // 0xCAF2
BluetoothGattCharacteristic charNfcTag;        // 0xCAF3
BluetoothGattCharacteristic charLedCommand;    // 0xCAF4
BluetoothGattCharacteristic charDeviceStatus;  // 0xCAF5
BluetoothGattCharacteristic charTareCommand;   // 0xCAF6
BluetoothGattCharacteristic charActiveProfile; // 0xCAF7
BluetoothGattCharacteristic charProfileSync;   // 0xCAF8
```

**Connection Initialization Sequence:**

```
BleManager.connect(device)
    │
    ▼
isRequiredServiceSupported()
    │ discover service 0x0000CAFF-...
    │ cache all 8 characteristics
    │ return true / false
    ▼
initialize()
    │ enableNotifications(charWeight)
    │ enableNotifications(charSipEvent)
    │ enableNotifications(charNfcTag)
    │ enableNotifications(charDeviceStatus)
    │ enableNotifications(charActiveProfile)
    │ requestMtu(64)
    │ readCharacteristic(charWeight)         → initial weight
    │ readCharacteristic(charActiveProfile)  → initial profile index
    │ readCharacteristic(charDeviceStatus)   → initial status
    │ writeCharacteristic(charProfileSync, profileJson)  → push profiles
    ▼
connection ready — begin streaming
```

**Notification Data Parsing:**

| Characteristic | Raw Bytes | Parsed |
|---|---|---|
| Weight (4 B) | `[b0 b1 b2 b3]` | `Float.intBitsToFloat(ByteBuffer.wrap(b).order(LITTLE_ENDIAN).getInt())` |
| Sip Event (9 B) | `[profIdx, t0 t1 t2 t3, d0 d1 d2 d3]` | profile index (uint8), timestamp (uint32 LE → epoch sec), delta_g (float32 LE) |
| NFC Tag (1–10 B) | `[uid bytes]` | Hex-encoded string: `"A3:F2:01:8B"` |
| Device Status (1 B) | `[bits]` | Bit 0: drink present, Bit 1: connected, Bit 2: calibrating, Bit 3: error |
| Active Profile (1 B) | `[idx]` | Profile index (uint8) |

### 7.2 · CaffTrakBleService

A foreground `Service` that keeps the BLE connection alive when the app is in the background. It owns the `CaffTrakBleManager` instance and exposes a `Binder` for Fragments to observe events via LiveData.

**Service Lifecycle:**

```
App Launch
    │
    ▼
MainActivity.onCreate()
    │ bindService(CaffTrakBleService)
    │ start foreground notification ("CaffTrak connected")
    ▼
Service.onBind()
    │ create CaffTrakBleManager
    │ begin scanning for "CaffTrak-XXXX"
    │ on device found → connect
    ▼
Running (foreground)
    │ BleManager streams notifications
    │ Service exposes LiveData to bound Activities/Fragments
    ▼
App closed / unbound
    │ Service continues in foreground (background tracking)
    │ stops after 30 min idle (no BLE connection)
```

**LiveData Exposed by Service Binder:**

```
LiveData<Float>              liveWeight
LiveData<BleEvent.Sip>      sipEvents        // emitted on each sip notification
LiveData<String>             nfcTagUid        // emitted on each NFC notification
LiveData<Integer>            deviceStatus     // bitfield
LiveData<Integer>            activeProfileIdx
LiveData<ConnectionState>    connectionState  // DISCONNECTED, SCANNING, CONNECTED
```

---

## 8 · Data Layer

### 8.1 · Room Database

```
@Database(entities = {Profile.class, SipEvent.class}, version = 1)
public abstract class AppDatabase extends RoomDatabase {
    public abstract ProfileDao profileDao();
    public abstract SipEventDao sipEventDao();
}
```

### 8.2 · Entities

**Profile:**

```
@Entity(tableName = "profiles")
Profile {
    @PrimaryKey(autoGenerate = true)
    int     id
    String  name              // NOT NULL
    float   caffeineMgPerMl   // NOT NULL, default 0
    int     colorRgb          // NOT NULL, packed 0x00RRGGBB
    String  nfcUid            // nullable, hex string "A3:F2:01:8B"
}
```

**SipEvent:**

```
@Entity(tableName = "sip_events",
        foreignKeys = @ForeignKey(
            entity = Profile.class,
            parentColumns = "id",
            childColumns = "profileId"))
SipEvent {
    @PrimaryKey(autoGenerate = true)
    int     id
    int     profileId         // FK → profiles.id
    long    timestamp         // epoch milliseconds
    float   deltaG            // weight decrease in grams (positive value)
    float   caffeineMg        // computed: deltaG × density × caffeineMgPerMl
}
```

### 8.3 · DAOs

**ProfileDao:**

```
@Query("SELECT * FROM profiles ORDER BY id ASC")
LiveData<List<Profile>> getAll()

@Query("SELECT * FROM profiles WHERE id = :id")
Profile getById(int id)

@Insert
long insert(Profile profile)

@Update
void update(Profile profile)

@Delete
void delete(Profile profile)

@Query("SELECT * FROM profiles WHERE nfcUid = :uid LIMIT 1")
Profile findByNfcUid(String uid)
```

**SipEventDao:**

```
@Insert
void insert(SipEvent event)

@Query("SELECT * FROM sip_events WHERE timestamp >= :startMs ORDER BY timestamp DESC")
LiveData<List<SipEvent>> getEventsSince(long startMs)

@Query("SELECT * FROM sip_events ORDER BY timestamp DESC")
LiveData<List<SipEvent>> getAll()

@Query("SELECT SUM(deltaG) FROM sip_events WHERE timestamp >= :startMs")
LiveData<Float> getTotalMlSince(long startMs)

@Query("SELECT SUM(caffeineMg) FROM sip_events WHERE timestamp >= :startMs")
LiveData<Float> getTotalCaffeineSince(long startMs)

@Query("SELECT date(timestamp/1000, 'unixepoch', 'localtime') as day, " +
       "SUM(deltaG) as totalMl, SUM(caffeineMg) as totalCaffeine " +
       "FROM sip_events WHERE timestamp >= :startMs " +
       "GROUP BY day ORDER BY day ASC")
LiveData<List<DailySummary>> getDailySummaries(long startMs)
```

### 8.4 · Profile Sync to ESP32

Whenever the profile list changes (add, edit, delete, NFC bind), the `ProfileRepository` triggers a BLE sync:

```
ProfileRepository.syncToCoaster() {
    1. Query all profiles from Room (on background thread)
    2. Serialize to compact JSON:
       [{"n":"Water","c":0.0,"r":30719,"u":"","l":0}, ...]
    3. Convert to byte[]
    4. Write to charProfileSync via CaffTrakBleManager
    5. If write fails (disconnected), queue for next connection
}
```

The JSON is kept compact (short keys, no whitespace) to fit within the 128-byte BLE characteristic limit. With 8 profiles at ~30 bytes each, the payload is ~240 bytes, which may require multiple BLE writes with offset (the Nordic BLE library handles chunked writes automatically via Long Write / Reliable Write).

---

## 9 · Key Interaction Flows

### 9.1 · Sip Detection → History Update

```
ESP32                          BLE                    Android App
──────                         ───                    ───────────
weight_update()
  │ sip detected
  │ delta = 45.2 g
  │ profile_idx = 1
  ▼
ble_notify_sip(1, time, 45.2)
                          ────────────────────▶
                               Notify 0xCAF2
                               [01, t0 t1 t2 t3, d0 d1 d2 d3]
                                                    │
                                                    ▼
                                              BleManager parses
                                              SipEvent callback
                                                    │
                                                    ▼
                                              Service.sipEvents
                                              LiveData.postValue()
                                                    │
                                              ┌─────┴──────┐
                                              │            │
                                              ▼            ▼
                                        DashboardVM   HistoryRepo
                                        updates       .insertSip()
                                        hydration     │
                                        + caffeine    ▼
                                        bars          Room INSERT
                                                      sip_events
                                                      │
                                                      ▼
                                                  HistoryVM
                                                  LiveData
                                                  auto-updates
```

### 9.2 · Profile Edit → BLE Sync

```
User                    ProfilesFragment       ProfilesVM        BLE
────                    ────────────────        ──────────        ───
taps [edit] on Coffee
                        opens EditDialog
                            │
changes caffeine            │
  0.4 → 0.5                │
taps [Save]                 │
                        dialog.onSave()
                            │
                            ▼
                        viewModel.updateProfile(p)
                                                    │
                                                    ├─ Room UPDATE
                                                    │  profiles SET
                                                    │  caffeine=0.5
                                                    │  WHERE id=2
                                                    │
                                                    ├─ syncToCoaster()
                                                    │  serialize all
                                                    │  profiles → JSON
                                                    │
                                                    └──────────────▶
                                                         Write 0xCAF8
                                                         [JSON blob]
                                                              │
                                                         ESP32 receives
                                                         profiles_sync()
                                                         saves to NVS
```

### 9.3 · NFC Tag Bind

```
User                    ProfileEditDialog       BLE              ESP32
────                    ─────────────────       ───              ─────
taps [Bind NFC Tag]
                        opens bind dialog
                        starts 30s timeout
                        subscribes to NFC
                        Tag notifications

places tag on coaster                                           nfc_poll()
                                                                  │ new UID
                                                                  ▼
                                                         ble_notify_nfc_tag
                                                    ◀──────────────
                                               Notify 0xCAF3
                                               [A3 F2 01 8B]
                        │
                        ▼
                   dialog shows:
                   "Found: A3:F2:01:8B"
                   [Confirm]  [Cancel]

taps [Confirm]
                        viewModel.bindNfcTag(
                          profileId=3,
                          uid="A3:F2:01:8B")
                                │
                                ├─ Room UPDATE profiles
                                │  SET nfc_uid="A3:F2:01:8B"
                                │  WHERE id=3
                                │
                                └─ syncToCoaster() → BLE write
```

---

## 10 · Permissions

```xml
<uses-permission android:name="android.permission.BLUETOOTH" />
<uses-permission android:name="android.permission.BLUETOOTH_ADMIN" />
<uses-permission android:name="android.permission.BLUETOOTH_SCAN" />
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<uses-feature android:name="android.hardware.bluetooth_le" android:required="true" />
```

Runtime permission requests are handled in `MainActivity.onCreate()` — the app requests `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, and `ACCESS_FINE_LOCATION` (required for BLE scanning on Android 11 and below). On Android 12+, location is not required if `BLUETOOTH_SCAN` has `usesPermissionFlags="neverForLocation"`.

---

## 11 · Error Handling and Edge Cases

| Scenario | App Behavior |
|---|---|
| BLE device not found after 30s scan | Show "CaffTrak not found" dialog with Retry / Help options |
| BLE disconnects mid-session | Show "Reconnecting..." indicator in toolbar; auto-reconnect via Nordic BLE library; queue pending writes |
| Profile sync fails (write error) | Retry on next connection; show toast "Sync failed — will retry" |
| Sip event with unknown profile index | Look up index in local profile list; if missing, attribute to "Unknown" and log warning |
| Room database migration | Version 1 only; future migrations handled via Room `Migration` classes |
| Calibration wizard timeout | If stable reading not achieved within 15s at Step 3, show "Could not stabilize — ensure coaster is on a flat surface" with Retry option |
| App killed while service running | Foreground service survives; continues BLE connection and buffering; data flushed when app reopens and binds |
| Multiple CaffTrak devices in range | Scan results show list of device names with MAC addresses; user selects one; selected MAC is saved in SharedPreferences for auto-reconnect |