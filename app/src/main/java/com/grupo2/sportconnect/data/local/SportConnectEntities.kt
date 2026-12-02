package com.grupo2.sportconnect.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

@Entity(tableName = "courts")
data class CourtEntity(
    @PrimaryKey val name: String,
    val venue: String,
    val address: String,
    val sport: String,
    val surface: String,
    val features: String,
    val hourlyPricePEN: Int,
    val capacity: Int,
    val conditions: String
)

@Entity(
    tableName = "court_slots",
    primaryKeys = ["courtName", "dayKey", "startMinutes"],
    foreignKeys = [
        ForeignKey(
            entity = CourtEntity::class,
            parentColumns = ["name"],
            childColumns = ["courtName"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courtName")]
)
data class CourtSlotEntity(
    val courtName: String,
    val dayKey: String,
    val startMinutes: Int,
    val endMinutes: Int,
    val availability: String
)

@Entity(
    tableName = "space_blocks",
    foreignKeys = [
        ForeignKey(
            entity = CourtEntity::class,
            parentColumns = ["name"],
            childColumns = ["courtName"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["courtName", "date", "startMinutes", "endMinutes"]),
        Index("isActive")
    ]
)
data class SpaceBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courtName: String,
    val date: String,
    val startMinutes: Int,
    val endMinutes: Int,
    val reason: String,
    val createdByEmail: String,
    val createdAtEpochMillis: Long,
    @ColumnInfo(defaultValue = "1") val isActive: Boolean = true,
    val removedByEmail: String? = null,
    val removedAtEpochMillis: Long? = null,
    val removalReason: String? = null
)

@Entity(
    tableName = "reservations",
    indices = [
        Index(value = ["courtName", "date", "startMinutes", "endMinutes"]),
        Index(value = ["ownerEmail", "date"]),
        Index(value = ["passToken"], unique = true)
    ]
)
data class ReservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courtName: String,
    val date: String,
    val startMinutes: Int,
    val endMinutes: Int,
    val amountPEN: Int,
    val status: String,
    @ColumnInfo(defaultValue = "''") val ownerEmail: String = "",
    val receiptUri: String? = null,
    @ColumnInfo(defaultValue = "0") val createdAtEpochMillis: Long = 0,
    val receiptDeadlineEpochMillis: Long? = null,
    val reviewDeadlineEpochMillis: Long? = null,
    val reviewReason: String? = null,
    val passToken: String? = null,
    @ColumnInfo(defaultValue = "0") val cancellationLate: Boolean = false,
    @ColumnInfo(defaultValue = "'COURT'") val activityType: String = "COURT",
    @ColumnInfo(defaultValue = "''") val activityName: String = "",
    val workshopSessionId: Long? = null,
    val cancellationReason: String? = null,
    val cancelledByEmail: String? = null,
    val cancelledAtEpochMillis: Long? = null
)

@Entity(tableName = "workshops")
data class WorkshopEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sport: String,
    val description: String,
    val level: String,
    val requirements: String,
    val instructor: String,
    val pricePEN: Int
)

@Entity(
    tableName = "workshop_sessions",
    foreignKeys = [
        ForeignKey(
            entity = WorkshopEntity::class,
            parentColumns = ["id"],
            childColumns = ["workshopId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CourtEntity::class,
            parentColumns = ["name"],
            childColumns = ["courtName"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("workshopId"),
        Index(value = ["courtName", "date", "startMinutes", "endMinutes"]),
        Index("status")
    ]
)
data class WorkshopSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workshopId: Long,
    val courtName: String,
    val date: String,
    val startMinutes: Int,
    val endMinutes: Int,
    val capacity: Int,
    val status: String,
    val cancellationReason: String? = null,
    val cancelledByEmail: String? = null,
    val cancelledAtEpochMillis: Long? = null
)

@Entity(
    tableName = "attendance_records",
    primaryKeys = ["reservationId", "attendeeEmail"],
    foreignKeys = [
        ForeignKey(
            entity = ReservationEntity::class,
            parentColumns = ["id"],
            childColumns = ["reservationId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["email"],
            childColumns = ["attendeeEmail"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("attendeeEmail")]
)
data class AttendanceRecordEntity(
    val reservationId: Long,
    val attendeeEmail: String,
    val status: String,
    val method: String,
    val recordedAtEpochMillis: Long,
    val recordedByEmail: String,
    val reason: String
)

@Entity(
    tableName = "attendance_audit",
    foreignKeys = [
        ForeignKey(
            entity = ReservationEntity::class,
            parentColumns = ["id"],
            childColumns = ["reservationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("reservationId"), Index("attendeeEmail"), Index("createdAtEpochMillis")]
)
data class AttendanceAuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reservationId: Long,
    val attendeeEmail: String,
    val actorEmail: String,
    val action: String,
    val previousStatus: String?,
    val newStatus: String,
    val reason: String,
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "community_games",
    foreignKeys = [
        ForeignKey(
            entity = ReservationEntity::class,
            parentColumns = ["id"],
            childColumns = ["reservationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["reservationId"], unique = true),
        Index("status"),
        Index("organizerEmail")
    ]
)
data class CommunityGameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reservationId: Long,
    val organizerEmail: String,
    val level: String,
    val description: String,
    val confirmedFriends: Int,
    val openSlots: Int,
    val contributionPEN: Int,
    val status: String,
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "community_game_participants",
    primaryKeys = ["gameId", "email"],
    foreignKeys = [
        ForeignKey(
            entity = CommunityGameEntity::class,
            parentColumns = ["id"],
            childColumns = ["gameId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["email"],
            childColumns = ["email"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("email"), Index(value = ["gameId", "status"])]
)
data class CommunityGameParticipantEntity(
    val gameId: Long,
    val email: String,
    val status: String,
    val joinedAtEpochMillis: Long
)

@Entity(tableName = "accounts", indices = [Index(value = ["document"], unique = true)])
data class AccountEntity(
    @PrimaryKey val email: String,
    val document: String,
    val passwordHash: String,
    val passwordSalt: String,
    @ColumnInfo(defaultValue = "''") val firstName: String,
    @ColumnInfo(defaultValue = "''") val lastName: String,
    @ColumnInfo(defaultValue = "''") val phone: String,
    @ColumnInfo(defaultValue = "''") val district: String,
    @ColumnInfo(defaultValue = "'ATHLETE'") val role: String
)

@Entity(
    tableName = "account_sports",
    primaryKeys = ["email", "sport"],
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["email"],
            childColumns = ["email"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("email")]
)
data class AccountSportEntity(
    val email: String,
    val sport: String,
    val level: String
)

@Entity(tableName = "recovery_requests")
data class RecoveryRequestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val identifier: String
)