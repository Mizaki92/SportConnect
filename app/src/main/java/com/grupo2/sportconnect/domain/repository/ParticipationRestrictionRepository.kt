package com.grupo2.sportconnect.domain.repository

import com.grupo2.sportconnect.domain.model.ParticipationStatus

interface ParticipationRestrictionRepository {
    suspend fun getParticipationStatus(email: String): ParticipationStatus
}
