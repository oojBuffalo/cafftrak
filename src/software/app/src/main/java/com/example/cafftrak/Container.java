package com.example.cafftrak;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

// Room entity representing a physical container (mug, bottle, tumbler).
// Each container has an NFC tag UID bound to it.
// A container can be associated with multiple drink profiles via ContainerProfileCrossRef.
@Entity(tableName = "containers")
public class Container {

    @PrimaryKey(autoGenerate = true)
    private int id;

    @NonNull
    private String name;            // e.g. "Travel Mug", "Desk Mug"

    @Nullable
    private String nfcUid;          // hex string like "A3F2018B", null = unbound

    private int nfcUidLength;       // UID byte length (0, 4, 7, or 10)

    // Constructor — Room uses this when reading rows back from the DB
    public Container(@NonNull String name, @Nullable String nfcUid, int nfcUidLength) {
        this.name = name;
        this.nfcUid = nfcUid;
        this.nfcUidLength = nfcUidLength;
    }

    // Getters
    public int getId() { return id; }
    @NonNull public String getName() { return name; }
    @Nullable public String getNfcUid() { return nfcUid; }
    public int getNfcUidLength() { return nfcUidLength; }

    // Setters
    public void setId(int id) { this.id = id; }
    public void setName(@NonNull String name) { this.name = name; }  // Container name
    public void setNfcUid(@Nullable String nfcUid) { this.nfcUid = nfcUid; } // Container NFC tag binding
    public void setNfcUidLength(int nfcUidLength) { this.nfcUidLength = nfcUidLength; }  // UID byte length
}
