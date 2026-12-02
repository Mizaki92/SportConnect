package com.grupo2.sportconnect.domain.model

import java.time.LocalDate
import java.time.ZoneId

data class Court(
    val name: String,
    val venue: String,
    val address: String,
    val sport: String,
    val surface: String,
    val features: String,
    val hourlyPricePEN: Int,
    val capacity: Int,
    val conditions: String,
    val scheduleByDay: Map<String, List<TimeSlot>>,
    val blockedIntervals: List<SpaceBlock> = emptyList()
) {
    val availableDays: Set<String>
        get() = scheduleByDay
            .filterValues { slots -> slots.any { it.availability == SlotAvailability.AVAILABLE } }
            .keys
}

data class SpaceBlock(
    val id: Long,
    val courtName: String,
    val date: LocalDate,
    val startMinutes: Int,
    val endMinutes: Int,
    val reason: String,
    val createdByEmail: String,
    val createdAtEpochMillis: Long,
    val isActive: Boolean,
    val removedByEmail: String? = null,
    val removedAtEpochMillis: Long? = null,
    val removalReason: String? = null
)

data class SpaceBlockDraft(
    val courtName: String,
    val date: LocalDate,
    val startMinutes: Int,
    val endMinutes: Int,
    val reason: String
)

enum class SlotAvailability(val label: String) {
    AVAILABLE("Disponible"),
    OCCUPIED("Ocupada / no disponible"),
    RESERVED("Reservada")
}

data class TimeSlot(
    val startMinutes: Int,
    val endMinutes: Int,
    val availability: SlotAvailability
)

data class ReservationRequest(
    val court: Court,
    val scheduleKey: String,
    val date: LocalDate,
    val slot: TimeSlot
)

private val sportConnectZone: ZoneId = ZoneId.of("America/Lima")

fun ReservationRequest.activityStartEpochMillis(): Long =
    date.atStartOfDay()
        .plusMinutes(slot.startMinutes.toLong())
        .atZone(sportConnectZone)
        .toInstant()
        .toEpochMilli()

enum class ReservationStatus(val label: String) {
    PENDING_RECEIPT("Pendiente de comprobante"),
    IN_REVIEW("En revisión"),
    CONFIRMED("Confirmada"),
    REJECTED("Rechazada"),
    EXPIRED("Vencida"),
    CANCELLED("Cancelada")
}

enum class ActivityType {
    COURT,
    WORKSHOP
}

data class Reservation(
    val courtName: String,
    val date: LocalDate,
    val startMinutes: Int,
    val endMinutes: Int,
    val amountPEN: Int,
    val status: ReservationStatus,
    val id: Long = 0,
    val ownerEmail: String = "",
    val receiptUri: String? = null,
    val createdAtEpochMillis: Long = 0,
    val receiptDeadlineEpochMillis: Long? = null,
    val reviewDeadlineEpochMillis: Long? = null,
    val reviewReason: String? = null,
    val passToken: String? = null,
    val cancellationLate: Boolean = false,
    val activityType: ActivityType = ActivityType.COURT,
    val activityName: String = courtName,
    val workshopSessionId: Long? = null,
    val cancellationReason: String? = null,
    val cancelledByEmail: String? = null,
    val cancelledAtEpochMillis: Long? = null
) {
    fun activityStartEpochMillis(): Long =
        date.atStartOfDay()
            .plusMinutes(startMinutes.toLong())
            .atZone(sportConnectZone)
            .toInstant()
            .toEpochMilli()
}
