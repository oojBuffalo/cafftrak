package com.example.cafftrak;

// SipEvent.java
// Room Entity for persisting sip events from the coaster (CAF2 notifications).
// Sprint 1 requirement: "Add Room entities/DAO/repository for sip events."
// Sprint 1 acceptance: "At least 20 sip events are persisted and rendered in History after app restart."

// Defines the structure to see which pieces of info make up one sip event
// Table (entity) information (attributes)

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "sip_events") // Table instead the cafftrak_database
public class SipEvent {

    @PrimaryKey(autoGenerate = true)
    private int id; // Auto-generated, start with 0 and uses the next available number during insertion

    private int profileIndex;     // which drink profile was active (0-7)
    private String profileName;   // display name of the profile (e.g. "Coffee")
    private long timestamp;       // wall-clock time in ms (app assigns, ESP32 has no RTC)
    private float deltaGrams;     // weight decrease in grams (positive value from CAF2)
    private float caffeineMg;     // computed: deltaGrams × profile.caffeineMgPerMl

    public SipEvent(int profileIndex, String profileName, long timestamp, float deltaGrams, float caffeineMg) {
        this.profileIndex = profileIndex;
        this.profileName = profileName;
        this.timestamp = timestamp;
        this.deltaGrams = deltaGrams;
        this.caffeineMg = caffeineMg;
    }

    // ===== Getters and Setters (required by Room) =====

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getProfileIndex() { return profileIndex; }
    public void setProfileIndex(int profileIndex) { this.profileIndex = profileIndex; }

    public String getProfileName() { return profileName; }
    public void setProfileName(String profileName) { this.profileName = profileName; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public float getDeltaGrams() { return deltaGrams; }
    public void setDeltaGrams(float deltaGrams) { this.deltaGrams = deltaGrams; }

    public float getCaffeineMg() { return caffeineMg; }
    public void setCaffeineMg(float caffeineMg) { this.caffeineMg = caffeineMg; }
}
