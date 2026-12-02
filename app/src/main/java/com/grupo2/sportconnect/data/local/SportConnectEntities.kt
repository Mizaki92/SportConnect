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
    @ColumnInfo(defaultValue = "0") val cancellationLate: Boolean = false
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