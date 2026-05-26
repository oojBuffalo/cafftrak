package com.example.cafftrak;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface ContainerDao {

    // Get all containers, ordered by id — returns LiveData for UI observation
    @Query("SELECT * FROM containers ORDER BY id ASC")
    LiveData<List<Container>> getAll();

    // Get all containers synchronously — for background thread use (BLE sync)
    @Query("SELECT * FROM containers ORDER BY id ASC")
    List<Container> getAllSync();

    // Get a single container by id
    @Query("SELECT * FROM containers WHERE id = :id")
    Container getById(int id);

    @Insert
    long insert(Container container);

    @Update
    void update(Container container);

    @Delete
    void delete(Container container);

    // --- Cross-ref operations ---

    // Insert a container-profile association
    @Insert
    void insertCrossRef(ContainerProfileCrossRef crossRef);

    // Remove a specific container-profile association
    @Query("DELETE FROM container_profile_cross_ref WHERE containerId = :containerId AND profileId = :profileId")
    void deleteCrossRef(int containerId, int profileId);

    // Remove all associations for a container (used before re-inserting updated list)
    @Query("DELETE FROM container_profile_cross_ref WHERE containerId = :containerId")
    void deleteAllCrossRefsForContainer(int containerId);

    // Get all profile IDs associated with a container
    @Query("SELECT profileId FROM container_profile_cross_ref WHERE containerId = :containerId")
    List<Integer> getProfileIdsForContainer(int containerId);

    // Get all profiles associated with a container (joins through cross-ref)
    @Query("SELECT p.* FROM profiles p " +
            "INNER JOIN container_profile_cross_ref cr ON p.id = cr.profileId " +
            "WHERE cr.containerId = :containerId ORDER BY p.id ASC")
    List<Profile> getProfilesForContainer(int containerId);

    // Get all cross-refs — used by syncToCoaster to build the CAF8 payload
    @Query("SELECT * FROM container_profile_cross_ref")
    List<ContainerProfileCrossRef> getAllCrossRefs();
}
