package com.grupo2.sportconnect.domain.usecase

import com.grupo2.sportconnect.domain.model.AdminAgendaItem
import com.grupo2.sportconnect.domain.model.AttendanceAuditEntry
import com.grupo2.sportconnect.domain.model.AttendanceStatus
import com.grupo2.sportconnect.domain.model.SpaceBlock
import com.grupo2.sportconnect.domain.model.SpaceBlockDraft
import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.repository.VenueAdminRepository

class GetAdminAgendaUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String): List<AdminAgendaItem> =
        repository.getAdminAgenda(adminEmail)
}

class GetAdminWorkshopSessionsUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String): List<WorkshopSession> =
        repository.getAdminWorkshopSessions(adminEmail)
}

class GetAttendanceAuditUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String): List<AttendanceAuditEntry> =
        repository.getAttendanceAudit(adminEmail)
}

class CheckInWithPassUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String, venue: String, token: String): Boolean =
        adminEmail.isNotBlank() && venue.isNotBlank() && token.isNotBlank() &&
            repository.checkInWithPass(adminEmail, venue.trim(), token.trim())
}

class RecordManualAttendanceUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        reason: String
    ): Boolean =
        adminEmail.isNotBlank() && reservationId > 0 &&
            attendeeEmail.isNotBlank() && reason.isNotBlank() &&
            repository.recordManualAttendance(
                adminEmail,
                reservationId,
                attendeeEmail.trim().lowercase(),
                reason.trim()
            )
}

class CorrectAttendanceUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        status: AttendanceStatus,
        reason: String
    ): Boolean =
        adminEmail.isNotBlank() && reservationId > 0 &&
            attendeeEmail.isNotBlank() && reason.isNotBlank() &&
            repository.correctAttendance(
                adminEmail,
                reservationId,
                attendeeEmail.trim().lowercase(),
                status,
                reason.trim()
            )
}

class CloseAttendanceUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String, reservationId: Long): Boolean =
        adminEmail.isNotBlank() && reservationId > 0 &&
            repository.closeAttendance(adminEmail, reservationId)
}

class CloseWorkshopAttendanceUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String, sessionId: Long): Boolean =
        adminEmail.isNotBlank() && sessionId > 0 &&
            repository.closeWorkshopAttendance(adminEmail, sessionId)
}

class CancelReservationByAdminUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(
        adminEmail: String,
        reservationId: Long,
        reason: String
    ): Boolean =
        adminEmail.isNotBlank() && reservationId > 0 && reason.isNotBlank() &&
            repository.cancelReservationByAdmin(adminEmail, reservationId, reason.trim())
}

class CancelWorkshopSessionByAdminUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(
        adminEmail: String,
        sessionId: Long,
        reason: String
    ): Boolean =
        adminEmail.isNotBlank() && sessionId > 0 && reason.isNotBlank() &&
            repository.cancelWorkshopSessionByAdmin(adminEmail, sessionId, reason.trim())
}

class GetSpaceBlocksUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String): List<SpaceBlock> =
        repository.getSpaceBlocks(adminEmail)
}

class CreateSpaceBlockUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String, draft: SpaceBlockDraft): Boolean {
        if (adminEmail.isBlank() || draft.courtName.isBlank() || draft.reason.isBlank() ||
            draft.startMinutes !in 0 until 1440 ||
            draft.endMinutes !in 1..1440 ||
            draft.startMinutes >= draft.endMinutes
        ) {
            return false
        }
        return repository.createSpaceBlock(
            adminEmail,
            draft.copy(
                courtName = draft.courtName.trim(),
                reason = draft.reason.trim()
            )
        )
    }
}

class RemoveSpaceBlockUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String, blockId: Long, reason: String): Boolean =
        adminEmail.isNotBlank() && blockId > 0 && reason.isNotBlank() &&
            repository.removeSpaceBlock(adminEmail, blockId, reason.trim())
}

class UpdateCourtCapacityUseCase(private val repository: VenueAdminRepository) {
    suspend operator fun invoke(adminEmail: String, courtName: String, capacity: Int): Boolean =
        adminEmail.isNotBlank() && courtName.isNotBlank() && capacity > 0 &&
            repository.updateCourtCapacity(adminEmail, courtName.trim(), capacity)
}
