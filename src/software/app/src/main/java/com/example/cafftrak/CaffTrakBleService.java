package com.example.cafftrak;

// CaffTrakBleService.java
// Foreground service that keeps the BLE connection alive.
// Owns the CaffTrakBleManager and SipEventRepository.
// Sprint 1: Scan, connect, ingest CAF1/CAF2/CAF5/CAF7, persist sip events to Room.
// Sprint 2: Tare/profile write pass-through, reconnect resilience, demo-ready stability.
// Sprint 4: CAF9 coaster settings read/write pass-through.

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import no.nordicsemi.android.ble.observer.ConnectionObserver;

public class CaffTrakBleService extends Service implements CaffTrakBleManager.BleDataListener {

    private static final String TAG = "CaffTrakBleService";
    private static final String CHANNEL_ID = "cafftrak_ble_channel";
    private static final int NOTIFICATION_ID = 1;
    private static final long SCAN_TIMEOUT_MS = 10000;  // 10 seconds timeout to stop scanning

    // ===== BLE Manager =====
    private CaffTrakBleManager bleManager;  // Nordic BLE manager
    private BluetoothAdapter bluetoothAdapter;
    private BluetoothLeScanner scanner;
    private Handler scanHandler = new Handler(Looper.getMainLooper());

    // ===== Data Persistence =====
    private SipEventRepository sipEventRepository;  // Database to keep the sip events
    private ProfileRepository profileRepository;    // Database for drink profiles

    // ===== Background Thread for Sip Processing =====
    // Room queries must run off the main thread — this executor handles
    // the profile lookup + sip event insert when a CAF2 notification arrives
    private ExecutorService sipExecutor = Executors.newSingleThreadExecutor();

    // ===== Profile State =====
    // Hardcoded profile list for midterm demo for now
    // private String[] profileNames = {"Water", "Coffee", "Tea", "Soda", "Energy", "Custom", "Custom", "Custom"};
    // private float[] profileCaffeineMgPerMl = {0.0f, 0.4f, 0.15f, 0.096f, 0.32f, 0.0f, 0.0f, 0.0f};

    // ===== LiveData Streams =====
    // Fragments observe these to update UI in real time
    private MutableLiveData<Float> liveWeight = new MutableLiveData<>(0f);
    private MutableLiveData<Boolean> connectionState = new MutableLiveData<>(false);
    private MutableLiveData<String> scanStatus = new MutableLiveData<>("Connect");
    private MutableLiveData<Integer> deviceStatus = new MutableLiveData<>(0);
    private MutableLiveData<Integer> activeProfileIndex = new MutableLiveData<>(0);
    private MutableLiveData<String> lastNfcUid = new MutableLiveData<>("");

    // CAF9 — Coaster settings read from ESP32 on connect
    // Defaults match firmware defaults from BLE_INTERFACE.md
    private MutableLiveData<Integer> removalTimeout = new MutableLiveData<>(10);     // 1–60 seconds
    private MutableLiveData<Integer> sipSensitivity = new MutableLiveData<>(1);      // 0=low, 1=medium, 2=high
    private MutableLiveData<Integer> placeSensitivity = new MutableLiveData<>(1);    // 0=low, 1=medium, 2=high

    // One-shot listener for NFC bind flow — ContainerEditDialog sets this
    // to receive the next CAF3 notification during tag binding
    private NfcScanListener nfcScanListener;

    public interface NfcScanListener {
        void onNfcScanned(String uidHex);
    }

    public void setNfcScanListener(NfcScanListener listener) {
        this.nfcScanListener = listener;
    }

    // ===== Service Binder =====
    private final IBinder binder = new LocalBinder();

    // Static reference so dialogs can reach the service (e.g. for NFC bind flow)
    private static CaffTrakBleService instance;

    public class LocalBinder extends Binder {
        public CaffTrakBleService getService() {
            return CaffTrakBleService.this;
        }
    }

    public static CaffTrakBleService getInstance() {
        return instance; // getter method
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onCreate() {
        instance = this;
        super.onCreate();
        createNotificationChannel();

        // Initialize sip event repository / database for persist data
        sipEventRepository = new SipEventRepository(this);

        // Initialize profile repository for looking up drink profiles
        profileRepository = new ProfileRepository(getApplication());

        // Initialize BLE
        BluetoothManager btManager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        if (btManager != null) {
            bluetoothAdapter = btManager.getAdapter();
        }

        bleManager = new CaffTrakBleManager(this);
        bleManager.setDataListener(this);

        ProfileRepository.setBleManager(bleManager); // Sync all profiles to the coaster over BLE


        // Observe connection state changes for UI and reconnect handling
        bleManager.setConnectionObserver(new ConnectionObserver() {
            @Override
            public void onDeviceConnecting(@NonNull BluetoothDevice device) {
                scanStatus.postValue("Connecting...");
            }

            @Override
            public void onDeviceConnected(@NonNull BluetoothDevice device) {
                connectionState.postValue(true);
                scanStatus.postValue("Connected");
                updateNotification("Connected to coaster");
            }

            @Override
            public void onDeviceFailedToConnect(@NonNull BluetoothDevice device, int reason) {
                connectionState.postValue(false);
                scanStatus.postValue("Connection failed");
            }

            @Override
            public void onDeviceReady(@NonNull BluetoothDevice device) {
                Log.d(TAG, "Device ready — all notifications active");
                syncProfilesOnConnect();
            }

            @Override
            public void onDeviceDisconnecting(@NonNull BluetoothDevice device) {
                scanStatus.postValue("Disconnecting...");
            }

            @Override
            public void onDeviceDisconnected(@NonNull BluetoothDevice device, int reason) {
                connectionState.postValue(false);
                scanStatus.postValue("Disconnected");
                liveWeight.postValue(0f);
                updateNotification("Disconnected");
            }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIFICATION_ID, buildNotification("CaffTrak — Ready"));
        return START_STICKY;
    }

    // ===== SCANNING =====

    @SuppressLint("MissingPermission")
    public void startScan() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            scanStatus.postValue("Bluetooth off");
            return;
        }

        scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner == null) {
            scanStatus.postValue("Scanner unavailable");
            return;
        }

        scanStatus.postValue("Scanning...");
        scanner.startScan(scanCallback);
        scanHandler.postDelayed(this::stopScan, SCAN_TIMEOUT_MS);
    }

    @SuppressLint("MissingPermission")
    public void stopScan() {
        if (scanner != null) {
            scanner.stopScan(scanCallback);
        }
        scanHandler.removeCallbacksAndMessages(null);
        // If still scanning when stopped, it means we timed out without finding a device
        if ("Scanning...".equals(scanStatus.getValue())) {
            scanStatus.postValue("Device not found, retry");
        }
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @SuppressLint("MissingPermission")
        @Override
        // Everytime the scanner finds a BLE device, onScanResult fires
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice device = result.getDevice();
            String name = device.getName();

            // Filter only the device that starts with CaffTrak-
            if (name != null && name.startsWith(BleConstants.DEVICE_NAME_PREFIX)) {
                Log.d(TAG, "Found CaffTrak device: " + name);
                stopScan();
                connect(device); // Connect to the device when found
            }
        }
    };

    // ===== CONNECTING =====

    @SuppressLint("MissingPermission")
    private void connect(BluetoothDevice device) {
        scanStatus.postValue("Connecting to " + device.getName() + "...");
        bleManager.connect(device)
                .retry(3, 200)
                .useAutoConnect(true)  // Auto-reconnect on disconnect (Sprint 2 resilience)
                .enqueue();
    }

    // ===== DISCONNECT =====

    public void disconnect() {
        bleManager.disconnect().enqueue();
    }

    // ===== BLE DATA LISTENER CALLBACKS =====
    // Called by CaffTrakBleManager when notifications arrive

    @Override
    public void onWeightChanged(float weightGrams) {
        liveWeight.postValue(weightGrams);
    }

    @Override
    public void onSipEvent(int profileIndex, float deltaGrams) {
        // Look up the real profile from the sync-ordered list — this matches
        // the EXACT same ordering as the CAF8 JSON array sent to the ESP32.
        // The BLE callback may arrive on the main thread, so we run the Room query
        // and sip insert together on the sipExecutor background thread.
        sipExecutor.execute(() -> {
            // Get the profile list in CAF8 sync order (container-linked first, then unlinked).
            // This matches what the firmware stores — profileIndex from CAF2 is an index
            // into THIS ordered list, not the raw Room profiles table sorted by id.
            List<Profile> syncOrdered = ProfileRepository.getSyncOrderedList();

            // Look up by index — profileIndex from ESP32 is the position in the CAF8 array
            String name;
            float caffeineMgPerMl;

            if (profileIndex >= 0 && profileIndex < syncOrdered.size()) {
                Profile profile = syncOrdered.get(profileIndex);
                name = profile.getName();
                caffeineMgPerMl = profile.getCaffeineMgPerMl();
            } else {
                // Fallback if index is out of range (shouldn't happen, but be safe)
                name = "Unknown";
                caffeineMgPerMl = 0f;
                Log.w(TAG, "Sip event profile index " + profileIndex
                        + " out of range (have " + syncOrdered.size() + " profiles in sync list)");
            }

            // Calculate caffeine: delta_grams × caffeine_mg_per_ml
            // (grams ≈ mL for water-based beverages)
            float caffeineMg = deltaGrams * caffeineMgPerMl;

            // App assigns wall-clock timestamp (ESP32 has no RTC)
            long timestamp = System.currentTimeMillis();

            // Persist to Room database
            SipEvent event = new SipEvent(profileIndex, name, timestamp, deltaGrams, caffeineMg);
            sipEventRepository.insert(event);

            Log.d(TAG, "Sip persisted: " + name + " " + deltaGrams + "g = " + caffeineMg + "mg caffeine");
        });
    }

    @Override
    public void onDeviceStatusChanged(int statusBits) {
        deviceStatus.postValue(statusBits);
    }

    @Override
    public void onActiveProfileChanged(int profileIndex) {
        activeProfileIndex.postValue(profileIndex); // CAF7 active profile index
    }

    @Override
    public void onNfcTagScanned(String uidHex) {
        lastNfcUid.postValue(uidHex);

        // Forward to one-shot NFC bind listener if active
        if (nfcScanListener != null) {
            nfcScanListener.onNfcScanned(uidHex);
            nfcScanListener = null;  // one-shot — clear after firing
        }
    }

    @Override
    public void onCoasterSettingsRead(int removalTimeoutVal, int sipSensitivityVal, int placeSensitivityVal) {
        // CAF9 read on connect — store coaster's current settings in LiveData
        // SettingsFragment observes these to populate the coaster settings UI
        removalTimeout.postValue(removalTimeoutVal);
        sipSensitivity.postValue(sipSensitivityVal);
        placeSensitivity.postValue(placeSensitivityVal);
        Log.d(TAG, "Coaster settings received: timeout=" + removalTimeoutVal
                + " sip=" + sipSensitivityVal + " place=" + placeSensitivityVal);
    }

    // ===== WRITE PASS-THROUGH (Sprint 2) =====
    // Fragments call these to send commands to the coaster

    // ----------------- CAF4 -------------------------
    public void sendLedCommand(int mode, int r, int g, int b, int brightness) {
        bleManager.writeLedCommand((byte) mode, (byte) r, (byte) g, (byte) b, (byte) brightness);
    }

    // ----------------- CAF6 -------------------------
    public void sendTare() {
        bleManager.writeTare();
    }

    public void sendEnterCalibration() {
        bleManager.writeEnterCalibration();
    }

    public void sendConfirmCalibration(float knownWeightG) {
        bleManager.writeConfirmCalibration(knownWeightG);
    }

    public void sendCancelCalibration() {
        bleManager.writeCancelCalibration();
    }

    // ----------------- CAF7 -------------------------

    public void sendActiveProfile(int profileIndex) {
        bleManager.writeActiveProfile(profileIndex);
    }

    // ----------------- CAF8 -------------------------

    public void sendProfileSync(byte[] jsonBytes) {
        bleManager.writeProfileSync(jsonBytes);
    }

    // ----------------- CAF9 -------------------------

    // Pack and send coaster settings to CAF9 (Sprint 4)
    // 6 bytes: [timeout, sipSens, placeSens, 0x00, 0x00, 0x00]
    public void sendCoasterSettings(int timeout, int sipSens, int placeSens) {
        byte[] payload = new byte[] {
                (byte) timeout,
                (byte) sipSens,
                (byte) placeSens,
                0x00, 0x00, 0x00  // reserved bytes
        };
        bleManager.writeCoasterSettings(payload);
    }

    // ===== LIVEDATA ACCESSORS (Fragments can observe but not modify) =====

    public LiveData<Float> getLiveWeight() { return liveWeight; }
    public LiveData<Boolean> getConnectionState() { return connectionState; }
    public LiveData<String> getScanStatus() { return scanStatus; }
    public LiveData<Integer> getDeviceStatus() { return deviceStatus; }
    public LiveData<Integer> getActiveProfileIndex() { return activeProfileIndex; }
    public LiveData<String> getLastNfcUid() { return lastNfcUid; }
    public SipEventRepository getSipEventRepository() { return sipEventRepository; }

    // CAF9 — Coaster settings (read from coaster on connect)
    public LiveData<Integer> getRemovalTimeout() { return removalTimeout; }
    public LiveData<Integer> getSipSensitivity() { return sipSensitivity; }
    public LiveData<Integer> getPlaceSensitivity() { return placeSensitivity; }

    // ===== NOTIFICATION =====

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "CaffTrak BLE Connection", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Keeps the connection to your CaffTrak coaster alive");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text) {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("CaffTrak")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_home)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String text) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(text));
        }
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
        stopScan();
        bleManager.disconnect().enqueue();
    }

    // Sync all profiles to coaster on BLE connect
    private void syncProfilesOnConnect() {
        new Thread(() -> {
            profileRepository.syncToCoaster();
        }).start();
    }
}
