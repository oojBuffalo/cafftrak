package com.example.cafftrak;

// CaffTrakBleManager.java
// Extends Nordic BLE Library's BleManager to handle the CaffTrak GATT service.
// Sprint 1: Parse CAF1 (weight), CAF2 (sip event), CAF5 (device status), CAF7 (active profile).
// Sprint 2: Write CAF6 (tare), write CAF7 (profile switch), reconnect resilience.
// Sprint 4: Read/write CAF9 (coaster settings).
// Follows connect sequence from BLE_INTERFACE.md:
//   1. Connect + requestMtu(64)
//   2. Discover service, cache all 9 characteristics
//   3. Subscribe: CAF1, CAF2, CAF3, CAF5, CAF7
//   4. Read: CAF5, CAF7, CAF1, CAF9
//   5. Write: CAF8 (profile sync JSON)

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import no.nordicsemi.android.ble.BleManager;
import no.nordicsemi.android.ble.WriteRequest;

public class CaffTrakBleManager extends BleManager {

    private static final String TAG = "CaffTrakBleManager";

    // ===== Cached Characteristic References =====
    private BluetoothGattCharacteristic charWeight;        // CAF1
    private BluetoothGattCharacteristic charSipEvent;      // CAF2
    private BluetoothGattCharacteristic charNfcTag;        // CAF3
    private BluetoothGattCharacteristic charLedCommand;    // CAF4
    private BluetoothGattCharacteristic charDeviceStatus;  // CAF5
    private BluetoothGattCharacteristic charTareCommand;   // CAF6
    private BluetoothGattCharacteristic charActiveProfile; // CAF7
    private BluetoothGattCharacteristic charProfileSync;   // CAF8
    private BluetoothGattCharacteristic charCoasterSettings; // CAF9

    // ===== Listener Interface =====
    // CaffTrakBleService implements this to receive all parsed BLE data for updates
    // Methods are called by initialize() when new data arrives
    private BleDataListener dataListener;

    public interface BleDataListener {
        void onWeightChanged(float weightGrams);
        void onSipEvent(int profileIndex, float deltaGrams);
        void onDeviceStatusChanged(int statusBits);
        void onActiveProfileChanged(int profileIndex);
        void onNfcTagScanned(String uidHex);
        void onCoasterSettingsRead(int removalTimeout, int sipSensitivity, int placeSensitivity);
    }

    public void setDataListener(BleDataListener listener) {
        this.dataListener = listener;
    }

    public CaffTrakBleManager(@NonNull Context context) {
        super(context);
    }

    // ===== SERVICE DISCOVERY =====
    // Called automatically after connecting. Find service and cache all 9 characteristics.

    @Override
    protected boolean isRequiredServiceSupported(@NonNull BluetoothGatt gatt) {

        BluetoothGattService service = gatt.getService(BleConstants.SERVICE_UUID);

        if (service == null) {
            Log.e(TAG, "CaffTrak service not found!");
            return false;
        }

        // Cache all characteristic references
        charWeight = service.getCharacteristic(BleConstants.CHAR_WEIGHT); // CAF1
        charSipEvent = service.getCharacteristic(BleConstants.CHAR_SIP_EVENT); // CAF2
        charNfcTag = service.getCharacteristic(BleConstants.CHAR_NFC_TAG);  // CAF3
        charLedCommand = service.getCharacteristic(BleConstants.CHAR_LED_CMD);  // CAF4
        charDeviceStatus = service.getCharacteristic(BleConstants.CHAR_DEVICE_STATUS);  // CAF5
        charTareCommand = service.getCharacteristic(BleConstants.CHAR_TARE_CMD);  // CAF6
        charActiveProfile = service.getCharacteristic(BleConstants.CHAR_ACTIVE_PROFILE); // CAF7
        charProfileSync = service.getCharacteristic(BleConstants.CHAR_PROFILE_SYNC); // CAF8
        charCoasterSettings = service.getCharacteristic(BleConstants.CHAR_COASTER_SETTINGS); // CAF9

        // Weight and sip event for the midterm demo (CAF1 and CAF2)
        boolean ready = charWeight != null && charSipEvent != null;

        Log.d(TAG, "Service discovery: weight=" + (charWeight != null)
                + " sip=" + (charSipEvent != null)
                + " status=" + (charDeviceStatus != null)
                + " profile=" + (charActiveProfile != null)
                + " tare=" + (charTareCommand != null)
                + " settings=" + (charCoasterSettings != null));

        return ready;
    }

    @Override
    protected void onServicesInvalidated() {
        // Connection lost — clear all cached references
        charWeight = null;
        charSipEvent = null;
        charNfcTag = null;
        charLedCommand = null;
        charDeviceStatus = null;
        charTareCommand = null;
        charActiveProfile = null;
        charProfileSync = null;
        charCoasterSettings = null;
    }

    // ===== INITIALIZATION =====
    // Subscribe to notifications and do initial reads after service discovery.

    @Override
    protected void initialize() {

        // Request MTU >= 64 as specified in BLE_INTERFACE.md
        requestMtu(64).enqueue();

        if (charWeight != null) {
            setNotificationCallback(charWeight).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 4) {
                    float weight = ByteBuffer.wrap(bytes)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .getFloat();
                    if (weight < 0) weight = 0;

                    if (dataListener != null) {
                        dataListener.onWeightChanged(weight);
                    }
                }
            });
            enableNotifications(charWeight).enqueue();

            // Read initial weight
            readCharacteristic(charWeight).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 4) {
                    float weight = ByteBuffer.wrap(bytes)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .getFloat();
                    if (weight < 0) weight = 0;
                    if (dataListener != null) {
                        dataListener.onWeightChanged(weight);
                    }
                }
            }).enqueue();
        }

        // --- CAF2: Sip Event (9 bytes: uint8 profileIdx + uint32 timestamp + float32 deltaG) ---
        // App assigns wall-clock timestamp on receipt (ESP32 has no RTC)
        if (charSipEvent != null) {
            setNotificationCallback(charSipEvent).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 9) {
                    int profileIndex = bytes[0] & 0xFF;

                    // bytes [1-4] = uint32 seconds since boot (for ordering only, we ignore for display)

                    // bytes [5-8] = float32 delta grams (positive)
                    float deltaGrams = ByteBuffer.wrap(bytes, 5, 4)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .getFloat();

                    Log.d(TAG, "Sip event: profile=" + profileIndex + " delta=" + deltaGrams + "g");

                    if (dataListener != null) {
                        dataListener.onSipEvent(profileIndex, deltaGrams);
                    }
                }
            });
            enableNotifications(charSipEvent).enqueue();
        }

        // --- CAF3: NFC Tag (1-10 bytes raw UID) ---
        // Convert to hex string like "A3:F2:01:8B"
        if (charNfcTag != null) {
            setNotificationCallback(charNfcTag).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 1) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < bytes.length; i++) {
                        if (i > 0) sb.append(":");
                        sb.append(String.format("%02X", bytes[i]));
                    }
                    String uidHex = sb.toString();
                    Log.d(TAG, "NFC tag: " + uidHex);

                    if (dataListener != null) {
                        dataListener.onNfcTagScanned(uidHex);
                    }
                }
            });
            enableNotifications(charNfcTag).enqueue();
        }

        // --- CAF5: Device Status (1 byte bitfield) ---
        // Bit 0: drink present, Bit 2: calibrating, Bit 3: error
        if (charDeviceStatus != null) {
            setNotificationCallback(charDeviceStatus).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 1) {
                    int statusBits = bytes[0] & 0xFF;
                    Log.d(TAG, "Device status: 0x" + Integer.toHexString(statusBits));

                    if (dataListener != null) {
                        dataListener.onDeviceStatusChanged(statusBits);
                    }
                }
            });
            enableNotifications(charDeviceStatus).enqueue();

            // Read initial status
            readCharacteristic(charDeviceStatus).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 1) {
                    if (dataListener != null) {
                        dataListener.onDeviceStatusChanged(bytes[0] & 0xFF);
                    }
                }
            }).enqueue();
        }

        // --- CAF7: Active Profile (1 byte uint8 index 0-7) ---
        // Notifies on button cycle, NFC auto-select, or app write
        if (charActiveProfile != null) {
            setNotificationCallback(charActiveProfile).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 1) {
                    int profileIndex = bytes[0] & 0xFF;
                    Log.d(TAG, "Active profile: " + profileIndex);

                    if (dataListener != null) {
                        dataListener.onActiveProfileChanged(profileIndex);
                    }
                }
            });
            enableNotifications(charActiveProfile).enqueue();

            // Read initial active profile
            readCharacteristic(charActiveProfile).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 1) {
                    if (dataListener != null) {
                        dataListener.onActiveProfileChanged(bytes[0] & 0xFF);
                    }
                }
            }).enqueue();
        }

        // --- CAF9: Coaster Settings (6 bytes: timeout, sip sens, place sens, 3 reserved) ---
        // Read on connect to discover current coaster config
        if (charCoasterSettings != null) {
            readCharacteristic(charCoasterSettings).with((device, data) -> {
                byte[] bytes = data.getValue();
                if (bytes != null && bytes.length >= 6) {
                    int removalTimeout = bytes[0] & 0xFF;
                    int sipSensitivity = bytes[1] & 0xFF;
                    int placeSensitivity = bytes[2] & 0xFF;
                    Log.d(TAG, "Coaster settings: timeout=" + removalTimeout
                            + " sip=" + sipSensitivity + " place=" + placeSensitivity);

                    if (dataListener != null) {
                        dataListener.onCoasterSettingsRead(removalTimeout, sipSensitivity, placeSensitivity);
                    }
                }
            }).enqueue();
        }
    }

    // ===== WRITE OPERATIONS =====

    // Write LED command to CAF4 (5 bytes: mode, R, G, B, brightness)
    public void writeLedCommand(byte mode, byte r, byte g, byte b, byte brightness) {
        if (charLedCommand != null) {
            byte[] data = new byte[]{mode, r, g, b, brightness};
            writeCharacteristic(charLedCommand, data,
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE).enqueue();
            Log.d(TAG, "LED command sent: mode=" + mode + " brightness=" + brightness);
        }
    }

    // Write tare command to CAF6 (0x01 = tare)
    // Add in other calibration commands after midterm
    public void writeTare() {
        if (charTareCommand != null) {
            writeCharacteristic(charTareCommand, new byte[]{0x01},
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE).enqueue();
            Log.d(TAG, "Tare command sent");
        }
    }

    // Write enter calibration mode to CAF6 (0x02)
    public void writeEnterCalibration() {
        if (charTareCommand != null) {
            writeCharacteristic(charTareCommand, new byte[]{0x02},
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE).enqueue();
            Log.d(TAG, "Enter calibration mode sent");
        }
    }

    // Write confirm calibration to CAF6 (0x03 + float32 LE known weight)
    public void writeConfirmCalibration(float knownWeightG) {
        if (charTareCommand != null) {
            byte[] data = new byte[5];
            data[0] = 0x03;
            ByteBuffer.wrap(data, 1, 4).order(ByteOrder.LITTLE_ENDIAN).putFloat(knownWeightG);
            writeCharacteristic(charTareCommand, data,
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE).enqueue();
            Log.d(TAG, "Confirm calibration sent: " + knownWeightG + "g");
        }
    }

    // Write cancel calibration to CAF6 (0x04)
    public void writeCancelCalibration() {
        if (charTareCommand != null) {
            writeCharacteristic(charTareCommand, new byte[]{0x04},
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE).enqueue();
            Log.d(TAG, "Cancel calibration sent");
        }
    }
// --------------------------------------------------------------------------------------------- //

    // Write active profile index to CAF7
    public void writeActiveProfile(int profileIndex) {
        if (charActiveProfile != null) {
            writeCharacteristic(charActiveProfile, new byte[]{(byte) profileIndex},
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE).enqueue();
            Log.d(TAG, "Active profile set to: " + profileIndex);
        }
    }
    // ----------------------------------------------------------------------------------------- //

    // Write profile sync JSON to CAF8 (Write With Response for reliability)
    public void writeProfileSync(byte[] jsonBytes) {
        if (charProfileSync != null) {
            writeCharacteristic(charProfileSync, jsonBytes,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT).enqueue();
            Log.d(TAG, "Profile sync sent: " + jsonBytes.length + " bytes");
        }
    }
    // ------------------------------------------------------------------------------------------ //

    // Write coaster settings to CAF9 (6 bytes: timeout, sip sens, place sens, 3 reserved)
    public void writeCoasterSettings(byte[] settingsBytes) {
        if (charCoasterSettings != null) {
            writeCharacteristic(charCoasterSettings, settingsBytes,
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE).enqueue();
            Log.d(TAG, "Coaster settings sent");
        }
    }
}