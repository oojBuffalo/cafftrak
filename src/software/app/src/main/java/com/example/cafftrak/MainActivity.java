package com.example.cafftrak;

// MainActivity.java
// Shell activity — bottom nav, fragment management, BLE service binding.
// Sprint 1: BLE manager/service scaffolding and lifecycle binding from app shell.
// Sprint 2: Service accessible from all fragments for tare, profile switch, live data.

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    // References to our three tab fragments
    private DashboardFragment dashboardFragment;
    private ProfilesFragment profilesFragment;
    private ContainersFragment containersFragment;
    private HistoryFragment historyFragment;
    private SettingsFragment settingsFragment;
    private Fragment activeFragment;

    // ===== BLE SERVICE BINDING =====
    // The BLE service runs in the foreground and owns the BLE connection.
    // All fragments access it through getBleService() to observe LiveData and send commands.
    private CaffTrakBleService bleService;
    private boolean serviceBound = false;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            CaffTrakBleService.LocalBinder localBinder = (CaffTrakBleService.LocalBinder) binder;
            bleService = localBinder.getService();
            serviceBound = true;

            // Notify fragments that the service is ready
            if (dashboardFragment != null) dashboardFragment.onServiceReady(bleService);
            if (historyFragment != null) historyFragment.onServiceReady(bleService);
            if (settingsFragment != null) settingsFragment.onServiceReady(bleService);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            bleService = null;
            serviceBound = false;
        }
    };

    // ===== BLE PERMISSION REQUEST =====
    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                // After permissions granted, start the BLE service
                startAndBindBleService();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize fragments
        dashboardFragment = new DashboardFragment();
        profilesFragment = new ProfilesFragment();
        containersFragment = new ContainersFragment();
        historyFragment = new HistoryFragment();
        settingsFragment = new SettingsFragment();

        // Set dashboard as the default/active fragment
        activeFragment = dashboardFragment;

        // Add all three fragments to the container, but only show dashboard
        getSupportFragmentManager().beginTransaction()
                .add(R.id.fragment_container, settingsFragment, "settings").hide(settingsFragment)
                .add(R.id.fragment_container, profilesFragment, "profiles").hide(profilesFragment)
                .add(R.id.fragment_container, containersFragment, "containers").hide(containersFragment)
                .add(R.id.fragment_container, historyFragment, "history").hide(historyFragment)
                .add(R.id.fragment_container, dashboardFragment, "dashboard")
                .commit();

        setupBottomNavigation();

        // Request permissions then start BLE service
        requestBlePermissions();
    }

    private void setupBottomNavigation() {
        BottomNavigationView bottomNav = findViewById(R.id.bottom_navigation);

        bottomNav.setOnItemSelectedListener(item -> {
            Fragment selectedFragment;

            int itemId = item.getItemId();
            if (itemId == R.id.nav_home) {
                selectedFragment = dashboardFragment;
            } else if (itemId == R.id.nav_history) {
                selectedFragment = historyFragment;
            } else if (itemId == R.id.nav_containers) {
                    selectedFragment = containersFragment;
            } else if (itemId == R.id.nav_settings) {
                selectedFragment = settingsFragment;
            } else if (itemId == R.id.nav_profiles) {
                selectedFragment = profilesFragment;
            } else {
                return false;
            }

            getSupportFragmentManager().beginTransaction()
                    .hide(activeFragment)
                    .show(selectedFragment)
                    .commit();

            activeFragment = selectedFragment;
            return true;
        });
    }

    // ===== BLE SERVICE LIFECYCLE =====

    private void startAndBindBleService() {
        Intent intent = new Intent(this, CaffTrakBleService.class);
        startService(intent);
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (serviceBound) {
            unbindService(serviceConnection);
            serviceBound = false;
        }
    }

    // Fragments call this to get the BLE service
    public CaffTrakBleService getBleService() {
        return bleService;
    }

    // ===== BLE PERMISSIONS =====

    private void requestBlePermissions() {
        List<String> permissionsNeeded = new ArrayList<>();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                permissionsNeeded.add(Manifest.permission.BLUETOOTH_SCAN);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                permissionsNeeded.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissionsNeeded.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissionsNeeded.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionsNeeded.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }

        if (!permissionsNeeded.isEmpty()) {
            permissionLauncher.launch(permissionsNeeded.toArray(new String[0]));
        } else {
            // Permissions already granted
            startAndBindBleService();
        }
    }
}
