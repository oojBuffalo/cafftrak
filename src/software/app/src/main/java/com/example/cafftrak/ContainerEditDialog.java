package com.example.cafftrak;

import android.app.Dialog;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

// Dialog for adding or editing a container.
// Shows: name field, NFC bind button with status, and a checkbox list of drink profiles.
// Same add/edit mode pattern as ProfileEditDialog — pass null for add, existing container for edit.
public class ContainerEditDialog extends DialogFragment {

    private Container existingContainer;
    private OnContainerSavedListener listener;
    private String scannedNfcUid = null;      // UID scanned during this dialog session
    private int scannedNfcUidLength = 0;
    private CountDownTimer nfcTimeout;
    private boolean isWaitingForNfc = false;

    // Callback interface — fragment receives the saved container and its profile associations
    public interface OnContainerSavedListener {
        void onSaved(Container container, List<Integer> profileIds);
    }

    public void setOnContainerSavedListener(OnContainerSavedListener listener) {
        this.listener = listener;
    }

    // Factory method — pass null for add mode, or an existing container for edit mode
    public static ContainerEditDialog newInstance(@Nullable Container container) {
        ContainerEditDialog dialog = new ContainerEditDialog();
        dialog.existingContainer = container;
        return dialog;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View view = LayoutInflater.from(getContext())
                .inflate(R.layout.dialog_container_edit, null);

        // Find all the views
        EditText etName = view.findViewById(R.id.et_container_name);
        Button btnBindNfc = view.findViewById(R.id.btn_bind_nfc);
        TextView tvNfcStatus = view.findViewById(R.id.tv_nfc_status);
        LinearLayout llProfileCheckboxes = view.findViewById(R.id.ll_profile_checkboxes);

        // If editing, pre-fill fields with existing data
        if (existingContainer != null) {
            etName.setText(existingContainer.getName());

            // Show current NFC bind status
            if (existingContainer.getNfcUid() != null && !existingContainer.getNfcUid().isEmpty()) {
                scannedNfcUid = existingContainer.getNfcUid();
                scannedNfcUidLength = existingContainer.getNfcUidLength();
                tvNfcStatus.setText("Bound: " + formatUid(scannedNfcUid));
            } else {
                tvNfcStatus.setText("Not bound");
            }
        } else {
            tvNfcStatus.setText("Not bound");
        }

        // Load all profiles and create checkboxes for each one
        ProfileRepository profileRepo = new ProfileRepository(requireActivity().getApplication());
        profileRepo.getAllProfiles().observe(this, profiles -> {
            llProfileCheckboxes.removeAllViews();

            // If editing, load the currently associated profile IDs
            if (existingContainer != null) {
                ContainerRepository containerRepo = new ContainerRepository(requireActivity().getApplication());
                containerRepo.getProfileIdsForContainer(existingContainer.getId(), associatedIds -> {
                    // Must update UI on main thread
                    requireActivity().runOnUiThread(() -> {
                        buildCheckboxes(llProfileCheckboxes, profiles, associatedIds);
                    });
                });
            } else {
                buildCheckboxes(llProfileCheckboxes, profiles, new ArrayList<>());
            }
        });

        // NFC bind button — listen for CAF3 notification
        btnBindNfc.setOnClickListener(v -> {
            if (isWaitingForNfc) {
                // Cancel the current scan
                cancelNfcScan(btnBindNfc, tvNfcStatus);
                return;
            }

            isWaitingForNfc = true;
            btnBindNfc.setText("Cancel Scan");
            tvNfcStatus.setText("Place tag on coaster...");

            // Register a one-shot listener for the next CAF3 NFC notification
            CaffTrakBleService service = CaffTrakBleService.getInstance();
            if (service != null) {
                service.setNfcScanListener(uid -> {
                    // CAF3 notification arrived — update UI on main thread
                    requireActivity().runOnUiThread(() -> {
                        scannedNfcUid = uid.replace(":", "");
                        scannedNfcUidLength = scannedNfcUid.length() / 2;
                        tvNfcStatus.setText("Bound: " + formatUid(uid));
                        btnBindNfc.setText("Bind NFC Tag");
                        isWaitingForNfc = false;
                        if (nfcTimeout != null) nfcTimeout.cancel();
                    });
                });
            } else {
                tvNfcStatus.setText("Not connected to coaster");
                btnBindNfc.setText("Bind NFC Tag");
                isWaitingForNfc = false;
                return;
            }

            // 30-second timeout
            nfcTimeout = new CountDownTimer(30000, 1000) {
                @Override
                public void onTick(long millisUntilFinished) {
                    if (isAdded()) {
                        tvNfcStatus.setText("Place tag on coaster... ("
                                + (millisUntilFinished / 1000) + "s)");
                    }
                }

                @Override
                public void onFinish() {
                    if (isAdded()) {
                        cancelNfcScan(btnBindNfc, tvNfcStatus);
                        tvNfcStatus.setText("Scan timed out");
                    }
                }
            }.start();
        });

        // Build the dialog with Save and Cancel buttons
        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(existingContainer != null ? "Edit Container" : "Add Container")
                .setView(view)
                .setPositiveButton("Save", (dialog, which) -> {
                    // Read the name field
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(getContext(), "Name cannot be empty",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }

                    // Collect selected profile IDs from checkboxes
                    List<Integer> selectedProfileIds = new ArrayList<>();
                    for (int i = 0; i < llProfileCheckboxes.getChildCount(); i++) {
                        CheckBox cb = (CheckBox) llProfileCheckboxes.getChildAt(i);
                        if (cb.isChecked()) {
                            selectedProfileIds.add((Integer) cb.getTag());
                        }
                    }

                    // Build or update the container object
                    if (existingContainer != null) {
                        existingContainer.setName(name);
                        existingContainer.setNfcUid(scannedNfcUid);
                        existingContainer.setNfcUidLength(scannedNfcUidLength);
                        if (listener != null) listener.onSaved(existingContainer, selectedProfileIds);
                    } else {
                        Container newContainer = new Container(name, scannedNfcUid, scannedNfcUidLength);
                        if (listener != null) listener.onSaved(newContainer, selectedProfileIds);
                    }

                    // Clean up NFC scan if still active
                    if (nfcTimeout != null) nfcTimeout.cancel();
                    CaffTrakBleService service = CaffTrakBleService.getInstance();
                    if (service != null) service.setNfcScanListener(null);
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    // Clean up NFC scan if still active
                    if (nfcTimeout != null) nfcTimeout.cancel();
                    CaffTrakBleService service = CaffTrakBleService.getInstance();
                    if (service != null) service.setNfcScanListener(null);
                })
                .create();
    }

    // Build checkboxes for each profile, pre-checking any that are already associated
    private void buildCheckboxes(LinearLayout container, List<Profile> profiles,
                                 List<Integer> associatedIds) {
        container.removeAllViews();
        for (Profile profile : profiles) {
            CheckBox cb = new CheckBox(getContext());
            cb.setText(profile.getName() + " (" + profile.getCaffeineMgPerMl() + " mg/mL)");
            cb.setTag(profile.getId());  // store profile ID for retrieval on save
            cb.setChecked(associatedIds.contains(profile.getId()));
            container.addView(cb);
        }
    }

    // Cancel an active NFC scan
    private void cancelNfcScan(Button btnBindNfc, TextView tvNfcStatus) {
        isWaitingForNfc = false;
        btnBindNfc.setText("Bind NFC Tag");
        if (scannedNfcUid != null && !scannedNfcUid.isEmpty()) {
            tvNfcStatus.setText("Bound: " + formatUid(scannedNfcUid));
        } else {
            tvNfcStatus.setText("Not bound");
        }
        if (nfcTimeout != null) nfcTimeout.cancel();
        CaffTrakBleService service = CaffTrakBleService.getInstance();
        if (service != null) service.setNfcScanListener(null);
    }

    // Format a hex UID string with colons for display: "A3F2018B" → "A3:F2:01:8B"
    private String formatUid(String uid) {
        if (uid == null || uid.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < uid.length(); i += 2) {
            if (i > 0) sb.append(":");
            sb.append(uid.substring(i, Math.min(i + 2, uid.length())));
        }
        return sb.toString();
    }
}
