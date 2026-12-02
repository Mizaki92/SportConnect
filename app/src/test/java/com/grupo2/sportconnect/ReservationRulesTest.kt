package com.grupo2.sportconnect

import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.SlotAvailability
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.usecase.IsReservationAvailableUseCase
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReservationRulesTest {
    private val today = LocalDate.of(2026, 11, 4)
    private val court = runBlocking { InMemorySportConnectRepository().getCourts().first() }
    private val availableSlot = court.scheduleByDay.getValue("Hoy").first()
    private val request = ReservationRequest(court, "Hoy", today, availableSlot)
    private val isReservationAvailable = IsReservationAvailableUseCase()

    @Test
    fun availableSlotCanBeRequestedWhenThereIsNoConflict() {
        assertTrue(isReservationAvailable(request, emptyList()))
    }

    @Test
    fun occupiedOrReservedSlotsCannotBeRequested() {
        val unavailable = court.scheduleByDay.getValue("Hoy")
            .first { it.availability != SlotAvailability.AVAILABLE }
        val unavailableRequest = request.copy(slot = unavailable)

        assertFalse(isReservationAvailable(unavailableRequest, emptyList()))
    }

    @Test
    fun reservationOnAnotherCourtDoesNotBlockTheSlot() {
        val existingReservation = Reservation(
            courtName = "Cancha anterior",
            date = today,
            startMinutes = availableSlot.startMinutes,
            endMinutes = availableSlot.endMinutes,
            amountPEN = 25,
            status = ReservationStatus.PENDING_RECEIPT
        )

        assertTrue(isReservationAvailable(request, listOf(existingReservation)))
    }

    @Test
    fun activeOverlappingReservationOnSameCourtBlocksTheSlot() {
        val activeStatuses = listOf(
            ReservationStatus.PENDING_RECEIPT,
            ReservationStatus.IN_REVIEW,
            ReservationStatus.CONFIRMED
        )
        activeStatuses.forEach { status ->
            val existingReservation = Reservation(
                courtName = court.name,
                date = today,
                startMinutes = availableSlot.startMinutes,
                endMinutes = availableSlot.endMinutes,
                amountPEN = 40,
                status = status
            )

            assertFalse(isReservationAvailable(request, listOf(existingReservation)))
        }
    }

    @Test
    fun rejectedReservationDoesNotBlockTheSlot() {
        val rejectedReservation = Reservation(
            courtName = court.name,
            date = today,
            startMinutes = availableSlot.startMinutes,
            endMinutes = availableSlot.endMinutes,
            amountPEN = 40,
            status = ReservationStatus.REJECTED
        )

        assertTrue(isReservationAvailable(request, listOf(rejectedReservation)))
    }

    @Test
    fun reservationOnAnotherDateDoesNotBlockTheSlot() {
        val existingReservation = Reservation(
            courtName = court.name,
            date = today.plusDays(1),
            startMinutes = availableSlot.startMinutes,
            endMinutes = availableSlot.endMinutes,
            amountPEN = 40,
            status = ReservationStatus.PENDING_RECEIPT
        )

        assertTrue(isReservationAvailable(request, listOf(existingReservation)))
    }

    @Test
    fun inMemoryRepositoryPersistsReservationAndRejectsDuplicateRequest() = runBlocking {
        val repository = InMemorySportConnectRepository(clock = TestClock(TEST_INSTANT))
        val court = repository.getCourts().first()
        val slot = court.scheduleByDay.getValue("Hoy").first()
        val reservationRequest = ReservationRequest(court, "Hoy", today, slot)

        assertTrue(
            repository.requestReservation(
                reservationRequest,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertFalse(
            repository.requestReservation(
                reservationRequest,
                InMemorySportConnectRepository.DEMO_EMAIL
            )
        )
        assertEquals(1, repository.getReservations().size)
    }

    @Test
    fun receiptApprovalCreatesPassAndRejectsBlankReason() = runBlocking {
        val repository = InMemorySportConnectRepository(clock = TestClock(TEST_INSTANT))
        val court = repository.getCourts().first()
        val request = ReservationRequest(court, "Hoy", today, court.scheduleByDay.getValue("Hoy").first())
        assertTrue(repository.requestReservation(request, InMemorySportConnectRepository.DEMO_EMAIL))
        val reservation = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()

        assertTrue(
            repository.submitReceipt(
                reservation.id,
                InMemorySportConnectRepository.DEMO_EMAIL,
                "content://receipts/example"
            )
        )
        assertEquals(
            ReservationStatus.IN_REVIEW,
            repository.getPendingReceiptReviews(InMemorySportConnectRepository.DEMO_ADMIN_EMAIL)
                .single().status
        )
        assertFalse(
            repository.reviewReceipt(
                reservation.id,
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                approved = false,
                reason = " "
            )
        )
        assertTrue(
            repository.reviewReceipt(
                reservation.id,
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                approved = true,
                reason = ""
            )
        )
        val confirmed = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
        assertEquals(ReservationStatus.CONFIRMED, confirmed.status)
        assertTrue(!confirmed.passToken.isNullOrBlank())
    }

    @Test
    fun pendingReceiptExpiresAndReleasesItsSlot() = runBlocking {
        val clock = TestClock(TEST_INSTANT)
        val repository = InMemorySportConnectRepository(clock = clock)
        val court = repository.getCourts().first()
        val request = ReservationRequest(court, "Hoy", today, court.scheduleByDay.getValue("Hoy").first())
        assertTrue(repository.requestReservation(request, InMemorySportConnectRepository.DEMO_EMAIL))
        clock.advance(Duration.ofMinutes(31))

        assertEquals(
            ReservationStatus.EXPIRED,
            repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single().status
        )
        assertTrue(repository.requestReservation(request, InMemorySportConnectRepository.DEMO_EMAIL))
    }

    @Test
    fun receiptReviewRequiresAdminRole() = runBlocking {
        val repository = InMemorySportConnectRepository(clock = TestClock(TEST_INSTANT))

        try {
            repository.getPendingReceiptReviews(InMemorySportConnectRepository.DEMO_EMAIL)
            throw AssertionError("Expected repository to reject an athlete account")
        } catch (_: RepositoryException) {
            // Expected authorization failure.
        }
    }

    @Test
    fun cancellationWithinTwoHoursIsMarkedLate() = runBlocking {
        val clock = TestClock(Instant.parse("2026-11-04T19:01:00Z"))
        val repository = InMemorySportConnectRepository(clock = clock)
        val court = repository.getCourts().first()
        val request = ReservationRequest(court, "Hoy", today, court.scheduleByDay.getValue("Hoy").first())
        assertTrue(repository.requestReservation(request, InMemorySportConnectRepository.DEMO_EMAIL))
        val reservation = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()

        assertTrue(repository.cancelReservation(reservation.id, InMemorySportConnectRepository.DEMO_EMAIL))
        val cancelled = repository.getMyReservations(InMemorySportConnectRepository.DEMO_EMAIL).single()
        assertEquals(ReservationStatus.CANCELLED, cancelled.status)
        assertTrue(cancelled.cancellationLate)
    }

    private class TestClock(private var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
        fun advance(duration: Duration) {
            current = current.plus(duration)
        }
    }

    private companion object {
        val TEST_INSTANT: Instant = Instant.parse("2026-11-03T12:00:00Z")
    }
}
