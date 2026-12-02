package com.grupo2.sportconnect.data.repository

import com.grupo2.sportconnect.data.remote.SportConnectApiService
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.AdminAgendaItem
import com.grupo2.sportconnect.domain.model.AttendanceAuditEntry
import com.grupo2.sportconnect.domain.model.AttendanceStatus
import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.CommunityGame
import com.grupo2.sportconnect.domain.model.CommunityGameDraft
import com.grupo2.sportconnect.domain.model.PasswordRecoveryRequest
import com.grupo2.sportconnect.domain.model.ParticipationStatus
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.SpaceBlock
import com.grupo2.sportconnect.domain.model.SpaceBlockDraft
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft
import com.grupo2.sportconnect.domain.repository.AuthRepository
import com.grupo2.sportconnect.domain.repository.CourtRepository
import com.grupo2.sportconnect.domain.repository.CommunityGameRepository
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.repository.ParticipationRestrictionRepository
import com.grupo2.sportconnect.domain.repository.WorkshopRepository
import com.grupo2.sportconnect.domain.repository.VenueAdminRepository

class ApiCourtRepository(
    private val apiService: SportConnectApiService
) : CourtRepository, WorkshopRepository, CommunityGameRepository, VenueAdminRepository,
    ParticipationRestrictionRepository {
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

    override suspend fun getAdminAgenda(adminEmail: String): List<AdminAgendaItem> =
        throw RepositoryException("La agenda administrativa requiere soporte del servicio remoto.")

    override suspend fun getAdminWorkshopSessions(adminEmail: String): List<WorkshopSession> =
        throw RepositoryException("La agenda de talleres requiere soporte del servicio remoto.")

    override suspend fun getAttendanceAudit(adminEmail: String): List<AttendanceAuditEntry> =
        throw RepositoryException("El historial de asistencia requiere soporte del servicio remoto.")

    override suspend fun checkInWithPass(adminEmail: String, venue: String, token: String): Boolean =
        throw RepositoryException("La validación de pases requiere soporte del servicio remoto.")

    override suspend fun recordManualAttendance(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        reason: String
    ): Boolean =
        throw RepositoryException("El registro de asistencia requiere soporte del servicio remoto.")

    override suspend fun correctAttendance(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        status: AttendanceStatus,
        reason: String
    ): Boolean =
        throw RepositoryException("La corrección de asistencia requiere soporte del servicio remoto.")

    override suspend fun closeAttendance(adminEmail: String, reservationId: Long): Boolean =
        throw RepositoryException("El cierre de asistencia requiere soporte del servicio remoto.")

    override suspend fun closeWorkshopAttendance(adminEmail: String, sessionId: Long): Boolean =
        throw RepositoryException("El cierre de asistencia requiere soporte del servicio remoto.")

    override suspend fun cancelReservationByAdmin(
        adminEmail: String,
        reservationId: Long,
        reason: String
    ): Boolean =
        throw RepositoryException("La cancelación administrativa requiere soporte del servicio remoto.")

    override suspend fun cancelWorkshopSessionByAdmin(
        adminEmail: String,
        sessionId: Long,
        reason: String
    ): Boolean =
        throw RepositoryException("La cancelación de sesiones requiere soporte del servicio remoto.")

    override suspend fun getSpaceBlocks(adminEmail: String): List<SpaceBlock> =
        throw RepositoryException("La gestión de bloqueos requiere soporte del servicio remoto.")

    override suspend fun createSpaceBlock(
        adminEmail: String,
        draft: SpaceBlockDraft
    ): Boolean =
        throw RepositoryException("La gestión de bloqueos requiere soporte del servicio remoto.")

    override suspend fun removeSpaceBlock(
        adminEmail: String,
        blockId: Long,
        reason: String
    ): Boolean =
        throw RepositoryException("La gestión de bloqueos requiere soporte del servicio remoto.")

    override suspend fun updateCourtCapacity(
        adminEmail: String,
        courtName: String,
        capacity: Int
    ): Boolean =
        throw RepositoryException("La gestión de capacidad requiere soporte del servicio remoto.")

    override suspend fun getParticipationStatus(email: String): ParticipationStatus =
        throw RepositoryException("Las inasistencias requieren soporte del servicio remoto.")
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
