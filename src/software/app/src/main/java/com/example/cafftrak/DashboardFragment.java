package com.example.cafftrak;

// DashboardFragment.java
// Main screen — caffeine gauge, live weight, BLE status, tare button.
// Sprint 1: Update Dashboard live state from BLE rather than manual entries.
// Sprint 2: Connection indicator, live weight, active profile, tare command for demo.

import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.ekn.gruzer.gaugelibrary.HalfGauge;
import com.ekn.gruzer.gaugelibrary.Range;
import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DashboardFragment extends Fragment {

    // ===== UI Elements =====
    private HalfGauge halfGauge;
    private TextView tvCaffeineAmount;
    private TextView tvDailyPercentage;
    private TextView tvTotalToday;
    private TextView tvDrinkCount;
    private TextView tvLastDrink;
    private TextView tvSubtitle;
    private View bleStatusDot;
    private TextView tvLiveWeight;
    private TextView tvActiveProfile;
    private TextView tvConnectionStatus;
    private MaterialButton btnTare;
    private MaterialButton btnConnect;

    // ===== Caffeine Model =====
    private double halfLifeMs = 5.0 * 60 * 60 * 1000;
    private double decayConstant = Math.log(2) / halfLifeMs;
    private double dailyLimitMg = 400.0;

    // Handler for periodic gauge updates
    private Handler updateHandler = new Handler(Looper.getMainLooper());
    private Runnable updateRunnable;
    private static final long UPDATE_INTERVAL_MS = 30000;

    // Cached events for periodic decay recalculation
    private List<SipEvent> cachedEvents;

    // ===== BLE Service Reference =====
    private CaffTrakBleService bleService;

    // ===== Profile Lookup (Bug 2 fix) =====
    // cachedProfiles now stores the CAF8 sync-ordered list, not the raw Room id-ordered list.
    // This ensures getProfileNameByIndex() returns the correct name for the firmware's index.
    private ProfileRepository profileRepository;
    private List<Profile> cachedProfiles;

    // Background executor for building the sync-ordered profile list
    // (Room queries can't run on the main thread)
    private ExecutorService profileExecutor = Executors.newSingleThreadExecutor();

    // Flag for drink present or not
    private boolean drinkPresent = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_dashboard, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Bind UI elements
        halfGauge = view.findViewById(R.id.half_gauge);
        tvCaffeineAmount = view.findViewById(R.id.tv_caffeine_amount);
        tvDailyPercentage = view.findViewById(R.id.tv_daily_percentage);
        tvTotalToday = view.findViewById(R.id.tv_total_today);
        tvDrinkCount = view.findViewById(R.id.tv_drink_count);
        tvLastDrink = view.findViewById(R.id.tv_last_drink);
        tvSubtitle = view.findViewById(R.id.tv_subtitle);
        bleStatusDot = view.findViewById(R.id.ble_status_dot);
        tvLiveWeight = view.findViewById(R.id.tv_live_weight);
        tvActiveProfile = view.findViewById(R.id.tv_active_profile);
        tvConnectionStatus = view.findViewById(R.id.tv_connection_status);
        btnTare = view.findViewById(R.id.btn_tare);
        btnConnect = view.findViewById(R.id.btn_connect);

        // Load settings
        dailyLimitMg = SettingsFragment.getDailyLimit(getContext());
        loadSensitivity();
        setupGauge();

        // Tare button — sends 0x01 to CAF6 (Sprint 2)
        if (btnTare != null) {
            btnTare.setOnClickListener(v -> {
                if (bleService != null) bleService.sendTare();
            });
        }

        // Connect button — triggers BLE scan
        if (btnConnect != null) {
            btnConnect.setOnClickListener(v -> {
                if (bleService != null) bleService.startScan();
            });
        }

        // Start periodic gauge updates
        startPeriodicUpdates();

        // If service is already bound (e.g. tab switch), observe immediately
        if (getActivity() instanceof MainActivity) {
            CaffTrakBleService svc = ((MainActivity) getActivity()).getBleService();
            if (svc != null) onServiceReady(svc);
        }
    }

    // ===== BLE SERVICE OBSERVATION =====
    // Called by MainActivity when the BLE service is bound and ready

    public void onServiceReady(CaffTrakBleService service) {
        this.bleService = service;

        // Observe live weight from CAF1
        service.getLiveWeight().observe(getViewLifecycleOwner(), weight -> {
            if (tvLiveWeight != null) {
                if (drinkPresent) {
                    tvLiveWeight.setText(String.format(Locale.US, "%.1f g", weight));
                    tvLiveWeight.setTextColor(Color.parseColor("#34D399"));
                } else {
                    tvLiveWeight.setText("No drink");
                    tvLiveWeight.setTextColor(Color.parseColor("#8A919A"));
                }
            }
        });

        // Observe connection state for status indicator
        service.getConnectionState().observe(getViewLifecycleOwner(), connected -> {
            if (bleStatusDot != null) {
                bleStatusDot.setBackgroundResource(connected ?
                        R.drawable.status_dot_connected : R.drawable.status_dot_disconnected);
            }
        });

        service.getScanStatus().observe(getViewLifecycleOwner(), status -> {
            if (btnConnect != null) {
                btnConnect.setText(status);
                boolean canConnect = status.equals("Connect") ||
                        status.equals("Disconnected") ||
                        status.equals("Connection failed") ||
                        status.equals("Bluetooth off") ||
                        status.equals("Scanner unavailable") ||
                        status.equals("Device not found, retry");
                btnConnect.setEnabled(canConnect);
            }
            if (tvConnectionStatus != null) {
                tvConnectionStatus.setText(status);
            }
        });

        // Observe profile list from Room — when profiles change, rebuild the
        // sync-ordered cached list on a background thread so getProfileNameByIndex()
        // uses the same ordering as the CAF8 JSON array on the firmware.
        profileRepository = new ProfileRepository(requireActivity().getApplication());
        cachedProfiles = new ArrayList<>();
        profileRepository.getAllProfiles().observe(getViewLifecycleOwner(), profiles -> {
            // Profiles table changed — rebuild the sync-ordered list off the main thread
            refreshSyncOrderedProfiles(service);
        });

        // Observe active profile from CAF7
        // Update the active profile name in the UI (observe)
        service.getActiveProfileIndex().observe(getViewLifecycleOwner(), index -> {
            if (tvActiveProfile != null) {
                tvActiveProfile.setText(getProfileNameByIndex(index));
            }
        });

        // Observe device status from CAF5
        service.getDeviceStatus().observe(getViewLifecycleOwner(), status -> {
            drinkPresent = (status & BleConstants.STATUS_DRINK_PRESENT) != 0; // Drink present or not
            if (tvLiveWeight != null) {
                if (drinkPresent) {
                    // Will get overwritten immediately by the weight observer with actual value
                    tvLiveWeight.setTextColor(Color.parseColor("#34D399"));
                } else {
                    tvLiveWeight.setText("No drink");
                    tvLiveWeight.setTextColor(Color.parseColor("#8A919A"));
                }
            }
            // Also refresh active profile display
            if (tvActiveProfile != null) {
                if (drinkPresent) {
                    Integer idx = bleService.getActiveProfileIndex().getValue();
                    if (idx != null) {
                        tvActiveProfile.setText(getProfileNameByIndex(idx));
                        tvActiveProfile.setTextColor(Color.parseColor("#22D3EE"));
                    }
                } else {
                    tvActiveProfile.setText("—");
                    tvActiveProfile.setTextColor(Color.parseColor("#8A919A"));
                }
            }
        });
        // Observe sip events from Room to update caffeine gauge with decay
        long todayStart = getTodayStartMs();
        service.getSipEventRepository().getEventsSince(todayStart)
                .observe(getViewLifecycleOwner(), events -> {
                    cachedEvents = events;
                    recalculateGauge();
                });

        service.getSipEventRepository().getCountSince(todayStart)
                .observe(getViewLifecycleOwner(), count -> {
                    if (tvDrinkCount != null) {
                        tvDrinkCount.setText(String.valueOf(count != null ? count : 0));
                    }
                });
    }

    // ===== SYNC-ORDERED PROFILE REFRESH (Bug 2 fix) =====
    // Rebuilds cachedProfiles on a background thread using the same ordering
    // as the CAF8 JSON array. Called whenever the profiles LiveData fires
    // (profile add/edit/delete) so the Dashboard always has the correct mapping.

    private void refreshSyncOrderedProfiles(CaffTrakBleService service) {
        profileExecutor.execute(() -> {
            // Build the sync-ordered list on background thread (Room queries)
            List<Profile> ordered = ProfileRepository.getSyncOrderedList();

            // Post back to main thread to update the cached list and refresh UI
            new Handler(Looper.getMainLooper()).post(() -> {
                cachedProfiles = ordered;

                // Refresh the active profile name display with the new list
                Integer currentIndex = service.getActiveProfileIndex().getValue();
                if (currentIndex != null && tvActiveProfile != null) {
                    if (drinkPresent) {
                        tvActiveProfile.setText(getProfileNameByIndex(currentIndex));
                        tvActiveProfile.setTextColor(Color.parseColor("#22D3EE"));
                    } else {
                        tvActiveProfile.setText("—");
                        tvActiveProfile.setTextColor(Color.parseColor("#8A919A"));
                    }
                }
            });
        });
    }

    // ===== GAUGE SETUP =====

    private void setupGauge() {
        double greenEnd = dailyLimitMg * 0.70;
        double yellowEnd = dailyLimitMg * 0.87;

        Range greenRange = new Range();
        greenRange.setColor(Color.parseColor("#34D399"));
        greenRange.setFrom(0);
        greenRange.setTo(greenEnd);

        Range yellowRange = new Range();
        yellowRange.setColor(Color.parseColor("#FBBF24"));
        yellowRange.setFrom(greenEnd);
        yellowRange.setTo(yellowEnd);

        Range redRange = new Range();
        redRange.setColor(Color.parseColor("#F87171"));
        redRange.setFrom(yellowEnd);
        redRange.setTo(dailyLimitMg);

        halfGauge.addRange(greenRange);
        halfGauge.addRange(yellowRange);
        halfGauge.addRange(redRange);

        halfGauge.setMinValue(0);
        halfGauge.setMaxValue(dailyLimitMg);
        halfGauge.setValueColor(Color.TRANSPARENT);
        halfGauge.setNeedleColor(Color.parseColor("#E8EAED"));
    }

    // ===== RECALCULATE GAUGE WITH DECAY =====
    // Uses the same exponential decay model as the History chart.
    // Called when LiveData emits new events and every 30 seconds via the periodic handler.

    private void recalculateGauge() {
        if (cachedEvents == null || cachedEvents.isEmpty()) {
            updateGaugeFromTotal(0f);
            return;
        }
        long now = System.currentTimeMillis();
        double total = 0;
        for (SipEvent event : cachedEvents) {
            double elapsed = now - event.getTimestamp();
            total += event.getCaffeineMg() * Math.exp(-decayConstant * elapsed);
        }
        updateGaugeFromTotal((float) total);
    }

    // ===== UPDATE GAUGE FROM ROOM TOTAL =====
    // Called when LiveData from Room emits a new total caffeine value

    private void updateGaugeFromTotal(float totalCaffeineMg) {
        double percentage = (totalCaffeineMg / dailyLimitMg) * 100;

        halfGauge.setValue(totalCaffeineMg);

        if (tvCaffeineAmount != null) {
            tvCaffeineAmount.setText(String.format(Locale.US, "%.0f mg", totalCaffeineMg));
        }
        if (tvDailyPercentage != null) {
            tvDailyPercentage.setText(String.format(Locale.US, "%.0f%% of daily limit", percentage));
        }
        if (tvTotalToday != null) {
            tvTotalToday.setText(String.format(Locale.US, "%.0fmg", totalCaffeineMg));
        }

        // Color based on zone
        if (tvCaffeineAmount != null) {
            if (percentage < 70) {
                tvCaffeineAmount.setTextColor(Color.parseColor("#34D399"));
            } else if (percentage < 87) {
                tvCaffeineAmount.setTextColor(Color.parseColor("#FBBF24"));
            } else {
                tvCaffeineAmount.setTextColor(Color.parseColor("#F87171"));
            }
        }
    }

    // ===== SENSITIVITY =====

    private void loadSensitivity() {
        String sensitivity = SettingsFragment.getSensitivity(getContext());
        switch (sensitivity) {
            case "low": halfLifeMs = 6.0 * 60 * 60 * 1000; break;
            case "high": halfLifeMs = 4.0 * 60 * 60 * 1000; break;
            default: halfLifeMs = 5.0 * 60 * 60 * 1000; break;
        }
        decayConstant = Math.log(2) / halfLifeMs;

        if (tvSubtitle != null) {
            double hours = halfLifeMs / (60.0 * 60 * 1000);
            tvSubtitle.setText(String.format(Locale.US, "Half-life: %.0fh (%s sensitivity)", hours, sensitivity));
        }
    }

    // ===== PERIODIC UPDATES =====

    private void startPeriodicUpdates() {
        updateRunnable = () -> {
            // Recalculate gauge with decay every 30 seconds so the needle
            // gradually ticks down as caffeine is metabolized
            recalculateGauge();
            updateHandler.postDelayed(updateRunnable, UPDATE_INTERVAL_MS);
        };
        updateHandler.postDelayed(updateRunnable, UPDATE_INTERVAL_MS);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (updateRunnable != null) updateHandler.removeCallbacks(updateRunnable);
    }

    // ===== TAB SWITCH REFRESH =====

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            dailyLimitMg = SettingsFragment.getDailyLimit(getContext());

            ViewGroup parent = (ViewGroup) halfGauge.getParent();
            int index = parent.indexOfChild(halfGauge);
            ViewGroup.LayoutParams params = halfGauge.getLayoutParams();
            parent.removeView(halfGauge);
            halfGauge = new HalfGauge(getContext());
            halfGauge.setLayoutParams(params);
            parent.addView(halfGauge, index);

            loadSensitivity();
            setupGauge();
            recalculateGauge();
        }
    }

    // ===== HELPERS =====

    private long getTodayStartMs() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
        cal.set(java.util.Calendar.MINUTE, 0);
        cal.set(java.util.Calendar.SECOND, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    // Look up profile name by index from the cached sync-ordered profile list.
    // This list matches the CAF8 JSON array ordering, so firmware index N
    // correctly maps to the profile at position N in this list.
    private String getProfileNameByIndex(int index) {
        if (cachedProfiles != null && index >= 0 && index < cachedProfiles.size()) {
            return cachedProfiles.get(index).getName();
        }
        return "Unknown";
    }
}
