package com.example.cafftrak;

// AppDatabase.java
// Room database for durable persistence.
// Sprint 1 requirement: "Introduce initial persistence layer."
// Sprint 1 acceptance: "History survives process restart."

// 1. Declare the database
// 2. Exposing the Data Access Object (DAO)
// 3. Guaranteeing one instance where the entire app shares one DB connection

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.annotation.NonNull;


// Declare database with entity SipEvent (edit as needed)
@Database(entities = {SipEvent.class, Profile.class, Container.class, ContainerProfileCrossRef.class}, version = 4, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    public abstract SipEventDao sipEventDao();
    public abstract ProfileDao profileDao();
    public abstract ContainerDao containerDao();


    // Singleton pattern — one database instance for the entire app
    private static volatile AppDatabase INSTANCE;

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    "cafftrak_database"
                            )
                            .fallbackToDestructiveMigration()
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
