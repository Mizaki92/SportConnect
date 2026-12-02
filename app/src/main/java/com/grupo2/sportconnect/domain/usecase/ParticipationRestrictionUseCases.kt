package com.grupo2.sportconnect.domain.usecase

import com.grupo2.sportconnect.domain.model.NoShowIncident
import com.grupo2.sportconnect.domain.model.ParticipationRestriction
import com.grupo2.sportconnect.domain.model.ParticipationStatus
import com.grupo2.sportconnect.domain.repository.ParticipationRestrictionRepository
import com.grupo2.sportconnect.domain.repository.RepositoryException

class GetParticipationStatusUseCase(
    private val repository: ParticipationRestrictionRepository
) {
    suspend operator fun invoke(email: String): ParticipationStatus {
        if (email.isBlank()) {
            throw RepositoryException("Se requiere una cuenta para consultar las inasistencias.")
        }
        return repository.getParticipationStatus(email.trim().lowercase())
    }
}

object NoShowRestrictionPolicy {
    const val LOOKBACK_MILLIS = 30L * 24 * 60 * 60 * 1000
    const val RESTRICTION_MILLIS = 7L * 24 * 60 * 60 * 1000

    fun evaluate(
        eligibleAbsences: List<NoShowIncident>,
        nowEpochMillis: Long
    ): ParticipationStatus {
        val ordered = eligibleAbsences
            .asSequence()
            .filter { it.confirmedAtEpochMillis <= nowEpochMillis }
            .distinctBy(NoShowIncident::reservationId)
            .sortedWith(
                compareBy<NoShowIncident> { it.confirmedAtEpochMillis }
                    .thenBy { it.reservationId }
            )
            .toList()
        val cutoff = nowEpochMillis - LOOKBACK_MILLIS
        val recent = ordered.filter { it.confirmedAtEpochMillis >= cutoff }
        val latestRestriction = ordered.mapIndexedNotNull { secondIndex, secondAbsence ->
            val firstAbsence = ordered.subList(0, secondIndex).lastOrNull {
                secondAbsence.confirmedAtEpochMillis - it.confirmedAtEpochMillis <=
                    LOOKBACK_MILLIS
            } ?: return@mapIndexedNotNull null
            ParticipationRestriction(
                triggeredAtEpochMillis = secondAbsence.confirmedAtEpochMillis,
                expiresAtEpochMillis = secondAbsence.confirmedAtEpochMillis +
                    RESTRICTION_MILLIS,
                triggeringReservationIds = listOf(
                    firstAbsence.reservationId,
                    secondAbsence.reservationId
                )
            )
        }.maxWithOrNull(
            compareBy<ParticipationRestriction> { it.triggeredAtEpochMillis }
                .thenBy { it.triggeringReservationIds.last() }
        )
        return ParticipationStatus(
            recentNoShows = recent,
            latestRestriction = latestRestriction
        )
    }
}
