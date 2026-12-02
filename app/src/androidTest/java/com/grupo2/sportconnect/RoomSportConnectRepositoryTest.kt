package com.grupo2.sportconnect

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.grupo2.sportconnect.data.local.SportConnectDatabase
import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.data.repository.RoomSportConnectRepository
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.SpaceBlockDraft
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.CommunityGameDraft
import com.grupo2.sportconnect.domain.model.CommunityGameStatus
import com.grupo2.sportconnect.domain.model.AttendanceStatus
import com.grupo2.sportconnect.domain.model.GameMembershipStatus
import com.grupo2.sportconnect.domain.model.SportLevel
import com.grupo2.sportconnect.domain.model.SportProfile
import com.grupo2.sportconnect.domain.model.SlotAvailability
import com.grupo2.sportconnect.domain.model.UserRole
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomSportConnectRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        SportConnectDatabase::class.java
    ).allowMainThreadQueries().build()

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun seededDataAndReservationsAreAvailableToNewRepositoryInstances() = runBlocking {
        val clock = Clock.fixed(Instant.parse("2030-04-07T12:00:00Z"), ZoneOffset.UTC)
        val firstRepository = RoomSportConnectRepository(database, clock = clock)
        val court = firstRepository.getCourts().first()
        val slot = court.scheduleByDay.getValue("Hoy").first()
        val request = ReservationRequest(court, "Hoy", LocalDate.of(2030, 4, 8), slot)

        assertTrue(firstRepository.requestReservation(request, InMemorySportConnectRepository.DEMO_EMAIL))

        val secondRepository = RoomSportConnectRepository(database, clock = clock)
        assertEquals(1, secondRepository.getReservations().size)
        assertEquals(
            InMemorySportConnectRepository.DEMO_EMAIL,
            secondRepository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single().ownerEmail
        )
        val reservation = secondRepository
            .getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
        assertTrue(
            secondRepository.submitReceipt(
                reservation.id,
                InMemorySportConnectRepository.DEMO_EMAIL,
                "content://receipts/demo"
            )
        )
        assertEquals(
            1,
            secondRepository.getPendingReceiptReviews(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
            ).size
        )
        assertTrue(
            secondRepository.reviewReceipt(
                reservation.id,
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                approved = true,
                reason = ""
            )
        )
        val approvedReservation = secondRepository
            .getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
        assertTrue(!approvedReservation.passToken.isNullOrBlank())
        val profile = secondRepository.authenticate(
            InMemorySportConnectRepository.DEMO_EMAIL,
            InMemorySportConnectRepository.DEMO_PASSWORD
        )
        assertEquals(UserRole.ATHLETE, profile?.role)
        assertEquals(
            listOf(SportProfile("Fútbol 7", SportLevel.INTERMEDIATE)),
            profile?.sports
        )
        val updatedAthlete = requireNotNull(profile).copy(
            firstName = "Perfil actualizado",
            role = UserRole.VENUE_ADMIN,
            sports = listOf(SportProfile("Tenis", SportLevel.ADVANCED))
        )
        assertTrue(secondRepository.updateProfile(updatedAthlete))
        val reloadedProfile = RoomSportConnectRepository(database)
            .getProfile(InMemorySportConnectRepository.DEMO_EMAIL)
        assertEquals("Perfil actualizado", reloadedProfile?.firstName)
        assertEquals(UserRole.ATHLETE, reloadedProfile?.role)
        assertEquals(
            listOf(SportProfile("Tenis", SportLevel.ADVANCED)),
            reloadedProfile?.sports
        )

        val adminProfile = secondRepository.authenticate(
            InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
            InMemorySportConnectRepository.DEMO_ADMIN_PASSWORD
        )
        assertEquals(UserRole.VENUE_ADMIN, adminProfile?.role)
    }

    @Test
    fun workshopEnrollmentPersistsAndEnforcesSessionCapacity() = runBlocking {
        val clock = Clock.fixed(Instant.parse("2030-04-07T12:00:00Z"), ZoneOffset.UTC)
        val repository = RoomSportConnectRepository(database, clock = clock)
        val sessionDate = LocalDate.of(2030, 4, 20)
        val draft = WorkshopSessionDraft(
            workshopName = "Taller de cupo único",
            sport = "Fútbol 7",
            description = "Prueba de capacidad local.",
            level = "Inicial",
            requirements = "",
            instructor = "Demo",
            courtName = "Cancha Sintética N.° 2",
            date = sessionDate,
            startMinutes = 10 * 60,
            endMinutes = 11 * 60,
            capacity = 1,
            pricePEN = 0
        )
        assertTrue(
            repository.createWorkshopSession(
                draft,
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
            )
        )
        val session = repository.getWorkshopSessions().first {
            it.workshop.name == draft.workshopName
        }
        assertTrue(
            repository.registerAthlete(
                AthleteRegistration(
                    firstName = "Segunda",
                    lastName = "Deportista",
                    document = "12345678",
                    phone = "900000003",
                    email = "segunda@example.com",
                    district = "Lima",
                    password = "Sport123",
                    confirmation = "Sport123",
                    termsAccepted = true
                )
            )
        )
        assertTrue(
            repository.enrollWorkshopSession(
                session.id,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertFalse(repository.enrollWorkshopSession(session.id, "segunda@example.com"))
        assertEquals(0, repository.getWorkshopSessions().first { it.id == session.id }.availableSeats)

        val enrollment = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL)
            .single()
        assertTrue(
            repository.cancelReservation(
                enrollment.id,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertTrue(repository.enrollWorkshopSession(session.id, "segunda@example.com"))
        assertEquals(0, repository.getWorkshopSessions().first { it.id == session.id }.availableSeats)
    }

    @Test
    fun workshopSessionBlocksConflictingCourtReservation() = runBlocking {
        val clock = Clock.fixed(Instant.parse("2030-04-07T12:00:00Z"), ZoneOffset.UTC)
        val repository = RoomSportConnectRepository(database, clock = clock)
        val session = repository.getWorkshopSessions().first()
        val court = repository.getCourts().first { it.name == session.courtName }
        val slot = court.scheduleByDay.values.flatten().first {
            it.startMinutes == session.startMinutes && it.endMinutes == session.endMinutes
        }

        assertFalse(
            repository.requestReservation(
                ReservationRequest(court, "Hoy", session.date, slot),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
    }

    @Test
    fun communityGameMembershipPersistsAndReservationCancellationCancelsGame() = runBlocking {
        val clock = Clock.fixed(Instant.parse("2030-04-07T12:00:00Z"), ZoneOffset.UTC)
        val repository = RoomSportConnectRepository(database, clock = clock)
        val court = repository.getCourts().single { it.hourlyPricePEN == 0 }
        val slot = court.scheduleByDay.getValue("Hoy").first()
        val request = ReservationRequest(court, "Hoy", LocalDate.of(2030, 4, 20), slot)
        assertTrue(repository.requestReservation(request, InMemorySportConnectRepository.DEMO_EMAIL))
        val reservation = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
        assertTrue(
            repository.registerAthlete(
                AthleteRegistration(
                    firstName = "Jugador",
                    lastName = "Invitado",
                    document = "12345678",
                    phone = "900000003",
                    email = "jugador@example.com",
                    district = "Lima",
                    password = "Sport123",
                    confirmation = "Sport123",
                    termsAccepted = true
                )
            )
        )
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Partida instrumentada.",
                    confirmedFriends = 2,
                    openSlots = 1,
                    contributionPEN = 5
                ),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val game = repository.getOpenCommunityGames().single()
        assertTrue(repository.joinCommunityGame(game.id, "jugador@example.com"))
        assertFalse(repository.joinCommunityGame(game.id, "jugador@example.com"))
        assertEquals(
            0,
            repository.getOpenCommunityGames().single().availablePlaces
        )
        assertTrue(repository.leaveCommunityGame(game.id, "jugador@example.com"))
        assertEquals(
            GameMembershipStatus.LEFT,
            repository.getMyCommunityGames("jugador@example.com").single().membershipStatus
        )
        assertTrue(repository.joinCommunityGame(game.id, "jugador@example.com"))

        assertTrue(
            repository.cancelReservation(
                reservation.id,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val cancelledGame = repository.getMyCommunityGames("jugador@example.com").single()
        assertEquals(CommunityGameStatus.CANCELLED, cancelledGame.status)
        assertEquals(GameMembershipStatus.CANCELLED, cancelledGame.membershipStatus)
        assertTrue(repository.getOpenCommunityGames().isEmpty())
    }

    @Test
    fun qrCheckInValidatesVenueAndPersistsAttendanceOnce() = runBlocking {
        val clock = MutableClock(Instant.parse("2030-04-07T12:00:00Z"))
        val repository = RoomSportConnectRepository(database, clock = clock)
        val court = repository.getCourts().single { it.hourlyPricePEN == 0 }
        val date = LocalDate.of(2030, 4, 20)
        val slot = court.scheduleByDay.getValue("Hoy").first()
        assertTrue(
            repository.requestReservation(
                ReservationRequest(court, "Hoy", date, slot),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val reservation = repository.getMyReservations(
            InMemorySportConnectRepository.DEMO_EMAIL
        ).single()
        val start = date.atStartOfDay()
            .plusMinutes(slot.startMinutes.toLong())
            .atZone(ZoneId.of("America/Lima"))
            .toInstant()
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
                court.venue,
                reservation.passToken.orEmpty()
            )
        )
        assertFalse(
            repository.checkInWithPass(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                court.venue,
                reservation.passToken.orEmpty()
            )
        )
        val attendee = repository.getAdminAgenda(
            InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
        ).single().attendees.single()
        assertEquals(AttendanceStatus.PRESENT, attendee.attendanceStatus)
        assertEquals(
            "CHECK_IN_QR",
            repository.getAttendanceAudit(InMemorySportConnectRepository.DEMO_ADMIN_EMAIL)
                .single().action
        )
    }

    @Test
    fun adminCancellationPersistsReasonAndInvalidatesLinkedPasses() = runBlocking {
        val clock = MutableClock(Instant.parse("2030-04-07T12:00:00Z"))
        val repository = RoomSportConnectRepository(database, clock = clock)
        val court = repository.getCourts().single { it.hourlyPricePEN == 0 }
        val date = LocalDate.of(2030, 4, 20)
        val slot = court.scheduleByDay.getValue("Hoy").first()
        assertTrue(
            repository.requestReservation(
                ReservationRequest(court, "Hoy", date, slot),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        val reservation = repository.getMyReservations(
            InMemorySportConnectRepository.DEMO_EMAIL
        ).single()
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Cancelación administrativa instrumentada.",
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
                "Cierre por mantenimiento"
            )
        )
        val cancelled = repository.getMyReservations(
            InMemorySportConnectRepository.DEMO_EMAIL
        ).single()
        assertEquals("Cierre por mantenimiento", cancelled.cancellationReason)
        assertEquals(null, cancelled.passToken)
        assertEquals(
            CommunityGameStatus.CANCELLED,
            repository.getMyCommunityGames(InMemorySportConnectRepository.DEMO_EMAIL)
                .single().status
        )
    }

    @Test
    fun spaceBlockPersistsCancelsReservationAndGuardsNewRequests() = runBlocking {
        val clock = Clock.fixed(Instant.parse("2030-04-07T12:00:00Z"), ZoneOffset.UTC)
        val repository = RoomSportConnectRepository(database, clock = clock)
        val court = repository.getCourts().first { it.hourlyPricePEN == 0 }
        val slot = court.scheduleByDay.values.flatten().first {
            it.availability == SlotAvailability.AVAILABLE
        }
        val date = LocalDate.of(2030, 5, 1)
        val request = ReservationRequest(court, "Hoy", date, slot)
        assertTrue(repository.requestReservation(request, InMemorySportConnectRepository.DEMO_EMAIL))
        val reservation = repository.getMyReservations(
            InMemorySportConnectRepository.DEMO_EMAIL
        ).single()
        val draft = SpaceBlockDraft(
            courtName = court.name,
            date = date,
            startMinutes = slot.startMinutes,
            endMinutes = slot.endMinutes,
            reason = "Mantenimiento instrumentado"
        )

        assertTrue(
            repository.createSpaceBlock(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                draft
            )
        )
        val persistedRepository = RoomSportConnectRepository(database, clock = clock)
        assertEquals(
            ReservationStatus.CANCELLED,
            persistedRepository.getMyReservations(
                InMemorySportConnectRepository.DEMO_EMAIL
            ).single().status
        )
        val block = persistedRepository.getSpaceBlocks(
            InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
        ).single()
        assertTrue(
            persistedRepository.getCourts().single { it.name == court.name }
                .blockedIntervals.any { it.id == block.id }
        )
        assertFalse(
            persistedRepository.requestReservation(
                request,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertTrue(
            persistedRepository.removeSpaceBlock(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                block.id,
                "Trabajo finalizado"
            )
        )
        assertTrue(
            persistedRepository.requestReservation(
                request,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
    }

    @Test
    fun capacityUpdateKeepsExistingCommitmentsAndRestrictsGameJoins() = runBlocking {
        val clock = Clock.fixed(Instant.parse("2030-04-07T12:00:00Z"), ZoneOffset.UTC)
        val repository = RoomSportConnectRepository(database, clock = clock)
        val court = repository.getCourts().first { it.hourlyPricePEN == 0 }
        val slot = court.scheduleByDay.values.flatten().first {
            it.availability == SlotAvailability.AVAILABLE
        }
        val request = ReservationRequest(court, "Hoy", LocalDate.of(2030, 5, 1), slot)
        assertTrue(repository.requestReservation(request, InMemorySportConnectRepository.DEMO_EMAIL))
        val reservation = repository.getMyReservations(
            InMemorySportConnectRepository.DEMO_EMAIL
        ).single()
        assertTrue(
            repository.registerAthlete(
                AthleteRegistration(
                    firstName = "Jugador",
                    lastName = "Capacidad",
                    document = "12345679",
                    phone = "900000004",
                    email = "capacidad-room@example.com",
                    district = "Lima",
                    password = "Sport123",
                    confirmation = "Sport123",
                    termsAccepted = true
                )
            )
        )
        assertTrue(
            repository.createCommunityGame(
                CommunityGameDraft(
                    reservationId = reservation.id,
                    level = "Inicial",
                    description = "Capacidad dinámica",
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
                court.name,
                1
            )
        )
        assertTrue(
            repository.updateCourtCapacity(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                court.name,
                2
            )
        )
        assertEquals(0, repository.getOpenCommunityGames().single().availablePlaces)
        assertFalse(repository.joinCommunityGame(game.id, "capacidad-room@example.com"))
    }

    private class MutableClock(private var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
        fun set(value: Instant) {
            current = value
        }
    }
}
