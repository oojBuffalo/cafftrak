package com.example.cafftrak;

// SipEventDao.java
// Room DAO for sip_events table.
// Sprint 1 requirement: "Save incoming sip events durably. Drive History from repository query results."

// Define all database operations as Java methods with SQL annotations
// This is an interface rather than a class because we don't write the
// implementation ourselves — Room reads our @Insert and @Query annotations
// at compile time and generates a full implementation class (SipEventDao_Impl)
// that handles all the SQLite cursor management, parameter binding, and
// result mapping automatically.

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao // Contains database operations
public interface SipEventDao {

    // Insert a new sip event (called when CAF2 notification arrives)
    @Insert
    void insert(SipEvent event);

    // Delete the entire sip events
    @Query("DELETE FROM sip_events")
    void deleteAll();

    // Get all events since a timestamp, newest first (for History screen)
    @Query("SELECT * FROM sip_events WHERE timestamp >= :startMs ORDER BY timestamp DESC")
    LiveData<List<SipEvent>> getEventsSince(long startMs);

    // Get all events, newest first
    @Query("SELECT * FROM sip_events ORDER BY timestamp DESC")
    LiveData<List<SipEvent>> getAll();

    // Total caffeine consumed since a timestamp (for Dashboard gauge)
    @Query("SELECT SUM(caffeineMg) FROM sip_events WHERE timestamp >= :startMs")
    LiveData<Float> getTotalCaffeineSince(long startMs);

    // Total liquid consumed in grams since a timestamp
    @Query("SELECT SUM(deltaGrams) FROM sip_events WHERE timestamp >= :startMs")
    LiveData<Float> getTotalMlSince(long startMs);

    // Count of sip events since a timestamp
    @Query("SELECT COUNT(*) FROM sip_events WHERE timestamp >= :startMs")
    LiveData<Integer> getCountSince(long startMs);
}
