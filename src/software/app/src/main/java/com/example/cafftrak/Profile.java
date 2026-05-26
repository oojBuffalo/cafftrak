package com.example.cafftrak;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "profiles")
public class Profile {

    @PrimaryKey(autoGenerate = true)
    private int id;

    @NonNull
    private String name;

    private float caffeineMgPerMl;  // 0.0 for water

    private int colorRgb;           // packed 0x00RRGGBB

    // Constructor — Room uses this when reading rows back from the DB
    public Profile(@NonNull String name, float caffeineMgPerMl, int colorRgb) {
        this.name = name;
        this.caffeineMgPerMl = caffeineMgPerMl;
        this.colorRgb = colorRgb;
    }

    // Getters
    public int getId() { return id; }
    @NonNull public String getName() { return name; }
    public float getCaffeineMgPerMl() { return caffeineMgPerMl; }
    public int getColorRgb() { return colorRgb; }
    //@Nullable public String getNfcUid() { return nfcUid; }

    // Setters
    public void setId(int id) { this.id = id; }
    public void setName(@NonNull String name) { this.name = name; }
    public void setCaffeineMgPerMl(float caffeineMgPerMl) { this.caffeineMgPerMl = caffeineMgPerMl; }
    public void setColorRgb(int colorRgb) { this.colorRgb = colorRgb; }
}