package com.grupo2.sportconnect.domain.repository

import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationRequest

interface CourtRepository {
    suspend fun getCourts(): List<Court>
    suspend fun getReservations(): List<Reservation>
    suspend fun getMyReservations(ownerEmail: String): List<Reservation>
    suspend fun getPendingReceiptReviews(adminEmail: String): List<Reservation>
    suspend fun requestReservation(request: ReservationRequest, ownerEmail: String): Boolean
    suspend fun submitReceipt(reservationId: Long, ownerEmail: String, receiptUri: String): Boolean
    suspend fun cancelReservation(reservationId: Long, ownerEmail: String): Boolean
    suspend fun reviewReceipt(
        reservationId: Long,
        reviewerEmail: String,
        approved: Boolean,
        reason: String
    ): Boolean
}
