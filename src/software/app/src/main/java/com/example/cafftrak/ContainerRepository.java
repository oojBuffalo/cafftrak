package com.example.cafftrak;

import android.app.Application;

import androidx.lifecycle.LiveData;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Wraps ContainerDao with background threading and sync triggers.
// Same pattern as ProfileRepository — all mutations run on a single-thread executor,
// and every change triggers a CAF8 sync to push the updated profile list to the coaster.
public class ContainerRepository {

    private final ContainerDao containerDao;
    private final ExecutorService executor;
    private final LiveData<List<Container>> allContainers;

    public ContainerRepository(Application app) {
        AppDatabase db = AppDatabase.getInstance(app);
        containerDao = db.containerDao();
        executor = Executors.newSingleThreadExecutor();
        allContainers = containerDao.getAll();
    }

    // Returns LiveData list of all containers — UI observes this for automatic updates
    public LiveData<List<Container>> getAllContainers() {
        return allContainers;
    }

    // Insert a new container, then sync profiles to coaster
    public void insert(Container container, List<Integer> profileIds) {
        executor.execute(() -> {
            long id = containerDao.insert(container);
            // Insert all cross-refs for the selected profiles
            for (int profileId : profileIds) {
                containerDao.insertCrossRef(
                        new ContainerProfileCrossRef((int) id, profileId));
            }
            triggerProfileSync();
        });
    }

    // Update an existing container and its profile associations, then sync
    public void update(Container container, List<Integer> profileIds) {
        executor.execute(() -> {
            containerDao.update(container);
            // Clear old associations and re-insert the updated list
            containerDao.deleteAllCrossRefsForContainer(container.getId());
            for (int profileId : profileIds) {
                containerDao.insertCrossRef(
                        new ContainerProfileCrossRef(container.getId(), profileId));
            }
            triggerProfileSync();
        });
    }

    // Delete a container (CASCADE removes its cross-refs automatically), then sync
    public void delete(Container container) {
        executor.execute(() -> {
            containerDao.delete(container);
            triggerProfileSync();
        });
    }

    // Get profile IDs for a container — runs on background thread, returns via callback
    public void getProfileIdsForContainer(int containerId, OnProfileIdsLoadedListener callback) {
        executor.execute(() -> {
            List<Integer> ids = containerDao.getProfileIdsForContainer(containerId);
            callback.onLoaded(ids);
        });
    }

    // Callback interface for async profile ID loading
    public interface OnProfileIdsLoadedListener {
        void onLoaded(List<Integer> profileIds);
    }

    // Trigger the ProfileRepository to re-sync all profiles to the coaster via CAF8.
    // Container changes affect which UIDs get stamped on profiles in the JSON payload,
    // so any container add/edit/delete needs to trigger a full profile sync.
    private void triggerProfileSync() {
        ProfileRepository.syncNow();
    }
}
