package com.example.cafftrak;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface ProfileDao {

    // Returns all profile, use for UI that monitors that update the drink profiles
    @Query("SELECT * FROM profiles ORDER BY id ASC")
    LiveData<List<Profile>> getAll();

    @Query("SELECT * FROM profiles ORDER BY id ASC")
    List<Profile> getAllSync();

    @Query("SELECT * FROM profiles WHERE id = :id")
    Profile getById(int id);

    @Insert
    long insert(Profile profile);

    @Update
    void update(Profile profile);

    @Delete
    void delete(Profile profile);

    @Query("SELECT COUNT(*) FROM profiles WHERE name = 'Water'")
    int countWaterSync();
}