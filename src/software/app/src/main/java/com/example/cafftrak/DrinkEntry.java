package com.example.cafftrak;

// DrinkEntry.java
// Simple data class that holds info about a single logged drink.
// Used by Dashboard, History, and later Room database.

public class DrinkEntry {

    private long timestamp;      // When the drink was logged (milliseconds)
    private double caffeineMg;   // Caffeine amount in mg
    private String type;         // "Coffee", "Tea", "Soda", "Energy", "Custom"
    private String icon;         // "☕", "🍵", "🥤", "⚡", "🧋"

    public DrinkEntry(long timestamp, double caffeineMg, String type, String icon) {
        this.timestamp = timestamp;
        this.caffeineMg = caffeineMg;
        this.type = type;
        this.icon = icon;
    }

    // Getters
    public long getTimestamp() { return timestamp; }
    public double getCaffeineMg() { return caffeineMg; }
    public String getType() { return type; }
    public String getIcon() { return icon; }
}
