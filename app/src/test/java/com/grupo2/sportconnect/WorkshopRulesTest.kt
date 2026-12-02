package com.grupo2.sportconnect

import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft
import com.grupo2.sportconnect.domain.model.WorkshopSessionStatus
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

class WorkshopRulesTest {
    @Test
    fun enrollmentIsUniqueAndReleasedSeatCanBeClaimed() = runBlocking {
        val repository = newRepository()
        val draft = draft(
            name = "Taller de cupo único",
            date = TEST_DATE.plusDays(10),
            capacity = 1
        )
        assertTrue(
            repository.createWorkshopSession(
                draft,
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
            )
        )
        val session = repository.getWorkshopSessions().first { it.workshop.name == draft.workshopName }
        assertTrue(repository.enrollWorkshopSession(session.id, InMemorySportConnectRepository.DEMO_EMAIL))
        assertFalse(repository.enrollWorkshopSession(session.id, InMemorySportConnectRepository.DEMO_EMAIL))
        assertEquals(0, repository.getWorkshopSessions().first { it.id == session.id }.availableSeats)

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
        assertFalse(repository.enrollWorkshopSession(session.id, "segunda@example.com"))
        val enrollment = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
        assertTrue(repository.cancelReservation(enrollment.id, InMemorySportConnectRepository.DEMO_EMAIL))
        assertTrue(repository.enrollWorkshopSession(session.id, "segunda@example.com"))
        assertEquals(0, repository.getWorkshopSessions().first { it.id == session.id }.availableSeats)
    }

    @Test
    fun paidWorkshopEnrollmentUsesTheReceiptAndReviewLifecycle() = runBlocking {
        val repository = newRepository()
        val session = repository.getWorkshopSessions().first { it.workshop.pricePEN > 0 }

        assertTrue(repository.enrollWorkshopSession(session.id, InMemorySportConnectRepository.DEMO_EMAIL))
        val enrollment = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
        assertEquals(ReservationStatus.PENDING_RECEIPT, enrollment.status)
        assertTrue(
            repository.submitReceipt(
                enrollment.id,
                InMemorySportConnectRepository.DEMO_EMAIL,
                "content://receipts/workshop"
            )
        )
        assertTrue(
            repository.reviewReceipt(
                enrollment.id,
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                approved = true,
                reason = ""
            )
        )
        assertEquals(
            ReservationStatus.CONFIRMED,
            repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single().status
        )
    }

    @Test
    fun workshopAndCourtCannotOccupyTheSameSpaceAndTime() = runBlocking {
        val repository = newRepository()
        val session = repository.getWorkshopSessions().first()
        val court = repository.getCourts().first { it.name == session.courtName }
        val slot = court.scheduleByDay.values.flatten().first {
            it.startMinutes == session.startMinutes && it.endMinutes == session.endMinutes
        }

        assertFalse(
            repository.requestReservation(
                com.grupo2.sportconnect.domain.model.ReservationRequest(
                    court,
                    "Hoy",
                    session.date,
                    slot
                ),
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertFalse(
            repository.createWorkshopSession(
                draft(
                    name = "Conflicto",
                    date = session.date,
                    startMinutes = session.startMinutes,
                    endMinutes = session.endMinutes,
                    courtName = session.courtName
                ),
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
            )
        )
    }

    @Test
    fun onlyAdministratorsCanCreateOrCloseSessions() = runBlocking {
        val repository = newRepository()
        val draft = draft(name = "Sesión administrada", date = TEST_DATE.plusDays(10))

        try {
            repository.createWorkshopSession(draft, InMemorySportConnectRepository.DEMO_EMAIL)
            throw AssertionError("Expected an authorization failure")
        } catch (_: RepositoryException) {
            assertTrue(
                repository.createWorkshopSession(
                    draft,
                    InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
                )
            )
        }
        val session = repository.getWorkshopSessions().first { it.workshop.name == draft.workshopName }
        assertTrue(
            repository.closeWorkshopSession(
                session.id,
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL
            )
        )
        assertEquals(
            WorkshopSessionStatus.CLOSED,
            repository.getWorkshopSessions().first { it.id == session.id }.status
        )
        assertFalse(repository.enrollWorkshopSession(session.id, InMemorySportConnectRepository.DEMO_EMAIL))
    }

    private fun newRepository() =
        InMemorySportConnectRepository(clock = TestClock(TEST_INSTANT))

    private fun draft(
        name: String,
        date: LocalDate,
        startMinutes: Int = 10 * 60,
        endMinutes: Int = 11 * 60,
        capacity: Int = 8,
        courtName: String = "Cancha Sintética N.° 2"
    ) = WorkshopSessionDraft(
        workshopName = name,
        sport = "Fútbol 7",
        description = "Sesión de prueba de cupos.",
        level = "Inicial",
        requirements = "",
        instructor = "",
        courtName = courtName,
        date = date,
        startMinutes = startMinutes,
        endMinutes = endMinutes,
        capacity = capacity,
        pricePEN = 0
    )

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
