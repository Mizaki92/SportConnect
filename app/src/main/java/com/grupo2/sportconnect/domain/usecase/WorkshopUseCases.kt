package com.grupo2.sportconnect.domain.usecase

import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft
import com.grupo2.sportconnect.domain.repository.WorkshopRepository

class GetWorkshopSessionsUseCase(private val repository: WorkshopRepository) {
    suspend operator fun invoke(): List<WorkshopSession> = repository.getWorkshopSessions()
}

class CreateWorkshopSessionUseCase(private val repository: WorkshopRepository) {
    suspend operator fun invoke(draft: WorkshopSessionDraft, adminEmail: String): Boolean =
        repository.createWorkshopSession(draft, adminEmail)
}

class EnrollWorkshopSessionUseCase(private val repository: WorkshopRepository) {
    suspend operator fun invoke(sessionId: Long, ownerEmail: String): Boolean =
        sessionId > 0 && ownerEmail.isNotBlank() &&
            repository.enrollWorkshopSession(sessionId, ownerEmail)
}

class CloseWorkshopSessionUseCase(private val repository: WorkshopRepository) {
    suspend operator fun invoke(sessionId: Long, adminEmail: String): Boolean =
        sessionId > 0 && adminEmail.isNotBlank() &&
            repository.closeWorkshopSession(sessionId, adminEmail)
}
