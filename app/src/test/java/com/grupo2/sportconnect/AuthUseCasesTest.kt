package com.grupo2.sportconnect

import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.LoginResult
import com.grupo2.sportconnect.domain.model.PasswordRecoveryRequest
import com.grupo2.sportconnect.domain.model.RecoveryIdentifierType
import com.grupo2.sportconnect.domain.model.RecoveryResult
import com.grupo2.sportconnect.domain.model.RegistrationResult
import com.grupo2.sportconnect.domain.model.SportLevel
import com.grupo2.sportconnect.domain.model.SportProfile
import com.grupo2.sportconnect.domain.model.UserRole
import com.grupo2.sportconnect.domain.usecase.LoginUseCase
import com.grupo2.sportconnect.domain.usecase.GetProfileUseCase
import com.grupo2.sportconnect.domain.usecase.RegisterAthleteUseCase
import com.grupo2.sportconnect.domain.usecase.RequestPasswordRecoveryUseCase
import com.grupo2.sportconnect.domain.usecase.UpdateProfileUseCase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AuthUseCasesTest {
    private val repository = InMemorySportConnectRepository()
    private val login = LoginUseCase(repository)
    private val register = RegisterAthleteUseCase(repository)
    private val recovery = RequestPasswordRecoveryUseCase(repository)
    private val getProfile = GetProfileUseCase(repository)
    private val updateProfile = UpdateProfileUseCase(repository)

    @Test
    fun demoAccountCanSignInAndRejectsIncorrectPassword() = runBlocking {
        assertEquals(
            LoginResult.AUTHENTICATED,
            login(
                InMemorySportConnectRepository.DEMO_EMAIL,
                InMemorySportConnectRepository.DEMO_PASSWORD
            ).result
        )
        assertEquals(
            UserRole.VENUE_ADMIN,
            login(
                InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                InMemorySportConnectRepository.DEMO_ADMIN_PASSWORD
            ).profile?.role
        )
        assertEquals(
            LoginResult.INVALID_CREDENTIALS,
            login(InMemorySportConnectRepository.DEMO_EMAIL, "wrong-password").result
        )
    }

    @Test
    fun registrationCreatesAnAccountAndRejectsDuplicateEmail() = runBlocking {
        val registration = validRegistration()

        assertEquals(RegistrationResult.CREATED, register(registration))
        assertEquals(RegistrationResult.ACCOUNT_ALREADY_REGISTERED, register(registration))
        val outcome = login(registration.email, registration.password)
        assertEquals(LoginResult.AUTHENTICATED, outcome.result)
        assertEquals(UserRole.ATHLETE, outcome.profile?.role)
    }

    @Test
    fun profileEditsPersistSportsButCannotEscalateTheAccountRole() = runBlocking {
        val registration = validRegistration()
        register(registration)
        val original = getProfile(registration.email)!!
        val update = original.copy(
            firstName = "Ana María",
            district = "Miraflores",
            role = UserRole.VENUE_ADMIN,
            sports = listOf(SportProfile("Tenis", SportLevel.ADVANCED))
        )

        assertEquals(
            com.grupo2.sportconnect.domain.model.ProfileUpdateResult.UPDATED,
            updateProfile(update)
        )
        val saved = getProfile(registration.email)!!
        assertEquals("Ana María", saved.firstName)
        assertEquals("Miraflores", saved.district)
        assertEquals(listOf(SportProfile("Tenis", SportLevel.ADVANCED)), saved.sports)
        assertEquals(UserRole.ATHLETE, saved.role)
    }

    @Test
    fun recoveryValidatesEmailAndDocumentInputs() = runBlocking {
        assertEquals(
            RecoveryResult.REQUEST_ACCEPTED,
            recovery(PasswordRecoveryRequest(RecoveryIdentifierType.EMAIL, InMemorySportConnectRepository.DEMO_EMAIL))
        )
        assertEquals(
            RecoveryResult.REQUEST_ACCEPTED,
            recovery(PasswordRecoveryRequest(RecoveryIdentifierType.DOCUMENT, InMemorySportConnectRepository.DEMO_DOCUMENT))
        )
        assertEquals(
            RecoveryResult.INVALID_INPUT,
            recovery(PasswordRecoveryRequest(RecoveryIdentifierType.EMAIL, "not-an-email"))
        )
    }

    private fun validRegistration() = AthleteRegistration(
        firstName = "Ana",
        lastName = "Deportista",
        document = "12345678",
        phone = "987654321",
        email = "ana@example.com",
        district = "San Borja",
        password = "Clave123",
        confirmation = "Clave123",
        termsAccepted = true
    )
}
