package com.grupo2.sportconnect.domain.model

data class UserProfile(
    val email: String,
    val firstName: String,
    val lastName: String,
    val document: String,
    val phone: String,
    val district: String,
    val role: UserRole,
    val sports: List<SportProfile> = emptyList()
)

data class SportProfile(
    val sport: String,
    val level: SportLevel
)

enum class UserRole(val label: String) {
    ATHLETE("Deportista"),
    VENUE_ADMIN("Administrador de sede")
}

enum class SportLevel(val label: String) {
    BEGINNER("Inicial"),
    INTERMEDIATE("Intermedio"),
    ADVANCED("Avanzado")
}

data class AthleteRegistration(
    val firstName: String,
    val lastName: String,
    val document: String,
    val phone: String,
    val email: String,
    val district: String,
    val password: String,
    val confirmation: String,
    val termsAccepted: Boolean
)

enum class RecoveryIdentifierType {
    EMAIL,
    DOCUMENT
}

data class PasswordRecoveryRequest(
    val type: RecoveryIdentifierType,
    val identifier: String
)

enum class LoginResult {
    AUTHENTICATED,
    INVALID_INPUT,
    INVALID_CREDENTIALS
}

data class LoginOutcome(
    val result: LoginResult,
    val profile: UserProfile? = null
)

enum class RegistrationResult {
    CREATED,
    INVALID_DATA,
    ACCOUNT_ALREADY_REGISTERED
}

enum class ProfileUpdateResult {
    UPDATED,
    INVALID_DATA,
    ACCOUNT_NOT_FOUND
}

enum class RecoveryResult {
    REQUEST_ACCEPTED,
    INVALID_INPUT
}
