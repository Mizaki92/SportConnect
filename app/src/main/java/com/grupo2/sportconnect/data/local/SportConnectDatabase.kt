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
        SpaceBlockEntity::class,
        ReservationEntity::class,
        WorkshopEntity::class,
        WorkshopSessionEntity::class,
        AttendanceRecordEntity::class,
        AttendanceAuditEntity::class,
        CommunityGameEntity::class,
        CommunityGameParticipantEntity::class,
        AccountEntity::class,
        AccountSportEntity::class,
        RecoveryRequestEntity::class
    ],
    version = 7,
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
                ).addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7
                )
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

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reservations ADD COLUMN ownerEmail TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE reservations ADD COLUMN receiptUri TEXT")
                db.execSQL("ALTER TABLE reservations ADD COLUMN createdAtEpochMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reservations ADD COLUMN receiptDeadlineEpochMillis INTEGER")
                db.execSQL("ALTER TABLE reservations ADD COLUMN reviewDeadlineEpochMillis INTEGER")
                db.execSQL("ALTER TABLE reservations ADD COLUMN reviewReason TEXT")
                db.execSQL("ALTER TABLE reservations ADD COLUMN passToken TEXT")
                db.execSQL("ALTER TABLE reservations ADD COLUMN cancellationLate INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reservations_ownerEmail_date ON reservations(ownerEmail, date)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_reservations_passToken ON reservations(passToken)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reservations ADD COLUMN activityType TEXT NOT NULL DEFAULT 'COURT'")
                db.execSQL("ALTER TABLE reservations ADD COLUMN activityName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE reservations ADD COLUMN workshopSessionId INTEGER")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_reservations_workshopSessionId ON reservations(workshopSessionId)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS workshops (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        sport TEXT NOT NULL,
                        description TEXT NOT NULL,
                        level TEXT NOT NULL,
                        requirements TEXT NOT NULL,
                        instructor TEXT NOT NULL,
                        pricePEN INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS workshop_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        workshopId INTEGER NOT NULL,
                        courtName TEXT NOT NULL,
                        date TEXT NOT NULL,
                        startMinutes INTEGER NOT NULL,
                        endMinutes INTEGER NOT NULL,
                        capacity INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        FOREIGN KEY(workshopId) REFERENCES workshops(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(courtName) REFERENCES courts(name)
                            ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_workshop_sessions_workshopId ON workshop_sessions(workshopId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_workshop_sessions_courtName_date_startMinutes_endMinutes ON workshop_sessions(courtName, date, startMinutes, endMinutes)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_workshop_sessions_status ON workshop_sessions(status)"
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS community_games (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        reservationId INTEGER NOT NULL,
                        organizerEmail TEXT NOT NULL,
                        level TEXT NOT NULL,
                        description TEXT NOT NULL,
                        confirmedFriends INTEGER NOT NULL,
                        openSlots INTEGER NOT NULL,
                        contributionPEN INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL,
                        FOREIGN KEY(reservationId) REFERENCES reservations(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_community_games_reservationId ON community_games(reservationId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_community_games_status ON community_games(status)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_community_games_organizerEmail ON community_games(organizerEmail)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS community_game_participants (
                        gameId INTEGER NOT NULL,
                        email TEXT NOT NULL,
                        status TEXT NOT NULL,
                        joinedAtEpochMillis INTEGER NOT NULL,
                        PRIMARY KEY(gameId, email),
                        FOREIGN KEY(gameId) REFERENCES community_games(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(email) REFERENCES accounts(email)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_community_game_participants_email ON community_game_participants(email)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_community_game_participants_gameId_status ON community_game_participants(gameId, status)"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reservations ADD COLUMN cancellationReason TEXT")
                db.execSQL("ALTER TABLE reservations ADD COLUMN cancelledByEmail TEXT")
                db.execSQL("ALTER TABLE reservations ADD COLUMN cancelledAtEpochMillis INTEGER")
                db.execSQL("ALTER TABLE workshop_sessions ADD COLUMN cancellationReason TEXT")
                db.execSQL("ALTER TABLE workshop_sessions ADD COLUMN cancelledByEmail TEXT")
                db.execSQL("ALTER TABLE workshop_sessions ADD COLUMN cancelledAtEpochMillis INTEGER")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS attendance_records (
                        reservationId INTEGER NOT NULL,
                        attendeeEmail TEXT NOT NULL,
                        status TEXT NOT NULL,
                        method TEXT NOT NULL,
                        recordedAtEpochMillis INTEGER NOT NULL,
                        recordedByEmail TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        PRIMARY KEY(reservationId, attendeeEmail),
                        FOREIGN KEY(reservationId) REFERENCES reservations(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(attendeeEmail) REFERENCES accounts(email)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_attendance_records_attendeeEmail ON attendance_records(attendeeEmail)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS attendance_audit (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        reservationId INTEGER NOT NULL,
                        attendeeEmail TEXT NOT NULL,
                        actorEmail TEXT NOT NULL,
                        action TEXT NOT NULL,
                        previousStatus TEXT,
                        newStatus TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL,
                        FOREIGN KEY(reservationId) REFERENCES reservations(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_attendance_audit_reservationId ON attendance_audit(reservationId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_attendance_audit_attendeeEmail ON attendance_audit(attendeeEmail)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_attendance_audit_createdAtEpochMillis ON attendance_audit(createdAtEpochMillis)"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS space_blocks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        courtName TEXT NOT NULL,
                        date TEXT NOT NULL,
                        startMinutes INTEGER NOT NULL,
                        endMinutes INTEGER NOT NULL,
                        reason TEXT NOT NULL,
                        createdByEmail TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL,
                        isActive INTEGER NOT NULL DEFAULT 1,
                        removedByEmail TEXT,
                        removedAtEpochMillis INTEGER,
                        removalReason TEXT,
                        FOREIGN KEY(courtName) REFERENCES courts(name)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_space_blocks_courtName_date_startMinutes_endMinutes ON space_blocks(courtName, date, startMinutes, endMinutes)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_space_blocks_isActive ON space_blocks(isActive)"
                )
            }
        }
    }
}
