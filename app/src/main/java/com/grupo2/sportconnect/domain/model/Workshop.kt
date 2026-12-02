package com.grupo2.sportconnect.domain.model

import java.time.LocalDate
import java.time.ZoneId

data class Workshop(
    val id: Long,
    val name: String,
    val sport: String,
    val description: String,
    val level: String,
    val requirements: String,
    val instructor: String,
    val pricePEN: Int
)

data class WorkshopSession(
    val id: Long,
    val workshop: Workshop,
    val courtName: String,
    val date: LocalDate,
    val startMinutes: Int,
    val endMinutes: Int,
    val capacity: Int,
    val enrolledCount: Int,
    val status: WorkshopSessionStatus,
    val cancellationReason: String? = null,
    val cancelledByEmail: String? = null,
    val cancelledAtEpochMillis: Long? = null
) {
    val availableSeats: Int
        get() = (capacity - enrolledCount).coerceAtLeast(0)
}

data class WorkshopSessionDraft(
    val workshopName: String,
    val sport: String,
    val description: String,
    val level: String,
    val requirements: String,
    val instructor: String,
    val courtName: String,
    val date: LocalDate,
    val startMinutes: Int,
    val endMinutes: Int,
    val capacity: Int,
    val pricePEN: Int
)

enum class WorkshopSessionStatus(val label: String) {
    OPEN("Inscripciones abiertas"),
    CLOSED("Inscripciones cerradas"),
    CANCELLED("Cancelada")
}

fun WorkshopSession.toScheduleOccupancy(): Reservation = Reservation(
    courtName = courtName,
    date = date,
    startMinutes = startMinutes,
    endMinutes = endMinutes,
    amountPEN = workshop.pricePEN,
    status = ReservationStatus.CONFIRMED,
    id = -id,
    activityType = ActivityType.WORKSHOP,
    activityName = workshop.name
)

fun WorkshopSessionDraft.activityStartEpochMillis(): Long =
    date.toActivityStartEpochMillis(startMinutes)

fun WorkshopSession.activityStartEpochMillis(): Long =
    date.toActivityStartEpochMillis(startMinutes)

fun WorkshopSessionDraft.isValidAt(nowEpochMillis: Long): Boolean =
    workshopName.isNotBlank() &&
        sport.isNotBlank() &&
        description.isNotBlank() &&
        courtName.isNotBlank() &&
        capacity > 0 &&
        pricePEN >= 0 &&
        startMinutes in 0 until 1440 &&
        endMinutes in 1..1440 &&
        startMinutes < endMinutes &&
        activityStartEpochMillis() > nowEpochMillis

fun intervalsOverlap(
    firstStart: Int,
    firstEnd: Int,
    secondStart: Int,
    secondEnd: Int
): Boolean = firstStart < secondEnd && secondStart < firstEnd

private fun LocalDate.toActivityStartEpochMillis(startMinutes: Int): Long =
    atStartOfDay()
        .plusMinutes(startMinutes.toLong())
        .atZone(SPORTCONNECT_ZONE)
        .toInstant()
        .toEpochMilli()

private val SPORTCONNECT_ZONE = ZoneId.of("America/Lima")
