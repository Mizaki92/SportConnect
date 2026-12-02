package com.grupo2.sportconnect.domain.repository

import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft

interface WorkshopRepository {
    suspend fun getWorkshopSessions(): List<WorkshopSession>
    suspend fun createWorkshopSession(draft: WorkshopSessionDraft, adminEmail: String): Boolean
    suspend fun enrollWorkshopSession(sessionId: Long, ownerEmail: String): Boolean
    suspend fun closeWorkshopSession(sessionId: Long, adminEmail: String): Boolean
}
