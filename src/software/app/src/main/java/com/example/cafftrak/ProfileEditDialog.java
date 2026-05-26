//ProfileEditDialog — input. The popup form for collecting user input (name, caffeine, color),
// packages it into a Profile object, and passes it back to the fragment through the listener.
package com.example.cafftrak;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class ProfileEditDialog extends DialogFragment {

    // The profile being edited
    // Null for add mode and existing profile for edit mode
    private Profile existingProfile;

    // Callback to notify the fragment when user saves
    private OnProfileSavedListener listener;

    // Current color values from the sliders
    private int red = 0, green = 0, blue = 0;  // default black

    public interface OnProfileSavedListener {
        void onProfileSaved(Profile profile);
    }

    public void setOnProfileSavedListener(OnProfileSavedListener listener) {
        this.listener = listener;
    }

    // Factory method — pass null for add mode, or an existing profile for edit mode
    public static ProfileEditDialog newInstance(@Nullable Profile profile) {
        ProfileEditDialog dialog = new ProfileEditDialog();
        dialog.existingProfile = profile;
        return dialog;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View view = LayoutInflater.from(getContext())
                .inflate(R.layout.dialog_profile_edit, null);

        // Find all the views
        EditText etName = view.findViewById(R.id.et_profile_name);
        EditText etCaffeine = view.findViewById(R.id.et_caffeine);
        View viewColorPreview = view.findViewById(R.id.view_color_preview);
        TextView tvColorHex = view.findViewById(R.id.tv_color_hex);
        SeekBar sbRed = view.findViewById(R.id.sb_red);
        SeekBar sbGreen = view.findViewById(R.id.sb_green);
        SeekBar sbBlue = view.findViewById(R.id.sb_blue);

        // Set slider ranges (0–255)
        sbRed.setMax(255);
        sbGreen.setMax(255);
        sbBlue.setMax(255);

        // If editing, pre-fill fields with existing data
        //boolean isWater = false;
        if (existingProfile != null) {
            etName.setText(existingProfile.getName());
            etCaffeine.setText(String.valueOf(existingProfile.getCaffeineMgPerMl()));

            // Extract RGB from packed int
            int color = existingProfile.getColorRgb();
            red = (color >> 16) & 0xFF;
            green = (color >> 8) & 0xFF;
            blue = color & 0xFF;

            // Water profile — lock name and caffeine fields
            if (existingProfile.getName().equals("Water")) {
                //isWater = true;
                etName.setEnabled(false);
                etCaffeine.setEnabled(false);
            }
        }

        // Set initial slider positions
        sbRed.setProgress(red);
        sbGreen.setProgress(green);
        sbBlue.setProgress(blue);
        updateColorPreview(viewColorPreview, tvColorHex);

        // Listener that updates the color preview when any slider changes
        SeekBar.OnSeekBarChangeListener colorListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                red = sbRed.getProgress();
                green = sbGreen.getProgress();
                blue = sbBlue.getProgress();
                updateColorPreview(viewColorPreview, tvColorHex);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        };

        sbRed.setOnSeekBarChangeListener(colorListener);
        sbGreen.setOnSeekBarChangeListener(colorListener);
        sbBlue.setOnSeekBarChangeListener(colorListener);

        // Determine dialog title
        String title = existingProfile != null ? "Edit Profile" : "Add Profile";

        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setView(view)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    // Validate name
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(getContext(), "Name cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    // Parse caffeine value
                    float caffeine = 0f;
                    try {
                        caffeine = Float.parseFloat(etCaffeine.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        // Default to 0 if invalid
                    }

                    // Pack RGB into single int
                    int colorRgb = (red << 16) | (green << 8) | blue;

                    if (existingProfile != null) {
                        // Edit mode — update existing profile
                        existingProfile.setName(name);
                        existingProfile.setCaffeineMgPerMl(caffeine);
                        existingProfile.setColorRgb(colorRgb);
                        if (listener != null) listener.onProfileSaved(existingProfile);
                    } else {
                        // Add mode — create new profile
                        Profile newProfile = new Profile(name, caffeine, colorRgb);
                        if (listener != null) listener.onProfileSaved(newProfile);
                    }
                })
                .create();
    }

    // Updates the color preview square and hex text from current RGB values
    private void updateColorPreview(View preview, TextView hexText) {
        int color = Color.rgb(red, green, blue);
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(8);
        drawable.setColor(color);
        preview.setBackground(drawable);
        hexText.setText(String.format("#%02X%02X%02X", red, green, blue));
    }
}
