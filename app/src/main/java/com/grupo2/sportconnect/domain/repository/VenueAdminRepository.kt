package com.grupo2.sportconnect.domain.repository

import com.grupo2.sportconnect.domain.model.AdminAgendaItem
import com.grupo2.sportconnect.domain.model.AttendanceAuditEntry
import com.grupo2.sportconnect.domain.model.AttendanceStatus
import com.grupo2.sportconnect.domain.model.SpaceBlock
import com.grupo2.sportconnect.domain.model.SpaceBlockDraft
import com.grupo2.sportconnect.domain.model.WorkshopSession

interface VenueAdminRepository {
    suspend fun getAdminAgenda(adminEmail: String): List<AdminAgendaItem>
    suspend fun getAdminWorkshopSessions(adminEmail: String): List<WorkshopSession>
    suspend fun getAttendanceAudit(adminEmail: String): List<AttendanceAuditEntry>
    suspend fun checkInWithPass(adminEmail: String, venue: String, token: String): Boolean
    suspend fun recordManualAttendance(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        reason: String
    ): Boolean
    suspend fun correctAttendance(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        status: AttendanceStatus,
        reason: String
    ): Boolean
    suspend fun closeAttendance(adminEmail: String, reservationId: Long): Boolean
    suspend fun closeWorkshopAttendance(adminEmail: String, sessionId: Long): Boolean
    suspend fun cancelReservationByAdmin(
        adminEmail: String,
        reservationId: Long,
        reason: String
    ): Boolean
    suspend fun cancelWorkshopSessionByAdmin(
        adminEmail: String,
        sessionId: Long,
        reason: String
    ): Boolean
    suspend fun getSpaceBlocks(adminEmail: String): List<SpaceBlock>
    suspend fun createSpaceBlock(adminEmail: String, draft: SpaceBlockDraft): Boolean
    suspend fun removeSpaceBlock(adminEmail: String, blockId: Long, reason: String): Boolean
    suspend fun updateCourtCapacity(adminEmail: String, courtName: String, capacity: Int): Boolean
}
