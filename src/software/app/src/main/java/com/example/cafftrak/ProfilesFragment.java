// ProfilesFragment — control. Sets up the screen, subscribes to the database via LiveData,
// decides what happens on add/edit/delete, and talks to the repository.
package com.example.cafftrak;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

public class ProfilesFragment extends Fragment implements ProfileAdapter.OnProfileActionListener {

    private RecyclerView rvProfiles; // RecycleView for profile list
    private ProfileAdapter adapter; // Adapter for RecyclerView (Drink Profile Log)
    private ProfileRepository repository; // Repository for database operations

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profiles, container, false);
    }

    // Set up Recyclerview with adapter, create repository, and update profile using button
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Set up RecyclerView with adapter
        rvProfiles = view.findViewById(R.id.rv_profiles);
        rvProfiles.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new ProfileAdapter(this);  // 'this' = fragment implements the listener
        rvProfiles.setAdapter(adapter);

        // Create repository and observe profile list
        repository = new ProfileRepository(requireActivity().getApplication());
        repository.getAllProfiles().observe(getViewLifecycleOwner(), profiles -> {
            // LiveData fires whenever profiles table changes — update the list
            adapter.updateProfiles(profiles);
        });

        // FAB — open add dialog
        FloatingActionButton fab = view.findViewById(R.id.fab_add_profile);
        fab.setOnClickListener(v -> {
            ProfileEditDialog dialog = ProfileEditDialog.newInstance(null);
            dialog.setOnProfileSavedListener(profile -> {
                // null id means new profile — insert it
                repository.insert(profile);
            });
            dialog.show(getParentFragmentManager(), "add_profile");
        });
    }

    // Called by adapter when user taps the edit button on a profile row
    // Real updating is in ProfileEditDialog.java
    @Override
    public void onEditProfile(Profile profile) {
        ProfileEditDialog dialog = ProfileEditDialog.newInstance(profile); // Prefill current profile
        dialog.setOnProfileSavedListener(updatedProfile -> {
            // Keep the same id so Room updates instead of inserting
            // Callback func that updates the database once the save button is clicked
            repository.update(updatedProfile);
        });
        dialog.show(getParentFragmentManager(), "edit_profile");
    }

    // Called by adapter when user taps the delete button on a profile row
    @Override
    public void onDeleteProfile(Profile profile) {
        // Confirmation dialog before deleting
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Delete " + profile.getName() + "?")
                .setMessage("This will remove the profile and its LED color from the coaster.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    repository.delete(profile);
                })
                .show();
    }
}
