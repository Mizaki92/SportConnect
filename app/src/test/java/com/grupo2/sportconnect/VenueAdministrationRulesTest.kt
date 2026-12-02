package com.grupo2.sportconnect

import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.AttendanceStatus
import com.grupo2.sportconnect.domain.model.CommunityGameDraft
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.SpaceBlockDraft
import com.grupo2.sportconnect.domain.model.CommunityGameStatus
import com.grupo2.sportconnect.domain.repository.RepositoryException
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

class VenueAdministrationRulesTest {
    @Test
    fun onlyAdministratorsCanReadTheVenueAgenda() = runBlocking {
        val repository = newRepository()
        try {
            repository.getAdminAgenda(InMemorySportConnectRepository.DEMO_EMAIL)
            throw AssertionError("Expected an authorization failure")
        } catch (_: RepositoryException) {
            assertTrue(
                repository.getAdminAgenda(InMemorySportConnectRepository.DEMO_ADMIN_EMAIL).isEmpty()
            )
        }
    }

    @Test
    fun qrCheckInMustMatchVenueAndCannotBeReused() = runBlocking {
        val clock = MutableClock(TEST_INSTANT)
        val repository = newRepository(clock)
        val reservation = makeConfirmedReservation(repository)
        val start = reservation.date.atTime(16, 0).atZone(SPORTCONNECT_ZONE).toInstant()
        clock.set(start.plusSeconds(5 * 60L))

        assertFalse(
            repository.checkInWithPass(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                "Otra sede",
                reservation.passToken.orEmpty()
            )
        )
        assertTrue(
            repository.checkInWithPass(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                "Polideportivo Central",
                reservation.passToken.orEmpty()
            )
        )
        assertFalse(
            repository.checkInWithPass(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                "Polideportivo Central",
                reservation.passToken.orEmpty()
            )
        )
    }

    @Test
    fun manualAttendanceClosureAndCorrectionKeepAnAuditTrail() = runBlocking {
        val clock = MutableClock(TEST_INSTANT)
        val repository = newRepository(clock)
        val reservation = makeConfirmedReservation(repository)
        registerAthlete(repository, "jugador@example.com", "12345678")
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Partido de prueba",
                    confirmedFriends = 0,
                    openSlots = 1,
                    contributionPEN = 0
                ),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val game = repository.getOpenCommunityGames().single()
        assertTrue(repository.joinCommunityGame(game.id, "jugador@example.com"))
        val start = reservation.date.atTime(16, 0).atZone(SPORTCONNECT_ZONE).toInstant()
        clock.set(start.minusSeconds(15 * 60L))

        assertFalse(
            repository.recordManualAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id,
                "jugador@example.com",
                ""
            )
        )
        assertTrue(
            repository.recordManualAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id,
                "jugador@example.com",
                "Identidad verificada en la lista"
            )
        )
        assertFalse(
            repository.closeAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id
            )
        )

        clock.set(start.plusSeconds(60 * 60L))
        assertTrue(
            repository.closeAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id
            )
        )
        var attendees = repository.getAdminAgenda(
            InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
        ).single().attendees.associateBy { it.email }
        assertEquals(AttendanceStatus.ABSENT, attendees.getValue(InMemorySportConnectRepository.DEMO_EMAIL).attendanceStatus)
        assertEquals(AttendanceStatus.PRESENT, attendees.getValue("jugador@example.com").attendanceStatus)

        assertTrue(
            repository.correctAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id,
                InMemorySportConnectRepository.DEMO_EMAIL,
                AttendanceStatus.PRESENT,
                "Se verificó el registro de acceso"
            )
        )
        attendees = repository.getAdminAgenda(
            InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
        ).single().attendees.associateBy { it.email }
        assertEquals(AttendanceStatus.PRESENT, attendees.getValue(InMemorySportConnectRepository.DEMO_EMAIL).attendanceStatus)
        assertTrue(
            repository.getAttendanceAudit(InMemorySportConnectRepository.DEMO_ADMIN_EMAIL)
                .any { it.action == "ATTENDANCE_CORRECTION" && it.reason == "Se verificó el registro de acceso" }
        )
    }

    @Test
    fun administratorCancellationStoresReasonAndCancelsLinkedActivities() = runBlocking {
        val repository = newRepository()
        val reservation = makeConfirmedReservation(repository)
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Partido de prueba",
                    confirmedFriends = 0,
                    openSlots = 1,
                    contributionPEN = 0
                ),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )

        assertTrue(
            repository.cancelReservationByAdmin(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id,
                "Cierre preventivo de la sede"
            )
        )
        val cancelled = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
        assertEquals(ReservationStatus.CANCELLED, cancelled.status)
        assertEquals("Cierre preventivo de la sede", cancelled.cancellationReason)
        assertEquals(
            InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
            cancelled.cancelledByEmail
        )
        assertEquals(
            com.grupo2.sportconnect.domain.model.CommunityGameStatus.CANCELLED,
            repository.getMyCommunityGames(InMemorySportConnectRepository.DEMO_EMAIL)
                .single().status
        )
    }

    @Test
    fun administratorCancellationUpdatesWorkshopEnrollments() = runBlocking {
        val repository = newRepository()
        val session = repository.getWorkshopSessions().first { it.workshop.pricePEN == 0 }
        assertTrue(
            repository.enrollWorkshopSession(
                session.id,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )

        assertTrue(
            repository.cancelWorkshopSessionByAdmin(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                session.id,
                "Mantenimiento del espacio"
            )
        )
        val updatedSession = repository.getAdminWorkshopSessions(
            InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
        ).first { it.id == session.id }
        assertEquals(
            com.grupo2.sportconnect.domain.model.WorkshopSessionStatus.CANCELLED,
            updatedSession.status
        )
        assertEquals("Mantenimiento del espacio", updatedSession.cancellationReason)
        val enrollment = repository.getMyReservations(
            InMemorySportConnectRepository.DEMO_EMAIL
        ).single()
        assertEquals(ReservationStatus.CANCELLED, enrollment.status)
        assertEquals("Mantenimiento del espacio", enrollment.cancellationReason)
        assertEquals(null, enrollment.passToken)
    }

    @Test
    fun spaceBlockCancelsAffectedReservationAndGameAndCanBeRemoved() = runBlocking {
        val repository = newRepository()
        val reservation = makeConfirmedReservation(repository)
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Partida afectada por cierre",
                    confirmedFriends = 0,
                    openSlots = 1,
                    contributionPEN = 0
                ),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val draft = SpaceBlockDraft(
            courtName = reservation.courtName,
            date = reservation.date,
            startMinutes = reservation.startMinutes,
            endMinutes = reservation.endMinutes,
            reason = "Mantenimiento"
        )

        assertTrue(
            repository.createSpaceBlock(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                draft
            )
        )
        val cancelled = repository.getMyReservations(
            InMemorySportConnectRepository.DEMO_EMAIL
        ).single()
        assertEquals(ReservationStatus.CANCELLED, cancelled.status)
        assertEquals(null, cancelled.passToken)
        assertEquals("Mantenimiento", cancelled.cancellationReason)
        assertEquals(
            CommunityGameStatus.CANCELLED,
            repository.getMyCommunityGames(InMemorySportConnectRepository.DEMO_EMAIL)
                .single().status
        )

        val block = repository.getSpaceBlocks(InMemorySportConnectRepository.DEMO_ADMIN_EMAIL)
            .single()
        assertTrue(repository.getCourts().single { it.name == block.courtName }
            .blockedIntervals.any { it.id == block.id })
        assertTrue(
            repository.removeSpaceBlock(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                block.id,
                "Mantenimiento concluido"
            )
        )
        assertTrue(repository.getCourts().single { it.name == block.courtName }
            .blockedIntervals.isEmpty())
    }

    @Test
    fun reducingCapacityRespectsCurrentParticipantsAndPreventsNewOverflow() = runBlocking {
        val repository = newRepository()
        val reservation = makeConfirmedReservation(repository)
        registerAthlete(repository, "capacidad@example.com", "12345678")
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Partida con capacidad ajustable",
                    confirmedFriends = 1,
                    openSlots = 2,
                    contributionPEN = 0
                ),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val game = repository.getOpenCommunityGames().single()

        assertFalse(
            repository.updateCourtCapacity(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.courtName,
                1
            )
        )
        assertTrue(
            repository.updateCourtCapacity(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.courtName,
                2
            )
        )
        val updatedGame = repository.getOpenCommunityGames().single()
        assertEquals(0, updatedGame.availablePlaces)
        assertFalse(repository.joinCommunityGame(game.id, "capacidad@example.com"))
    }

    @Test
    fun twoConfirmedAbsencesRestrictNewBookingsForSevenDaysOnly() = runBlocking {
        val clock = MutableClock(TEST_INSTANT)
        val repository = newRepository(clock)
        createTwoNoShows(repository, clock)
        val status = repository.getParticipationStatus(InMemorySportConnectRepository.DEMO_EMAIL)
        val restriction = requireNotNull(status.latestRestriction)

        assertEquals(2, status.recentNoShows.size)
        assertEquals(clock.millis(), restriction.triggeredAtEpochMillis)
        assertTrue(restriction.isActiveAt(clock.millis()))
        try {
            val court = repository.getCourts().first { it.hourlyPricePEN == 0 }
            val slot = court.scheduleByDay.getValue("Hoy").first()
            repository.requestReservation(
                ReservationRequest(court, "Hoy", TEST_DATE.plusDays(20), slot),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
            throw AssertionError("Expected the active restriction to prevent a reservation")
        } catch (exception: RepositoryException) {
            assertTrue(exception.userMessage.contains("No puedes crear reservas"))
        }

        clock.set(Instant.ofEpochMilli(restriction.expiresAtEpochMillis + 1))
        val court = repository.getCourts().first { it.hourlyPricePEN == 0 }
        val slot = court.scheduleByDay.getValue("Hoy").first()
        assertTrue(
            repository.requestReservation(
                ReservationRequest(court, "Hoy", TEST_DATE.plusDays(20), slot),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertEquals(
            restriction.expiresAtEpochMillis,
            repository.getParticipationStatus(
                InMemorySportConnectRepository.DEMO_EMAIL
            ).latestRestriction?.expiresAtEpochMillis
        )
    }

    @Test
    fun correctingAnAbsenceRecalculatesAndRemovesTheRestriction() = runBlocking {
        val clock = MutableClock(TEST_INSTANT)
        val repository = newRepository(clock)
        val absences = createTwoNoShows(repository, clock)
        val restriction = requireNotNull(
            repository.getParticipationStatus(InMemorySportConnectRepository.DEMO_EMAIL)
                .latestRestriction
        )

        assertTrue(
            repository.correctAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                absences.first().id,
                InMemorySportConnectRepository.DEMO_EMAIL,
                AttendanceStatus.PRESENT,
                "Se verificó el registro de acceso"
            )
        )
        val correctedStatus =
            repository.getParticipationStatus(InMemorySportConnectRepository.DEMO_EMAIL)
        assertEquals(1, correctedStatus.recentNoShows.size)
        assertEquals(null, correctedStatus.latestRestriction)
        assertTrue(
            repository.getAttendanceAudit(InMemorySportConnectRepository.DEMO_ADMIN_EMAIL)
                .any { it.action == "ATTENDANCE_CORRECTION" }
        )

        val court = repository.getCourts().first { it.hourlyPricePEN == 0 }
        val slot = court.scheduleByDay.getValue("Hoy").first()
        assertTrue(
            repository.requestReservation(
                ReservationRequest(court, "Hoy", TEST_DATE.plusDays(20), slot),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertTrue(restriction.isActiveAt(clock.millis()))
    }

    @Test
    fun absenceOfCommunityGameParticipantDoesNotCreateNoShowIncidents() = runBlocking {
        val clock = MutableClock(TEST_INSTANT)
        val repository = newRepository(clock)
        val reservation = makeConfirmedReservation(repository)
        registerAthlete(repository, "jugador-sin-asistencia@example.com", "12345678")
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Partida sin ingreso del participante",
                    confirmedFriends = 0,
                    openSlots = 1,
                    contributionPEN = 0
                ),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val game = repository.getOpenCommunityGames().single()
        assertTrue(repository.joinCommunityGame(game.id, "jugador-sin-asistencia@example.com"))
        clock.set(
            reservation.date.atStartOfDay()
                .plusMinutes(reservation.endMinutes.toLong())
                .atZone(SPORTCONNECT_ZONE)
                .toInstant()
                .plusSeconds(1)
        )

        assertTrue(
            repository.closeAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id
            )
        )
        assertTrue(
            repository.getParticipationStatus("jugador-sin-asistencia@example.com")
                .recentNoShows.isEmpty()
        )
        assertEquals(
            1,
            repository.getParticipationStatus(InMemorySportConnectRepository.DEMO_EMAIL)
                .recentNoShows.size
        )
    }

    @Test
    fun usedCommunityGameReservationDoesNotPenalizeAbsentOrganizer() = runBlocking {
        val clock = MutableClock(TEST_INSTANT)
        val repository = newRepository(clock)
        val reservation = makeConfirmedReservation(repository)
        registerAthlete(repository, "jugador-presente@example.com", "12345678")
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Reserva utilizada por un participante",
                    confirmedFriends = 0,
                    openSlots = 1,
                    contributionPEN = 0
                ),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val game = repository.getOpenCommunityGames().single()
        assertTrue(repository.joinCommunityGame(game.id, "jugador-presente@example.com"))
        clock.set(
            reservation.date.atStartOfDay()
                .plusMinutes(reservation.startMinutes.toLong())
                .atZone(SPORTCONNECT_ZONE)
                .toInstant()
                .minusSeconds(15 * 60L)
        )
        assertTrue(
            repository.recordManualAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id,
                "jugador-presente@example.com",
                "Llegó en lugar del organizador"
            )
        )
        clock.set(
            reservation.date.atStartOfDay()
                .plusMinutes(reservation.endMinutes.toLong())
                .atZone(SPORTCONNECT_ZONE)
                .toInstant()
                .plusSeconds(1)
        )
        assertTrue(
            repository.closeAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                reservation.id
            )
        )
        assertTrue(
            repository.getParticipationStatus(InMemorySportConnectRepository.DEMO_EMAIL)
                .recentNoShows.isEmpty()
        )
    }

    @Test
    fun confirmedWorkshopAbsenceCountsForRestrictionPolicy() = runBlocking {
        val clock = MutableClock(TEST_INSTANT)
        val repository = newRepository(clock)
        val session = repository.getWorkshopSessions().first { it.workshop.pricePEN == 0 }
        assertTrue(
            repository.enrollWorkshopSession(
                session.id,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        clock.set(
            session.date.atStartOfDay()
                .plusMinutes(session.endMinutes.toLong())
                .atZone(SPORTCONNECT_ZONE)
                .toInstant()
                .plusSeconds(1)
        )
        assertTrue(
            repository.closeWorkshopAttendance(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                session.id
            )
        )

        val status = repository.getParticipationStatus(InMemorySportConnectRepository.DEMO_EMAIL)
        assertEquals(1, status.recentNoShows.size)
        assertEquals(session.workshop.name, status.recentNoShows.single().activityName)
    }

    private suspend fun makeConfirmedReservation(
        repository: InMemorySportConnectRepository
    ) = repository.getCourts().first { it.hourlyPricePEN == 0 }.let { court ->
        val slot = court.scheduleByDay.getValue("Hoy").first()
        assertTrue(
            repository.requestReservation(
                ReservationRequest(court, "Hoy", TEST_DATE.plusDays(2), slot),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
    }

    private suspend fun createTwoNoShows(
        repository: InMemorySportConnectRepository,
        clock: MutableClock
    ): List<com.grupo2.sportconnect.domain.model.Reservation> {
        val court = repository.getCourts().first { it.hourlyPricePEN == 0 }
        val slot = court.scheduleByDay.getValue("Hoy").first()
        val reservations = listOf(2L, 4L).map { daysAhead ->
            val date = TEST_DATE.plusDays(daysAhead)
            assertTrue(
                repository.requestReservation(
                    ReservationRequest(court, "Hoy", date, slot),
                    InMemorySportConnectRepository.DEMO_EMAIL
                )
            )
            repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL)
                .single { it.date == date }
        }
        reservations.forEach { reservation ->
            val activityEnd = reservation.date.atStartOfDay()
                .plusMinutes(reservation.endMinutes.toLong())
                .atZone(SPORTCONNECT_ZONE)
                .toInstant()
            clock.set(activityEnd.plusSeconds(1))
            assertTrue(
                repository.closeAttendance(
                    InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                    reservation.id
                )
            )
        }
        return reservations
    }

    private suspend fun registerAthlete(
        repository: InMemorySportConnectRepository,
        email: String,
        document: String
    ) {
        assertTrue(
            repository.registerAthlete(
                AthleteRegistration(
                    firstName = "Jugador",
                    lastName = "Demo",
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

    private fun newRepository(clock: MutableClock = MutableClock(TEST_INSTANT)) =
        InMemorySportConnectRepository(clock = clock)

    private class MutableClock(private var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
        fun set(value: Instant) {
            current = value
        }
    }

    private companion object {
        val TEST_INSTANT = Instant.parse("2026-11-03T12:00:00Z")
        val TEST_DATE = LocalDate.of(2026, 11, 3)
        val SPORTCONNECT_ZONE: ZoneId = ZoneId.of("America/Lima")
    }
}
