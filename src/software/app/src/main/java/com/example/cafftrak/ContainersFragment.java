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

// Main containers screen — RecyclerView list of containers with FAB to add new ones.
// Same pattern as ProfilesFragment: observe LiveData, wire adapter, handle callbacks.
public class ContainersFragment extends Fragment implements ContainerAdapter.OnContainerActionListener {

    private RecyclerView rvContainers;
    private ContainerAdapter adapter;
    private ContainerRepository repository;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_containers, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Set up RecyclerView with adapter
        rvContainers = view.findViewById(R.id.rv_containers);
        rvContainers.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new ContainerAdapter(this);  // 'this' = fragment implements the listener
        rvContainers.setAdapter(adapter);

        // Create repository and observe container list
        repository = new ContainerRepository(requireActivity().getApplication());
        repository.getAllContainers().observe(getViewLifecycleOwner(), containers -> {
            // LiveData fires whenever containers table changes — update the list
            adapter.updateContainers(containers);
        });

        // FAB — open add dialog
        FloatingActionButton fab = view.findViewById(R.id.fab_add_container);
        fab.setOnClickListener(v -> {
            ContainerEditDialog dialog = ContainerEditDialog.newInstance(null);
            dialog.setOnContainerSavedListener((savedContainer, profileIds) -> {
                // null id means new container — insert it with its profile associations
                repository.insert(savedContainer, profileIds);
            });
            dialog.show(getParentFragmentManager(), "add_container");
        });
    }

    // Called by adapter when user taps the edit button on a container row
    @Override
    public void onEditContainer(Container container) {
        ContainerEditDialog dialog = ContainerEditDialog.newInstance(container);
        dialog.setOnContainerSavedListener((updatedContainer, profileIds) -> {
            // Keep the same id so Room updates instead of inserting
            repository.update(updatedContainer, profileIds);
        });
        dialog.show(getParentFragmentManager(), "edit_container");
    }

    // Called by adapter when user taps the delete button on a container row
    @Override
    public void onDeleteContainer(Container container) {
        // Confirmation dialog before deleting
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Delete " + container.getName() + "?")
                .setMessage("This will remove the container and unbind its NFC tag.")
                .setPositiveButton("Delete", (dialog, which) -> {
                    repository.delete(container);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
