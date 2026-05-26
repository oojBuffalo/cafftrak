package com.example.cafftrak;

// SettingsFragment.java
// User preferences: daily caffeine limit, sensitivity.
// Coaster settings: removal timeout, sip sensitivity, place sensitivity (CAF9).
// LED color picker and brightness (CAF4).
// Calibration wizard (CAF6).
// Sprint 4: Added coaster settings, LED control, calibration wizard.

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.util.Locale;

public class SettingsFragment extends Fragment {

    private static final String PREFS_NAME = "cafftrak_settings";

    public static final String KEY_DAILY_LIMIT = "daily_limit";
    public static final String KEY_SENSITIVITY = "sensitivity";

    public static final float DEFAULT_DAILY_LIMIT = 400f;
    public static final String DEFAULT_SENSITIVITY = "medium";

    // ===== App Settings UI =====
    private TextInputEditText etDailyLimit;
    private RadioGroup rgSensitivity;
    private MaterialButton btnSave;

    // ===== Coaster Settings UI (CAF9) =====
    private TextView tvCoasterStatus;
    private SeekBar sbRemovalTimeout;
    private TextView tvRemovalTimeoutValue;
    private RadioGroup rgSipSensitivity;
    private RadioGroup rgPlaceSensitivity;

    // ===== LED Brightness UI (CAF4) =====
    private SeekBar sbLedBrightness;
    private TextView tvLedBrightnessValue;

    // ===== BLE Service Reference =====
    private CaffTrakBleService bleService;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // App settings views
        etDailyLimit = view.findViewById(R.id.et_daily_limit);
        rgSensitivity = view.findViewById(R.id.rg_sensitivity);
        btnSave = view.findViewById(R.id.btn_save_settings);
        Button btnClearData = view.findViewById(R.id.btn_clear_data);

        // Coaster settings views (CAF9)
        tvCoasterStatus = view.findViewById(R.id.tv_coaster_status);
        sbRemovalTimeout = view.findViewById(R.id.sb_removal_timeout);
        tvRemovalTimeoutValue = view.findViewById(R.id.tv_removal_timeout_value);
        rgSipSensitivity = view.findViewById(R.id.rg_sip_sensitivity);
        rgPlaceSensitivity = view.findViewById(R.id.rg_place_sensitivity);

        // LED brightness (CAF4)
        sbLedBrightness = view.findViewById(R.id.sb_led_brightness);
        tvLedBrightnessValue = view.findViewById(R.id.tv_led_brightness_value);

        loadSettings();

        // Update the timeout label as the user drags the SeekBar
        sbRemovalTimeout.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvRemovalTimeoutValue.setText(progress + "s");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // Save button — saves app settings to SharedPreferences and coaster settings to CAF9
        btnSave.setOnClickListener(v -> saveSettings());

        // Clear Button for database
        btnClearData.setOnClickListener(v -> {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Clear All Data?")
                    .setMessage("This will permanently delete all sip events. Your history, charts, and daily totals will be reset to zero. This cannot be undone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear", (dialog, which) -> {
                        SipEventRepository repo = new SipEventRepository(requireContext());
                        repo.deleteAll();

                        Toast.makeText(requireContext(), "All tracking data cleared", Toast.LENGTH_SHORT).show();
                    })
                    .show();
        });

        // LED brightness — send to coaster when user releases slider
        sbLedBrightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvLedBrightnessValue.setText(String.valueOf(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                CaffTrakBleService svc = null;
               if (getActivity() instanceof MainActivity) {
                    svc = ((MainActivity) getActivity()).getBleService();
               }
               Boolean conn = svc != null ? svc.getConnectionState().getValue() : null;
               if (svc == null || conn == null || !conn) {
                  Toast.makeText(getContext(), "Connect to coaster first", Toast.LENGTH_SHORT).show();
                   return;
               }
                svc.sendLedCommand(0x00, 0, 0, 0, seekBar.getProgress());
                Toast.makeText(getContext(), "Brightness set to " + seekBar.getProgress(), Toast.LENGTH_SHORT).show();
            }
        });

        // LED color picker button
        view.findViewById(R.id.btn_led_color).setOnClickListener(v -> showLedColorPicker());

        // Calibration wizard button
        Button btnCalibrate = view.findViewById(R.id.btn_start_calibration);
        btnCalibrate.setOnClickListener(v -> startCalibrationWizard());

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

        // Observe connection state to show/hide coaster status message
        service.getConnectionState().observe(getViewLifecycleOwner(), connected -> {
            if (tvCoasterStatus != null) {
                tvCoasterStatus.setText(connected
                        ? "Connected — settings read from coaster"
                        : "Not connected — showing defaults");
            }
        });

        // Observe CAF9 coaster settings — update UI when read on connect
        // Drink Removal Timeout
        service.getRemovalTimeout().observe(getViewLifecycleOwner(), timeout -> {
            if (sbRemovalTimeout != null) {
                sbRemovalTimeout.setProgress(timeout);
                tvRemovalTimeoutValue.setText(timeout + "s");
            }
        });

        // Sip detection sensitivity
        service.getSipSensitivity().observe(getViewLifecycleOwner(), sensitivity -> {
            if (rgSipSensitivity != null) {
                switch (sensitivity) {
                    case 0: rgSipSensitivity.check(R.id.rb_sip_low); break;
                    case 2: rgSipSensitivity.check(R.id.rb_sip_high); break;
                    default: rgSipSensitivity.check(R.id.rb_sip_medium); break;
                }
            }
        });

        // Place detection sensitivity
        service.getPlaceSensitivity().observe(getViewLifecycleOwner(), sensitivity -> {
            if (rgPlaceSensitivity != null) {
                switch (sensitivity) {
                    case 0: rgPlaceSensitivity.check(R.id.rb_place_low); break;
                    case 2: rgPlaceSensitivity.check(R.id.rb_place_high); break;
                    default: rgPlaceSensitivity.check(R.id.rb_place_medium); break;
                }
            }
        });
    }

    private void loadSettings() {
        SharedPreferences prefs = getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        float dailyLimit = prefs.getFloat(KEY_DAILY_LIMIT, DEFAULT_DAILY_LIMIT);
        etDailyLimit.setText(String.valueOf((int) dailyLimit));

        String sensitivity = prefs.getString(KEY_SENSITIVITY, DEFAULT_SENSITIVITY);
        switch (sensitivity) {
            case "low": rgSensitivity.check(R.id.rb_low); break;
            case "high": rgSensitivity.check(R.id.rb_high); break;
            default: rgSensitivity.check(R.id.rb_medium); break;
        }
    }

    private void saveSettings() {
        // Save app settings to SharedPreferences
        SharedPreferences prefs = getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();

        try {
            float dailyLimit = Float.parseFloat(etDailyLimit.getText().toString());
            editor.putFloat(KEY_DAILY_LIMIT, dailyLimit);
        } catch (NumberFormatException e) {
            editor.putFloat(KEY_DAILY_LIMIT, DEFAULT_DAILY_LIMIT);
        }

        int selectedId = rgSensitivity.getCheckedRadioButtonId();
        if (selectedId == R.id.rb_low) editor.putString(KEY_SENSITIVITY, "low");
        else if (selectedId == R.id.rb_high) editor.putString(KEY_SENSITIVITY, "high");
        else editor.putString(KEY_SENSITIVITY, "medium");

        editor.apply();

        // Send coaster settings to CAF9 if connected
        if (bleService != null) {
            int timeout = sbRemovalTimeout.getProgress();

            int sipSens = 1;
            int sipId = rgSipSensitivity.getCheckedRadioButtonId();
            if (sipId == R.id.rb_sip_low) sipSens = 0;
            else if (sipId == R.id.rb_sip_high) sipSens = 2;

            int placeSens = 1;
            int placeId = rgPlaceSensitivity.getCheckedRadioButtonId();
            if (placeId == R.id.rb_place_low) placeSens = 0;
            else if (placeId == R.id.rb_place_high) placeSens = 2;

            bleService.sendCoasterSettings(timeout, sipSens, placeSens);
        }

        Toast.makeText(getContext(), "Settings saved", Toast.LENGTH_SHORT).show();
    }

    // ===== HELPER METHODS =====

    public static float getDailyLimit(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getFloat(KEY_DAILY_LIMIT, DEFAULT_DAILY_LIMIT);
    }

    public static String getSensitivity(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_SENSITIVITY, DEFAULT_SENSITIVITY);
    }

    // ===== LED COLOR PICKER (CAF4) =====

    private void showLedColorPicker() {
        CaffTrakBleService service = null;
        if (getActivity() instanceof MainActivity) {
            service = ((MainActivity) getActivity()).getBleService();
        }
        Boolean connected = service != null ? service.getConnectionState().getValue() : null;
        if (service == null || connected == null || !connected) {
            Toast.makeText(getContext(), "Connect to coaster first", Toast.LENGTH_SHORT).show();
            return;
        }
        final CaffTrakBleService bleSvc = service;

        // Reuse the same layout as profile edit — has R/G/B sliders + color preview
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_profile_edit, null);

        // Hide name and caffeine fields — only need the color part
        ((View) dialogView.findViewById(R.id.et_profile_name).getParent()).setVisibility(View.GONE);
        ((View) dialogView.findViewById(R.id.et_caffeine).getParent()).setVisibility(View.GONE);

        View colorPreview = dialogView.findViewById(R.id.view_color_preview);
        TextView tvHex = dialogView.findViewById(R.id.tv_color_hex);
        SeekBar sbRed = dialogView.findViewById(R.id.sb_red);
        SeekBar sbGreen = dialogView.findViewById(R.id.sb_green);
        SeekBar sbBlue = dialogView.findViewById(R.id.sb_blue);

        sbRed.setMax(255);
        sbGreen.setMax(255);
        sbBlue.setMax(255);

        final int[] rgb = {0, 0, 0};

        SeekBar.OnSeekBarChangeListener colorListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                rgb[0] = sbRed.getProgress();
                rgb[1] = sbGreen.getProgress();
                rgb[2] = sbBlue.getProgress();
                GradientDrawable drawable = new GradientDrawable();
                drawable.setShape(GradientDrawable.RECTANGLE);
                drawable.setCornerRadius(8);
                drawable.setColor(Color.rgb(rgb[0], rgb[1], rgb[2]));
                colorPreview.setBackground(drawable);
                tvHex.setText(String.format("#%02X%02X%02X", rgb[0], rgb[1], rgb[2]));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        };

        sbRed.setOnSeekBarChangeListener(colorListener);
        sbGreen.setOnSeekBarChangeListener(colorListener);
        sbBlue.setOnSeekBarChangeListener(colorListener);
        colorListener.onProgressChanged(sbRed, 255, false);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("LED Color")
                .setView(dialogView)
                .setPositiveButton("Apply", (d, w) -> {
                    int brightness = sbLedBrightness.getProgress();
                    bleSvc.sendLedCommand(0x01, rgb[0], rgb[1], rgb[2], brightness);
                    Toast.makeText(getContext(), "LED color applied", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ===== CALIBRATION WIZARD (CAF6) =====

    private void startCalibrationWizard() {
        CaffTrakBleService service = null;
        if (getActivity() instanceof MainActivity) {
            service = ((MainActivity) getActivity()).getBleService();
        }
        Boolean connected = service != null ? service.getConnectionState().getValue() : null;
        if (service == null || connected == null || !connected) {
            Toast.makeText(getContext(), "Connect to coaster first", Toast.LENGTH_SHORT).show();
            return;
        }

        final CaffTrakBleService bleService = service;

        // Step 1: Clear the coaster
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Calibration — Step 1 of 3")
                .setMessage("Remove everything from the coaster. It must be completely empty.")
                .setPositiveButton("Next", (d, w) -> {
                    bleService.sendTare();
                    bleService.sendEnterCalibration();
                    showCalibrationStep2(bleService);
                })
                .setNegativeButton("Cancel", null)
                .setCancelable(false)
                .show();
    }

    private void showCalibrationStep2(CaffTrakBleService bleService) {
        final TextInputEditText etWeight = new TextInputEditText(requireContext());
        etWeight.setHint("Weight in grams (e.g. 200)");
        etWeight.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etWeight.setTextColor(0xFFE8EAED);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        etWeight.setPadding(pad, pad, pad, pad);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Calibration — Step 2 of 3")
                .setMessage("Place a known weight on the coaster, then enter the weight below.")
                .setView(etWeight)
                .setPositiveButton("Calibrate", (d, w) -> {
                    String input = etWeight.getText().toString().trim();
                    float knownWeight;
                    try {
                        knownWeight = Float.parseFloat(input);
                    } catch (NumberFormatException e) {
                        Toast.makeText(getContext(), "Enter a valid weight", Toast.LENGTH_SHORT).show();
                        bleService.sendCancelCalibration();
                        return;
                    }

                    bleService.sendConfirmCalibration(knownWeight);
                    showCalibrationStep3(bleService, knownWeight);
                })
                .setNegativeButton("Cancel", (d, w) -> {
                    bleService.sendCancelCalibration();
                })
                .setCancelable(false)
                .show();
    }

    private void showCalibrationStep3(CaffTrakBleService bleService, float knownWeight) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!isAdded()) return;

            Float currentWeight = bleService.getLiveWeight().getValue();
            String reading = currentWeight != null
                    ? String.format(Locale.US, "%.1f g", currentWeight)
                    : "—";

            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Calibration Complete")
                    .setMessage("Current reading: " + reading
                            + "\nExpected: " + String.format(Locale.US, "%.1f g", knownWeight)
                            + "\n\nCalibration factor saved to coaster.")
                    .setPositiveButton("Done", null)
                    .show();
        }, 2000);
    }

}