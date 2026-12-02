package com.grupo2.sportconnect.domain.repository

import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.PasswordRecoveryRequest
import com.grupo2.sportconnect.domain.model.UserProfile

interface AuthRepository {
    suspend fun authenticate(email: String, password: String): UserProfile?
    suspend fun registerAthlete(registration: AthleteRegistration): Boolean
    suspend fun getProfile(email: String): UserProfile?
    suspend fun updateProfile(profile: UserProfile): Boolean
    suspend fun requestPasswordRecovery(request: PasswordRecoveryRequest)
}
