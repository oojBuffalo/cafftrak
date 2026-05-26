package com.example.cafftrak;

import android.app.Application;

import androidx.lifecycle.LiveData;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class ProfileRepository {

    private final ProfileDao profileDao;
    private final ContainerDao containerDao;
    private final ExecutorService executor;
    private final LiveData<List<Profile>> allProfiles;

    // Static reference to BleManager for CAF8 sync
    private static CaffTrakBleManager bleManager;
    private static ProfileDao staticDao;
    private static ExecutorService staticExecutor;
    private static ContainerDao staticContainerDao;


    public static void setBleManager(CaffTrakBleManager manager) {
        bleManager = manager;
    }

    // Initialize repository: grab database instance, set up background thread,
    // and start observing the profiles table via LiveData
    public ProfileRepository(Application app) {
        AppDatabase db = AppDatabase.getInstance(app);
        profileDao = db.profileDao();
        containerDao = db.containerDao();
        executor = Executors.newSingleThreadExecutor();
        allProfiles = profileDao.getAll();

        // Add Water profile if the table is empty
        addDefaultProfile();

        staticDao = profileDao;
        staticExecutor = executor;
        staticContainerDao = containerDao;
    }
    private void addDefaultProfile() {
        executor.execute(() -> {
            int count = profileDao.countWaterSync();
            if (count == 0) {
                Profile water = new Profile("Water", 0.0f, 30719);
                profileDao.insert(water);
            }
        });
    }

    // Returns LiveData list of all profiles — UI observes this for automatic updates
    public LiveData<List<Profile>> getAllProfiles() {
        return allProfiles;
    }

    // Insert a new profile into the database, then sync full list to ESP32 via BLE
    public void insert(Profile profile) {
        executor.execute(() -> {
            profileDao.insert(profile);
            syncToCoaster();
        });
    }

    // Update an existing profile in the database, then sync full list to ESP32 via BLE
    public void update(Profile profile) {
        executor.execute(() -> {
            profileDao.update(profile);
            syncToCoaster();
        });
    }

    // Delete a profile from the database, then sync full list to ESP32 via BLE
    public void delete(Profile profile) {
        executor.execute(() -> {
            profileDao.delete(profile);
            syncToCoaster();
            // Reset active profile to Water (index 0) referencing BLE_INTERFACE spec
            if (bleManager != null) {
                bleManager.writeActiveProfile(0);
            }
        });
    }

    // Sync all profiles to the ESP32 coaster over BLE characteristic CAF8
    // Runs on background thread — uses getAllSync() to grab plain list (not LiveData)
    // Format: [{"n":"Water","c":0.0,"r":30719,"u":"","l":0}, ...]
    // Serialize all profiles to compact JSON and write to CAF8
    public void syncToCoaster() {
        buildAndSync(profileDao, containerDao);
    }

    // Called by ContainerRepository when container changes affect the CAF8 payload.
    // Static so it can be called without a ProfileRepository instance.
    public static void syncNow() {
        if (staticDao != null && staticContainerDao != null && staticExecutor != null) {
            staticExecutor.execute(() -> {
                buildAndSync(staticDao, staticContainerDao);
            });
        }
    }

    // ===== SYNC-ORDERED PROFILE LIST =====
    //
    // Builds the profile list in the EXACT same order as the CAF8 JSON array
    // sent to the ESP32. This is the authoritative index mapping — when the
    // firmware sends profileIndex=N in a CAF2 sip event, index N in this list
    // is the correct profile.
    //
    // Order: container-linked profiles first (one entry per container association,
    // so a profile linked to 2 containers appears twice), then unlinked profiles.
    //
    // MUST be called on a background thread (Room sync queries).
    // Used by: onSipEvent() for caffeine attribution, DashboardFragment for name lookup.

    public static List<Profile> buildSyncOrderedList(ProfileDao pDao, ContainerDao cDao) {
        List<Profile> profiles = pDao.getAllSync();
        List<Container> containers = cDao.getAllSync();
        List<ContainerProfileCrossRef> crossRefs = cDao.getAllCrossRefs();

        List<Profile> ordered = new ArrayList<>();
        List<Integer> linkedProfileIds = new ArrayList<>();

        // First: emit container-linked profiles (same iteration as buildAndSync)
        for (Container c : containers) {
            for (ContainerProfileCrossRef ref : crossRefs) {
                if (ref.getContainerId() == c.getId()) {
                    for (Profile p : profiles) {
                        if (p.getId() == ref.getProfileId()) {
                            ordered.add(p);
                            if (!linkedProfileIds.contains(p.getId())) {
                                linkedProfileIds.add(p.getId());
                            }
                            break;
                        }
                    }
                }
            }
        }

        // Second: emit unlinked profiles
        for (Profile p : profiles) {
            if (!linkedProfileIds.contains(p.getId())) {
                ordered.add(p);
            }
        }

        return ordered;
    }

    // Static convenience method — uses the cached static DAO references.
    // Safe to call from any background thread (e.g. sipExecutor in CaffTrakBleService).
    public static List<Profile> getSyncOrderedList() {
        if (staticDao != null && staticContainerDao != null) {
            return buildSyncOrderedList(staticDao, staticContainerDao);
        }
        // Fallback: if static refs aren't set yet, return empty list
        return new ArrayList<>();
    }

    // Build the CAF8 JSON payload and write to the coaster.
    // Outer loop: each container emits its associated profiles with that container's UID.
    // Then emit any profiles not linked to any container with u:"", l:0.
    private static void buildAndSync(ProfileDao pDao, ContainerDao cDao) {
        List<Profile> profiles = pDao.getAllSync();
        List<Container> containers = cDao.getAllSync();
        List<ContainerProfileCrossRef> crossRefs = cDao.getAllCrossRefs();

        List<Map<String, Object>> jsonList = new ArrayList<>();
        List<Integer> linkedProfileIds = new ArrayList<>();

        // For each container, emit its profiles with that container's UID
        for (Container c : containers) {
            String uid = (c.getNfcUid() != null) ? c.getNfcUid() : "";
            int uidLen = c.getNfcUidLength();

            for (ContainerProfileCrossRef ref : crossRefs) {
                if (ref.getContainerId() == c.getId()) {
                    // Find the profile object that matches this cross-ref
                    for (Profile p : profiles) {
                        if (p.getId() == ref.getProfileId()) {
                            jsonList.add(buildProfileMap(p, uid, uidLen));
                            if (!linkedProfileIds.contains(p.getId())) {
                                linkedProfileIds.add(p.getId());
                            }
                            break;
                        }
                    }
                }
            }
        }

        // Emit any profiles not linked to any container
        for (Profile p : profiles) {
            if (!linkedProfileIds.contains(p.getId())) {
                jsonList.add(buildProfileMap(p, "", 0));
            }
        }

        String json = new Gson().toJson(jsonList); // Convert to compact JSON string
        byte[] jsonBytes = json.getBytes(); // Convert to bytes

        // Write to CAF8 if BLE is connected
        if (bleManager != null) {
            bleManager.writeProfileSync(jsonBytes);
        }
    }

    // Helper — build one profile entry for the CAF8 JSON array
    private static Map<String, Object> buildProfileMap(Profile p, String uid, int uidLen) {
        Map<String, Object> map = new HashMap<>();
        map.put("n", p.getName()); // Profile Name
        map.put("c", p.getCaffeineMgPerMl()); // Caffeine per ml
        map.put("r", p.getColorRgb()); // RGB hex color
        map.put("u", uid); // NFC UID
        map.put("l", uidLen); // UID byte length
        return map;
    }
}
