package com.example.cafftrak;

// BleConstants.java
// All BLE UUIDs shared between the Android app and ESP32 firmware.
// Match exactly with Elijah's firmware definitions.
// Defined in BLE_INTERFACE.md — the contract between app and coaster.

import java.util.UUID;

public class BleConstants {

    // ===== GATT Service UUID =====
    public static final UUID SERVICE_UUID =
            UUID.fromString("0000CAFF-0000-1000-8000-00805F9B34FB");

    // ===== Characteristic UUIDs =====

    // CAF1 — Weight (Read + Notify, 4 bytes float32 LE)
    public static final UUID CHAR_WEIGHT =
            UUID.fromString("0000CAF1-0000-1000-8000-00805F9B34FB");

    // CAF2 — Sip Event (Notify, 9 bytes)
    // [0] profile index, [1-4] uint32 timestamp, [5-8] float32 delta grams
    public static final UUID CHAR_SIP_EVENT =
            UUID.fromString("0000CAF2-0000-1000-8000-00805F9B34FB");

    // CAF3 — NFC Tag (Read + Notify, 1-10 bytes)
    public static final UUID CHAR_NFC_TAG =
            UUID.fromString("0000CAF3-0000-1000-8000-00805F9B34FB");

    // CAF4 — LED Command (Write, 5 bytes)
    public static final UUID CHAR_LED_CMD =
            UUID.fromString("0000CAF4-0000-1000-8000-00805F9B34FB");

    // CAF5 — Device Status (Read + Notify, 1 byte bitfield)
    public static final UUID CHAR_DEVICE_STATUS =
            UUID.fromString("0000CAF5-0000-1000-8000-00805F9B34FB");

    // CAF6 — Tare / Calibration (Write, 1 or 5 bytes)
    public static final UUID CHAR_TARE_CMD =
            UUID.fromString("0000CAF6-0000-1000-8000-00805F9B34FB");

    // CAF7 — Active Profile (Read + Write + Notify, 1 byte)
    public static final UUID CHAR_ACTIVE_PROFILE =
            UUID.fromString("0000CAF7-0000-1000-8000-00805F9B34FB");

    // CAF8 — Profile Sync (Write With Response, variable length JSON)
    public static final UUID CHAR_PROFILE_SYNC =
            UUID.fromString("0000CAF8-0000-1000-8000-00805F9B34FB");

    // CAF9 — Coaster Settings (Read + Write, 6 bytes)
    public static final UUID CHAR_COASTER_SETTINGS =
            UUID.fromString("0000CAF9-0000-1000-8000-00805F9B34FB");

    // ===== Device Name Prefix =====
    public static final String DEVICE_NAME_PREFIX = "CaffTrak-";

    // ===== Device Status Bitmasks =====
    public static final int STATUS_DRINK_PRESENT = 0x01;   // Bit 0
    public static final int STATUS_CALIBRATING   = 0x04;   // Bit 2
    public static final int STATUS_ERROR         = 0x08;   // Bit 3
}
