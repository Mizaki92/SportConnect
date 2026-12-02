package com.grupo2.sportconnect.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class NoShowIncident(
    val reservationId: Long,
    val activityName: String,
    val activityDate: LocalDate,
    val activityStartMinutes: Int,
    val confirmedAtEpochMillis: Long
)

data class ParticipationRestriction(
    val triggeredAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val triggeringReservationIds: List<Long>
) {
    fun isActiveAt(nowEpochMillis: Long): Boolean =
        nowEpochMillis < expiresAtEpochMillis

    fun userMessage(): String {
        val formattedExpiry = Instant.ofEpochMilli(expiresAtEpochMillis)
            .atZone(ZoneId.of("America/Lima"))
            .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-PE")))
        return "Tienes una restricción por inasistencias hasta $formattedExpiry. " +
            "No puedes crear reservas ni inscribirte hasta entonces."
    }
}

data class ParticipationStatus(
    val recentNoShows: List<NoShowIncident>,
    val latestRestriction: ParticipationRestriction?
) {
    fun activeRestrictionAt(nowEpochMillis: Long): ParticipationRestriction? =
        latestRestriction?.takeIf { it.isActiveAt(nowEpochMillis) }
}
