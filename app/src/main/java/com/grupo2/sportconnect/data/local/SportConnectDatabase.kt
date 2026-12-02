package com.grupo2.sportconnect.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CourtEntity::class,
        CourtSlotEntity::class,
        ReservationEntity::class,
        AccountEntity::class,
        RecoveryRequestEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SportConnectDatabase : RoomDatabase() {
    abstract fun sportConnectDao(): SportConnectDao

    companion object {
        @Volatile
        private var instance: SportConnectDatabase? = null

        fun getInstance(context: Context): SportConnectDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SportConnectDatabase::class.java,
                    "sportconnect-local.db"
                ).build().also { instance = it }
            }
    }
}
