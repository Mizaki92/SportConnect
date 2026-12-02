package com.grupo2.sportconnect.domain.usecase

import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.SlotAvailability
import com.grupo2.sportconnect.domain.repository.CourtRepository

class GetCourtsUseCase(private val repository: CourtRepository) {
    suspend operator fun invoke(): List<Court> = repository.getCourts()
}

class GetReservationsUseCase(private val repository: CourtRepository) {
    suspend operator fun invoke(): List<Reservation> = repository.getReservations()
}

class GetMyReservationsUseCase(private val repository: CourtRepository) {
    suspend operator fun invoke(ownerEmail: String): List<Reservation> =
        repository.getMyReservations(ownerEmail)
}

class GetPendingReceiptReviewsUseCase(private val repository: CourtRepository) {
    suspend operator fun invoke(adminEmail: String): List<Reservation> =
        repository.getPendingReceiptReviews(adminEmail)
}

class SearchCourtsUseCase {
    operator fun invoke(
        courts: List<Court>,
        query: String,
        sport: String,
        day: String
    ): List<Court> {
        val normalizedQuery = query.trim()
        return courts.filter { court ->
            val matchesQuery = normalizedQuery.isEmpty() ||
                listOf(court.name, court.venue, court.address, court.sport)
                    .any { it.contains(normalizedQuery, ignoreCase = true) }
            val matchesSport = sport == "Todos" || court.sport == sport
            val matchesDay = court.availableDays.contains(day)
            matchesQuery && matchesSport && matchesDay
        }
    }
}

class IsReservationAvailableUseCase {
    operator fun invoke(
        request: ReservationRequest,
        reservations: List<Reservation>
    ): Boolean {
        val stillAvailable = request.court.scheduleByDay[request.scheduleKey]
            .orEmpty()
            .any { slot ->
                slot.startMinutes == request.slot.startMinutes &&
                    slot.endMinutes == request.slot.endMinutes &&
                    slot.availability == SlotAvailability.AVAILABLE
            }
        val hasOverlappingReservation = reservations.any { reservation ->
                reservation.courtName == request.court.name &&
                    reservation.status in setOf(
                        ReservationStatus.PENDING_RECEIPT,
                        ReservationStatus.IN_REVIEW,
                        ReservationStatus.CONFIRMED
                    ) &&
                    reservation.date == request.date &&
                reservation.startMinutes < request.slot.endMinutes &&
                request.slot.startMinutes < reservation.endMinutes
        }
        val hasOverlappingBlock = request.court.blockedIntervals.any { block ->
            block.isActive &&
                block.date == request.date &&
                block.startMinutes < request.slot.endMinutes &&
                request.slot.startMinutes < block.endMinutes
        }
        return stillAvailable && !hasOverlappingReservation && !hasOverlappingBlock
    }
}

class RequestReservationUseCase(private val repository: CourtRepository) {
    suspend operator fun invoke(request: ReservationRequest, ownerEmail: String): Boolean =
        repository.requestReservation(request, ownerEmail)
}

class SubmitReservationReceiptUseCase(private val repository: CourtRepository) {
    suspend operator fun invoke(
        reservationId: Long,
        ownerEmail: String,
        receiptUri: String
    ): Boolean {
        if (reservationId <= 0 || ownerEmail.isBlank() || !receiptUri.startsWith("content://")) {
            return false
        }
        return repository.submitReceipt(reservationId, ownerEmail, receiptUri)
    }
}

class CancelReservationUseCase(private val repository: CourtRepository) {
    suspend operator fun invoke(reservationId: Long, ownerEmail: String): Boolean =
        reservationId > 0 && ownerEmail.isNotBlank() &&
            repository.cancelReservation(reservationId, ownerEmail)
}

class ReviewReservationReceiptUseCase(private val repository: CourtRepository) {
    suspend operator fun invoke(
        reservationId: Long,
        reviewerEmail: String,
        approved: Boolean,
        reason: String
    ): Boolean {
        if (reservationId <= 0 || reviewerEmail.isBlank() || (!approved && reason.isBlank())) {
            return false
        }
        return repository.reviewReceipt(
            reservationId,
            reviewerEmail,
            approved,
            reason.trim()
        )
    }
}
