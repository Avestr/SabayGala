package com.example.sabaygala.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [
    TrailEntity::class, 
    TrailNodeEntity::class, 
    TrailEdgeEntity::class, 
    SmsQueueEntity::class,
    PostEntity::class,
    BuddyEntity::class,
    GearShopEntity::class,
    TrailRawPointEntity::class
], version = 19, exportSchema = false)
abstract class TrailDatabase : RoomDatabase() {
    abstract fun trailDao(): TrailDao

    companion object {
        @Volatile
        private var INSTANCE: TrailDatabase? = null

        fun getDatabase(context: Context): TrailDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    TrailDatabase::class.java,
                    "trail_database"
                )
                .fallbackToDestructiveMigration(true)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
