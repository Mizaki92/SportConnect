package com.grupo2.sportconnect.data.repository

import com.grupo2.sportconnect.data.remote.SportConnectApiService
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.CommunityGame
import com.grupo2.sportconnect.domain.model.CommunityGameDraft
import com.grupo2.sportconnect.domain.model.PasswordRecoveryRequest
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft
import com.grupo2.sportconnect.domain.repository.AuthRepository
import com.grupo2.sportconnect.domain.repository.CourtRepository
import com.grupo2.sportconnect.domain.repository.CommunityGameRepository
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.repository.WorkshopRepository

class ApiCourtRepository(
    private val apiService: SportConnectApiService
) : CourtRepository, WorkshopRepository, CommunityGameRepository {
    override suspend fun getCourts(): List<Court> = apiService.getCourts()
    override suspend fun getReservations(): List<Reservation> = apiService.getReservations()
    override suspend fun getMyReservations(ownerEmail: String): List<Reservation> =
        getReservations().filter { it.ownerEmail.equals(ownerEmail.trim(), ignoreCase = true) }

    override suspend fun getPendingReceiptReviews(adminEmail: String): List<Reservation> =
        throw RepositoryException("La revisión de comprobantes requiere soporte del servicio remoto.")

    override suspend fun requestReservation(
        request: ReservationRequest,
        ownerEmail: String
    ): Boolean =
        apiService.requestReservation(request, ownerEmail)

    override suspend fun submitReceipt(
        reservationId: Long,
        ownerEmail: String,
        receiptUri: String
    ): Boolean =
        throw RepositoryException("El envío de comprobantes requiere soporte del servicio remoto.")

    override suspend fun cancelReservation(reservationId: Long, ownerEmail: String): Boolean =
        throw RepositoryException("La cancelación requiere soporte del servicio remoto.")

    override suspend fun reviewReceipt(
        reservationId: Long,
        reviewerEmail: String,
        approved: Boolean,
        reason: String
    ): Boolean =
        throw RepositoryException("La revisión de comprobantes requiere soporte del servicio remoto.")

    override suspend fun getWorkshopSessions(): List<WorkshopSession> =
        throw RepositoryException("Los talleres requieren soporte del servicio remoto.")

    override suspend fun createWorkshopSession(
        draft: WorkshopSessionDraft,
        adminEmail: String
    ): Boolean =
        throw RepositoryException("La creación de talleres requiere soporte del servicio remoto.")

    override suspend fun enrollWorkshopSession(sessionId: Long, ownerEmail: String): Boolean =
        throw RepositoryException("La inscripción en talleres requiere soporte del servicio remoto.")

    override suspend fun closeWorkshopSession(sessionId: Long, adminEmail: String): Boolean =
        throw RepositoryException("La gestión de talleres requiere soporte del servicio remoto.")

    override suspend fun getOpenCommunityGames(): List<CommunityGame> =
        throw RepositoryException("Busco Equipo requiere soporte del servicio remoto.")

    override suspend fun getMyCommunityGames(email: String): List<CommunityGame> =
        throw RepositoryException("Mis partidas requieren soporte del servicio remoto.")

    override suspend fun createCommunityGame(
        draft: CommunityGameDraft,
        organizerEmail: String
    ): Boolean =
        throw RepositoryException("La publicación de partidas requiere soporte del servicio remoto.")

    override suspend fun joinCommunityGame(gameId: Long, email: String): Boolean =
        throw RepositoryException("La inscripción en partidas requiere soporte del servicio remoto.")

    override suspend fun leaveCommunityGame(gameId: Long, email: String): Boolean =
        throw RepositoryException("La salida de partidas requiere soporte del servicio remoto.")

    override suspend fun closeCommunityGame(gameId: Long, organizerEmail: String): Boolean =
        throw RepositoryException("La gestión de partidas requiere soporte del servicio remoto.")
}

class ApiAuthRepository(
    private val apiService: SportConnectApiService
) : AuthRepository {
    override suspend fun authenticate(email: String, password: String): UserProfile? =
        apiService.authenticate(email, password)

    override suspend fun registerAthlete(registration: AthleteRegistration): Boolean =
        apiService.registerAthlete(registration)

    override suspend fun getProfile(email: String): UserProfile? =
        apiService.getProfile(email)

    override suspend fun updateProfile(profile: UserProfile): Boolean =
        apiService.updateProfile(profile)

    override suspend fun requestPasswordRecovery(request: PasswordRecoveryRequest) {
        apiService.requestPasswordRecovery(request)
    }
}
