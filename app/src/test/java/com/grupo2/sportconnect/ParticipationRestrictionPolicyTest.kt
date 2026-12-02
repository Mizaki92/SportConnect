package com.grupo2.sportconnect

import com.grupo2.sportconnect.domain.model.NoShowIncident
import com.grupo2.sportconnect.domain.usecase.NoShowRestrictionPolicy
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class ParticipationRestrictionPolicyTest {
    @Test
    fun thresholdIncludesThirtyDayBoundaryAndDoesNotRestartForTheSameIncidents() {
        val firstAt = 1_000_000L
        val secondAt = firstAt + NoShowRestrictionPolicy.LOOKBACK_MILLIS
        val incidents = listOf(
            incident(reservationId = 1, confirmedAt = firstAt),
            incident(reservationId = 2, confirmedAt = secondAt)
        )

        val triggered = NoShowRestrictionPolicy.evaluate(incidents, secondAt)
        val restriction = requireNotNull(triggered.latestRestriction)
        assertEquals(secondAt + NoShowRestrictionPolicy.RESTRICTION_MILLIS, restriction.expiresAtEpochMillis)
        assertNotNull(triggered.activeRestrictionAt(secondAt))

        val afterExpiry = NoShowRestrictionPolicy.evaluate(
            incidents,
            restriction.expiresAtEpochMillis
        )
        assertNull(afterExpiry.activeRestrictionAt(restriction.expiresAtEpochMillis))
        assertEquals(restriction.expiresAtEpochMillis, afterExpiry.latestRestriction?.expiresAtEpochMillis)
    }

    @Test
    fun absencesMoreThanThirtyDaysApartDoNotCreateRestriction() {
        val firstAt = 1_000_000L
        val secondAt = firstAt + NoShowRestrictionPolicy.LOOKBACK_MILLIS + 1
        val status = NoShowRestrictionPolicy.evaluate(
            listOf(
                incident(reservationId = 1, confirmedAt = firstAt),
                incident(reservationId = 2, confirmedAt = secondAt)
            ),
            secondAt
        )

        assertNull(status.latestRestriction)
        assertEquals(1, status.recentNoShows.size)
    }

    private fun incident(reservationId: Long, confirmedAt: Long) = NoShowIncident(
        reservationId = reservationId,
        activityName = "Cancha de prueba",
        activityDate = LocalDate.of(2030, 1, 1),
        activityStartMinutes = 9 * 60,
        confirmedAtEpochMillis = confirmedAt
    )
}
