package com.grupo2.sportconnect.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CourtEntity::class,
        CourtSlotEntity::class,
        ReservationEntity::class,
        AccountEntity::class,
        AccountSportEntity::class,
        RecoveryRequestEntity::class
    ],
    version = 2,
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
                ).addMigrations(MIGRATION_1_2)
                    .build().also { instance = it }
            }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN firstName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE accounts ADD COLUMN lastName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE accounts ADD COLUMN phone TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE accounts ADD COLUMN district TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE accounts ADD COLUMN role TEXT NOT NULL DEFAULT 'ATHLETE'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS account_sports (
                        email TEXT NOT NULL,
                        sport TEXT NOT NULL,
                        level TEXT NOT NULL,
                        PRIMARY KEY(email, sport),
                        FOREIGN KEY(email) REFERENCES accounts(email)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_account_sports_email ON account_sports(email)"
                )
            }
        }
    }
}
