package com.grupo2.sportconnect.domain.usecase

import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.LoginOutcome
import com.grupo2.sportconnect.domain.model.LoginResult
import com.grupo2.sportconnect.domain.model.PasswordRecoveryRequest
import com.grupo2.sportconnect.domain.model.ProfileUpdateResult
import com.grupo2.sportconnect.domain.model.RecoveryIdentifierType
import com.grupo2.sportconnect.domain.model.RecoveryResult
import com.grupo2.sportconnect.domain.model.RegistrationResult
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.repository.AuthRepository

class LoginUseCase(private val repository: AuthRepository) {
    suspend operator fun invoke(email: String, password: String): LoginOutcome {
        if (!email.isValidEmail() || password.isBlank()) {
            return LoginOutcome(LoginResult.INVALID_INPUT)
        }
        val profile = repository.authenticate(email.trim(), password)
            ?: return LoginOutcome(LoginResult.INVALID_CREDENTIALS)
        return LoginOutcome(LoginResult.AUTHENTICATED, profile)
    }
}

class RegisterAthleteUseCase(private val repository: AuthRepository) {
    suspend operator fun invoke(registration: AthleteRegistration): RegistrationResult {
        if (!registration.isValid()) return RegistrationResult.INVALID_DATA
        return if (repository.registerAthlete(registration)) {
            RegistrationResult.CREATED
        } else {
            RegistrationResult.ACCOUNT_ALREADY_REGISTERED
        }
    }
}

class RequestPasswordRecoveryUseCase(private val repository: AuthRepository) {
    suspend operator fun invoke(request: PasswordRecoveryRequest): RecoveryResult {
        val identifier = request.identifier.trim()
        val valid = when (request.type) {
            RecoveryIdentifierType.EMAIL -> identifier.isValidEmail()
            RecoveryIdentifierType.DOCUMENT -> identifier.length >= 8 && identifier.all(Char::isDigit)
        }
        if (!valid) return RecoveryResult.INVALID_INPUT

        repository.requestPasswordRecovery(request.copy(identifier = identifier))
        return RecoveryResult.REQUEST_ACCEPTED
    }
}

class GetProfileUseCase(private val repository: AuthRepository) {
    suspend operator fun invoke(email: String): UserProfile? =
        repository.getProfile(email.trim())
}

class UpdateProfileUseCase(private val repository: AuthRepository) {
    suspend operator fun invoke(profile: UserProfile): ProfileUpdateResult {
        if (!profile.isValid()) return ProfileUpdateResult.INVALID_DATA
        return if (repository.updateProfile(profile)) {
            ProfileUpdateResult.UPDATED
        } else {
            ProfileUpdateResult.ACCOUNT_NOT_FOUND
        }
    }
}

private fun AthleteRegistration.isValid(): Boolean =
    firstName.isNotBlank() &&
        lastName.isNotBlank() &&
        document.length >= 8 &&
        document.all(Char::isDigit) &&
        phone.count(Char::isDigit) >= 7 &&
        email.isValidEmail() &&
        district.isNotBlank() &&
        password.length >= 8 &&
        password.any(Char::isDigit) &&
        confirmation == password &&
        termsAccepted

private fun UserProfile.isValid(): Boolean =
    firstName.isNotBlank() &&
        lastName.isNotBlank() &&
        document.length >= 8 &&
        document.all(Char::isDigit) &&
        phone.count(Char::isDigit) >= 7 &&
        email.isValidEmail() &&
        district.isNotBlank() &&
        sports.all { it.sport.isNotBlank() } &&
        sports.map { it.sport.lowercase() }.distinct().size == sports.size

private fun String.isValidEmail(): Boolean =
    Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$").matches(trim())
