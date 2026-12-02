package com.grupo2.sportconnect.domain.model

data class AdminAttendee(
    val email: String,
    val displayName: String,
    val roleLabel: String,
    val attendanceStatus: AttendanceStatus?,
    val recordedAtEpochMillis: Long?
)

data class AdminAgendaItem(
    val reservation: Reservation,
    val venue: String,
    val sport: String,
    val attendees: List<AdminAttendee>,
    val workshopSessionStatus: WorkshopSessionStatus? = null
)

data class AttendanceAuditEntry(
    val id: Long,
    val reservationId: Long,
    val attendeeEmail: String,
    val actorEmail: String,
    val action: String,
    val previousStatus: AttendanceStatus?,
    val newStatus: AttendanceStatus,
    val reason: String,
    val createdAtEpochMillis: Long
)

enum class AttendanceStatus(val label: String) {
    PRESENT("Asistió"),
    ABSENT("Inasistencia")
}

enum class AttendanceMethod {
    QR,
    MANUAL,
    ACTIVITY_CLOSED,
    CORRECTION
}
