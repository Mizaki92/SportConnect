package com.grupo2.sportconnect.data.repository

import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.PasswordRecoveryRequest
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.RecoveryIdentifierType
import com.grupo2.sportconnect.domain.model.SlotAvailability
import com.grupo2.sportconnect.domain.model.SportLevel
import com.grupo2.sportconnect.domain.model.SportProfile
import com.grupo2.sportconnect.domain.model.TimeSlot
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.UserRole
import com.grupo2.sportconnect.domain.repository.AuthRepository
import com.grupo2.sportconnect.domain.repository.CourtRepository
import com.grupo2.sportconnect.domain.usecase.IsReservationAvailableUseCase

class InMemorySportConnectRepository(
    private val isReservationAvailable: IsReservationAvailableUseCase =
        IsReservationAvailableUseCase()
) : CourtRepository, AuthRepository {
    private val lock = Any()
    private val courts = demoCourts()
    private val reservations = mutableListOf<Reservation>()
    private val accounts = mutableMapOf(
        DEMO_EMAIL to StoredAccount(
            password = DEMO_PASSWORD,
            profile = UserProfile(
                email = DEMO_EMAIL,
                firstName = "Deportista",
                lastName = "Demo",
                document = DEMO_DOCUMENT,
                phone = "900000001",
                district = "San Borja",
                role = UserRole.ATHLETE,
                sports = listOf(SportProfile("Fútbol 7", SportLevel.INTERMEDIATE))
            )
        ),
        DEMO_ADMIN_EMAIL to StoredAccount(
            password = DEMO_ADMIN_PASSWORD,
            profile = UserProfile(
                email = DEMO_ADMIN_EMAIL,
                firstName = "Administrador",
                lastName = "Demo",
                document = DEMO_ADMIN_DOCUMENT,
                phone = "900000002",
                district = "Lima",
                role = UserRole.VENUE_ADMIN
            )
        )
    )
    private val recoveryRequests = mutableListOf<PasswordRecoveryRequest>()

    override suspend fun getCourts(): List<Court> = courts

    override suspend fun getReservations(): List<Reservation> =
        synchronized(lock) { reservations.toList() }

    override suspend fun requestReservation(request: ReservationRequest): Boolean =
        synchronized(lock) {
            if (!isReservationAvailable(request, reservations)) {
                return@synchronized false
            }
            reservations += Reservation(
                courtName = request.court.name,
                date = request.date,
                startMinutes = request.slot.startMinutes,
                endMinutes = request.slot.endMinutes,
                amountPEN = request.court.hourlyPricePEN,
                status = if (request.court.hourlyPricePEN == 0) {
                    ReservationStatus.CONFIRMED
                } else {
                    ReservationStatus.PENDING_RECEIPT
                }
            )
            true
        }

    override suspend fun authenticate(email: String, password: String): UserProfile? =
        synchronized(lock) {
            accounts[email.trim().lowercase()]
                ?.takeIf { it.password == password }
                ?.profile
        }

    override suspend fun registerAthlete(registration: AthleteRegistration): Boolean =
        synchronized(lock) {
            val normalizedEmail = registration.email.trim().lowercase()
            if (accounts.containsKey(normalizedEmail) ||
                accounts.values.any { it.profile.document == registration.document }
            ) {
                return@synchronized false
            }
            accounts[normalizedEmail] = StoredAccount(
                password = registration.password,
                profile = UserProfile(
                    email = normalizedEmail,
                    firstName = registration.firstName,
                    lastName = registration.lastName,
                    document = registration.document,
                    phone = registration.phone,
                    district = registration.district,
                    role = UserRole.ATHLETE
                )
            )
            true
        }

    override suspend fun getProfile(email: String): UserProfile? =
        synchronized(lock) { accounts[email.trim().lowercase()]?.profile }

    override suspend fun updateProfile(profile: UserProfile): Boolean =
        synchronized(lock) {
            val email = profile.email.trim().lowercase()
            val existing = accounts[email] ?: return@synchronized false
            accounts[email] = existing.copy(
                profile = profile.copy(
                    email = existing.profile.email,
                    document = existing.profile.document,
                    role = existing.profile.role
                )
            )
            true
        }

    override suspend fun requestPasswordRecovery(request: PasswordRecoveryRequest) {
        synchronized(lock) {
            val accountExists = when (request.type) {
                RecoveryIdentifierType.EMAIL ->
                    accounts.containsKey(request.identifier.lowercase())
                RecoveryIdentifierType.DOCUMENT ->
                    accounts.values.any { it.profile.document == request.identifier }
            }
            if (accountExists) recoveryRequests += request
        }
    }

    private data class StoredAccount(
        val password: String,
        val profile: UserProfile
    )

    internal fun demoCourts(): List<Court> = listOf(
        Court(
            name = "Cancha Sintética N.° 2",
            venue = "Complejo Los Cipreses",
            address = "Calle Jacarandá 340 · San Isidro",
            sport = "Fútbol 7",
            surface = "Césped sintético",
            features = "Iluminación LED",
            hourlyPricePEN = 40,
            capacity = 12,
            conditions = "Reserva de la cancha completa por una franja de 60 minutos.",
            scheduleByDay = mapOf(
                "Hoy" to sampleSlots(
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.OCCUPIED,
                    SlotAvailability.RESERVED
                ),
                "Mañana" to sampleSlots(
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.RESERVED,
                    SlotAvailability.AVAILABLE
                ),
                "Fin de semana" to sampleSlots(
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.OCCUPIED,
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.AVAILABLE
                )
            )
        ),
        Court(
            name = "Losa Multiuso B",
            venue = "Polideportivo Central",
            address = "Av. del Ejército 1120 · Miraflores",
            sport = "Básquet",
            surface = "Piso de resina",
            features = "Focos LED",
            hourlyPricePEN = 0,
            capacity = 10,
            conditions = "Uso gratuito sujeto a las reglas de la sede.",
            scheduleByDay = mapOf(
                "Hoy" to sampleSlots(
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.RESERVED
                ),
                "Fin de semana" to sampleSlots(
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.OCCUPIED,
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.AVAILABLE
                )
            )
        ),
        Court(
            name = "Cancha de tenis 1",
            venue = "Complejo Los Cipreses",
            address = "Calle Jacarandá 340 · San Isidro",
            sport = "Tenis",
            surface = "Superficie dura",
            features = "Iluminación nocturna",
            hourlyPricePEN = 25,
            capacity = 4,
            conditions = "Reserva de la cancha completa por una franja de 60 minutos.",
            scheduleByDay = mapOf(
                "Mañana" to sampleSlots(
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.OCCUPIED,
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.AVAILABLE
                ),
                "Fin de semana" to sampleSlots(
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.AVAILABLE,
                    SlotAvailability.RESERVED,
                    SlotAvailability.AVAILABLE
                )
            )
        )
    )

    private fun sampleSlots(vararg availability: SlotAvailability): List<TimeSlot> =
        availability.mapIndexed { index, status ->
            TimeSlot(
                startMinutes = (16 + index) * 60,
                endMinutes = (17 + index) * 60,
                availability = status
            )
        }

    companion object {
        const val DEMO_EMAIL = "akira@gmail.com"
        const val DEMO_DOCUMENT = "73150464"
        const val DEMO_PASSWORD = "Sport123"
        const val DEMO_ADMIN_EMAIL = "admin@sportconnect.local"
        const val DEMO_ADMIN_DOCUMENT = "00000001"
        const val DEMO_ADMIN_PASSWORD = "Admin123"
    }
}
