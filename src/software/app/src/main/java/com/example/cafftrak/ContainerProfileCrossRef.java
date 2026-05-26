package com.example.cafftrak;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

// Join table for the many-to-many relationship between containers and profiles.
// One container can have multiple profiles, and one profile can belong to multiple containers.
// Foreign keys ensure referential integrity — deleting a container or profile
// automatically removes the corresponding cross-ref rows (CASCADE).
@Entity(tableName = "container_profile_cross_ref",
        primaryKeys = {"containerId", "profileId"},
        foreignKeys = {
                @ForeignKey(entity = Container.class,
                        parentColumns = "id",
                        childColumns = "containerId",
                        onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = Profile.class,
                        parentColumns = "id",
                        childColumns = "profileId",
                        onDelete = ForeignKey.CASCADE)
        },
        indices = {
                @Index("containerId"),
                @Index("profileId")
        })
public class ContainerProfileCrossRef {

    private int containerId;
    private int profileId;

    public ContainerProfileCrossRef(int containerId, int profileId) {
        this.containerId = containerId;
        this.profileId = profileId;
    }

    // Getters
    public int getContainerId() { return containerId; }
    public int getProfileId() { return profileId; }

    // Setters
    public void setContainerId(int containerId) { this.containerId = containerId; }
    public void setProfileId(int profileId) { this.profileId = profileId; }
}
