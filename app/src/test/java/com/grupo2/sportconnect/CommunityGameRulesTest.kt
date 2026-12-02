package com.grupo2.sportconnect

import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.domain.model.ActivityType
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.CommunityGameDraft
import com.grupo2.sportconnect.domain.model.CommunityGameStatus
import com.grupo2.sportconnect.domain.model.GameMembershipStatus
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.ReservationStatus
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityGameRulesTest {
    @Test
    fun onlyReservationOwnerCanPublishWithinCourtCapacity() = runBlocking {
        val repository = newRepository()
        val reservation = makeConfirmedReservation(repository)
        registerAthlete(repository, "other@example.com", "12345678")

        assertFalse(
            repository.createCommunityGame(
                draft(reservation.id, friends = 8, slots = 2),
                "other@example.com"
            )
        )
        assertFalse(
            repository.createCommunityGame(
                draft(reservation.id, friends = 8, slots = 2),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertTrue(
            repository.createCommunityGame(
                draft(reservation.id, friends = 2, slots = 2),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertFalse(
            repository.createCommunityGame(
                draft(reservation.id, friends = 0, slots = 1),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )

        val game = repository.getOpenCommunityGames().single()
        assertEquals(2, game.confirmedFriends)
        assertEquals(2, game.availablePlaces)
        assertEquals(3, game.committedPlaces)
        assertEquals(ReservationStatus.CONFIRMED, reservation.status)
        assertEquals(ActivityType.COURT, reservation.activityType)
    }

    @Test
    fun joiningIsUniqueAndLeavingReleasesThePublicPlace() = runBlocking {
        val repository = newRepository()
        val reservation = makeConfirmedReservation(repository)
        registerAthlete(repository, "one@example.com", "12345678")
        registerAthlete(repository, "two@example.com", "12345679")
        assertTrue(
            repository.createCommunityGame(
                draft(reservation.id, slots = 1),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val game = repository.getOpenCommunityGames().single()

        assertFalse(repository.joinCommunityGame(game.id, InMemorySportConnectRepository.DEMO_EMAIL))
        assertTrue(repository.joinCommunityGame(game.id, "one@example.com"))
        assertFalse(repository.joinCommunityGame(game.id, "one@example.com"))
        assertFalse(repository.joinCommunityGame(game.id, "two@example.com"))
        assertTrue(repository.leaveCommunityGame(game.id, "one@example.com"))
        assertTrue(repository.joinCommunityGame(game.id, "two@example.com"))
        assertEquals("two@example.com", repository.getOpenCommunityGames().single().participants.single().email)
        assertEquals(
            GameMembershipStatus.LEFT,
            repository.getMyCommunityGames("one@example.com").single().membershipStatus
        )
    }

    @Test
    fun closingRecruitmentKeepsCourtReservationConfirmed() = runBlocking {
        val repository = newRepository()
        val reservation = makeConfirmedReservation(repository)
        registerAthlete(repository, "other@example.com", "12345678")
        assertTrue(
            repository.createCommunityGame(
                draft(reservation.id),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val game = repository.getOpenCommunityGames().single()

        assertTrue(repository.closeCommunityGame(game.id, InMemorySportConnectRepository.DEMO_EMAIL))
        assertTrue(repository.getOpenCommunityGames().isEmpty())
        assertEquals(
            CommunityGameStatus.CLOSED,
            repository.getMyCommunityGames(InMemorySportConnectRepository.DEMO_EMAIL).single().status
        )
        assertEquals(
            ReservationStatus.CONFIRMED,
            repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single().status
        )
        assertFalse(repository.joinCommunityGame(game.id, "other@example.com"))
    }

    @Test
    fun cancellingReservationCancelsGameAndActiveMemberships() = runBlocking {
        val repository = newRepository()
        val reservation = makeConfirmedReservation(repository)
        registerAthlete(repository, "one@example.com", "12345678")
        assertTrue(
            repository.createCommunityGame(
                draft(reservation.id),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val game = repository.getOpenCommunityGames().single()
        assertTrue(repository.joinCommunityGame(game.id, "one@example.com"))

        assertTrue(
            repository.cancelReservation(
                reservation.id,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertEquals(
            CommunityGameStatus.CANCELLED,
            repository.getMyCommunityGames("one@example.com").single().status
        )
        assertEquals(
            GameMembershipStatus.CANCELLED,
            repository.getMyCommunityGames("one@example.com").single().membershipStatus
        )
        assertTrue(repository.getOpenCommunityGames().isEmpty())
    }

    private suspend fun makeConfirmedReservation(
        repository: InMemorySportConnectRepository
    ) = repository.getCourts().single { it.hourlyPricePEN == 0 }.let { court ->
        val slot = court.scheduleByDay.getValue("Hoy").first()
        assertTrue(
            repository.requestReservation(
                ReservationRequest(court, "Hoy", TEST_DATE.plusDays(2), slot),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
    }

    private suspend fun registerAthlete(
        repository: InMemorySportConnectRepository,
        email: String,
        document: String
    ) {
        assertTrue(
            repository.registerAthlete(
                AthleteRegistration(
                    firstName = "Deportista",
                    lastName = "Prueba",
                    document = document,
                    phone = "900000003",
                    email = email,
                    district = "Lima",
                    password = "Sport123",
                    confirmation = "Sport123",
                    termsAccepted = true
                )
            )
        )
    }

    private fun draft(
        reservationId: Long,
        friends: Int = 0,
        slots: Int = 2
    ) = CommunityGameDraft(
        reservationId = reservationId,
        level = "Inicial",
        description = "Partido amistoso de prueba.",
        confirmedFriends = friends,
        openSlots = slots,
        contributionPEN = 5
    )

    private fun newRepository() =
        InMemorySportConnectRepository(clock = TestClock(TEST_INSTANT))

    private class TestClock(private val current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
    }

    private companion object {
        val TEST_INSTANT = Instant.parse("2026-11-03T12:00:00Z")
        val TEST_DATE = LocalDate.of(2026, 11, 3)
    }
}
