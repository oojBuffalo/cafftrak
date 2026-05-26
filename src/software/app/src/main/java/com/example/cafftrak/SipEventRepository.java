package com.example.cafftrak;

// SipEventRepository.java
// Abstracts the Room DAO so fragments/services don't interact with the database directly.
// Handles background thread execution for inserts (Room forbids DB operations on main thread).

import android.content.Context;

import androidx.lifecycle.LiveData;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SipEventRepository {

    private SipEventDao sipEventDao; // reference to DAO so we can call database operations
    private ExecutorService executor; // Run operations on a background thread

    public SipEventRepository(Context context) {
        AppDatabase db = AppDatabase.getInstance(context); // One shared database instance
        sipEventDao = db.sipEventDao(); // Get the Data Access Object
        executor = Executors.newSingleThreadExecutor(); // Background thread dedicated to database work
    }

    // Methods that CaffTrakBleService and the fragments actually call
    // Fragment app --> Repo method --> DAO method --> Room DB

    // Insert a sip event on a background thread
    public void insert(SipEvent event) {
        executor.execute(() -> sipEventDao.insert(event));
    }

    // Delete all sip events on a background thread
    public void deleteAll() {
        executor.execute(() -> sipEventDao.deleteAll());
    }

    // Get events since a timestamp (LiveData auto-updates when new events are inserted)
    public LiveData<List<SipEvent>> getEventsSince(long startMs) {
        return sipEventDao.getEventsSince(startMs);
    }

    // Get all events
    public LiveData<List<SipEvent>> getAll() {
        return sipEventDao.getAll();
    }

    // Total caffeine since a timestamp (for Dashboard gauge)
    public LiveData<Float> getTotalCaffeineSince(long startMs) {
        return sipEventDao.getTotalCaffeineSince(startMs);
    }

    // Count of events since a timestamp
    public LiveData<Integer> getCountSince(long startMs) {
        return sipEventDao.getCountSince(startMs);
    }
}
