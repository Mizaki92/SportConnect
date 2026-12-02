package com.grupo2.sportconnect.data.repository

import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.ActivityType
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
import com.grupo2.sportconnect.domain.model.Workshop
import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft
import com.grupo2.sportconnect.domain.model.WorkshopSessionStatus
import com.grupo2.sportconnect.domain.model.activityStartEpochMillis
import com.grupo2.sportconnect.domain.model.intervalsOverlap
import com.grupo2.sportconnect.domain.model.isValidAt
import com.grupo2.sportconnect.domain.model.toScheduleOccupancy
import com.grupo2.sportconnect.domain.repository.AuthRepository
import com.grupo2.sportconnect.domain.repository.CourtRepository
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.repository.WorkshopRepository
import com.grupo2.sportconnect.domain.usecase.IsReservationAvailableUseCase
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class InMemorySportConnectRepository(
    private val isReservationAvailable: IsReservationAvailableUseCase =
        IsReservationAvailableUseCase(),
    private val clock: Clock = Clock.systemUTC()
) : CourtRepository, AuthRepository, WorkshopRepository {
    private val lock = Any()
    private val courts = demoCourts()
    private val reservations = mutableListOf<Reservation>()
    private var nextReservationId = 1L
    private val workshopSessions = mutableListOf<WorkshopSession>()
    private var nextWorkshopId = 1L
    private var nextWorkshopSessionId = 1L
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

    init {
        demoWorkshopSessionDrafts(LocalDate.now(clock.withZone(SPORTCONNECT_ZONE)))
            .forEach(::addWorkshopSession)
    }

    override suspend fun getCourts(): List<Court> = courts

    override suspend fun getWorkshopSessions(): List<WorkshopSession> =
        synchronized(lock) {
            expireReservations(clock.millis())
            workshopSessions.map { session ->
                session.copy(enrolledCount = activeEnrollmentCount(session.id))
            }
        }

    override suspend fun createWorkshopSession(
        draft: WorkshopSessionDraft,
        adminEmail: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        if (!draft.isValidAt(clock.millis()) || courts.none { it.name == draft.courtName }) {
            return@synchronized false
        }
        val reservationConflict = reservations.any { reservation ->
            reservation.courtName == draft.courtName &&
                reservation.date == draft.date &&
                reservation.status in ACTIVE_RESERVATION_STATUSES &&
                intervalsOverlap(
                    reservation.startMinutes,
                    reservation.endMinutes,
                    draft.startMinutes,
                    draft.endMinutes
                )
        }
        val sessionConflict = workshopSessions.any { session ->
            session.courtName == draft.courtName &&
                session.date == draft.date &&
                session.status != WorkshopSessionStatus.CANCELLED &&
                intervalsOverlap(
                    session.startMinutes,
                    session.endMinutes,
                    draft.startMinutes,
                    draft.endMinutes
                )
        }
        if (reservationConflict || sessionConflict) return@synchronized false
        addWorkshopSession(draft)
        true
    }

    override suspend fun enrollWorkshopSession(sessionId: Long, ownerEmail: String): Boolean =
        synchronized(lock) {
            expireReservations(clock.millis())
            val normalizedEmail = ownerEmail.trim().lowercase()
            val account = accounts[normalizedEmail]
            val session = workshopSessions.firstOrNull { it.id == sessionId }
            if (account?.profile?.role != UserRole.ATHLETE ||
                session == null ||
                session.status != WorkshopSessionStatus.OPEN ||
                session.activityStartEpochMillis() <= clock.millis() ||
                reservations.any {
                    it.workshopSessionId == sessionId &&
                        it.ownerEmail == normalizedEmail &&
                        it.status in ACTIVE_RESERVATION_STATUSES
                } ||
                activeEnrollmentCount(sessionId) >= session.capacity
            ) {
                return@synchronized false
            }
            val isFree = session.workshop.pricePEN == 0
            reservations += Reservation(
                courtName = session.courtName,
                date = session.date,
                startMinutes = session.startMinutes,
                endMinutes = session.endMinutes,
                amountPEN = session.workshop.pricePEN,
                status = if (isFree) {
                    ReservationStatus.CONFIRMED
                } else {
                    ReservationStatus.PENDING_RECEIPT
                },
                id = nextReservationId++,
                ownerEmail = normalizedEmail,
                createdAtEpochMillis = clock.millis(),
                receiptDeadlineEpochMillis = if (isFree) null else {
                    minOf(
                        clock.millis() + RECEIPT_WINDOW_MILLIS,
                        session.activityStartEpochMillis()
                    )
                },
                passToken = if (isFree) UUID.randomUUID().toString() else null,
                activityType = ActivityType.WORKSHOP,
                activityName = session.workshop.name,
                workshopSessionId = sessionId
            )
            true
        }

    override suspend fun closeWorkshopSession(sessionId: Long, adminEmail: String): Boolean =
        synchronized(lock) {
            requireVenueAdmin(adminEmail)
            val index = workshopSessions.indexOfFirst { it.id == sessionId }
            if (index < 0) return@synchronized false
            val session = workshopSessions[index]
            if (session.status != WorkshopSessionStatus.OPEN ||
                session.activityStartEpochMillis() <= clock.millis()
            ) {
                return@synchronized false
            }
            workshopSessions[index] = session.copy(status = WorkshopSessionStatus.CLOSED)
            true
        }

    override suspend fun getReservations(): List<Reservation> =
        synchronized(lock) {
            expireReservations(clock.millis())
            reservations.toList()
        }

    override suspend fun getMyReservations(ownerEmail: String): List<Reservation> =
        synchronized(lock) {
            expireReservations(clock.millis())
            reservations.filter { it.ownerEmail == ownerEmail.trim().lowercase() }
        }

    override suspend fun getPendingReceiptReviews(adminEmail: String): List<Reservation> =
        synchronized(lock) {
            requireVenueAdmin(adminEmail)
            expireReservations(clock.millis())
            reservations.filter { it.status == ReservationStatus.IN_REVIEW }
        }

    override suspend fun requestReservation(
        request: ReservationRequest,
        ownerEmail: String
    ): Boolean =
        synchronized(lock) {
            expireReservations(clock.millis())
            val normalizedEmail = ownerEmail.trim().lowercase()
            val now = clock.millis()
            val activityStart = request.activityStartEpochMillis()
            if (accounts[normalizedEmail] == null || activityStart <= now) {
                return@synchronized false
            }
            val scheduleOccupancies = reservations + workshopSessions
                .filter { it.status != WorkshopSessionStatus.CANCELLED }
                .map(WorkshopSession::toScheduleOccupancy)
            if (!isReservationAvailable(request, scheduleOccupancies)) {
                return@synchronized false
            }
            val isFree = request.court.hourlyPricePEN == 0
            reservations += Reservation(
                courtName = request.court.name,
                date = request.date,
                startMinutes = request.slot.startMinutes,
                endMinutes = request.slot.endMinutes,
                amountPEN = request.court.hourlyPricePEN,
                status = if (isFree) {
                    ReservationStatus.CONFIRMED
                } else ReservationStatus.PENDING_RECEIPT,
                id = nextReservationId++,
                ownerEmail = normalizedEmail,
                createdAtEpochMillis = now,
                receiptDeadlineEpochMillis = if (isFree) null else {
                    minOf(now + RECEIPT_WINDOW_MILLIS, activityStart)
                },
                passToken = if (isFree) UUID.randomUUID().toString() else null
            )
            true
        }

    override suspend fun submitReceipt(
        reservationId: Long,
        ownerEmail: String,
        receiptUri: String
    ): Boolean = synchronized(lock) {
        expireReservations(clock.millis())
        val now = clock.millis()
        val normalizedEmail = ownerEmail.trim().lowercase()
        val index = reservations.indexOfFirst { it.id == reservationId }
        if (index < 0 || !receiptUri.startsWith("content://")) return@synchronized false
        val reservation = reservations[index]
        val deadline = reservation.receiptDeadlineEpochMillis
        if (reservation.ownerEmail != normalizedEmail ||
            reservation.status != ReservationStatus.PENDING_RECEIPT ||
            deadline == null || now >= deadline ||
            reservation.activityStartEpochMillis() <= now
        ) {
            if (reservation.status == ReservationStatus.PENDING_RECEIPT &&
                (deadline == null || now >= deadline)
            ) {
                reservations[index] = reservation.copy(status = ReservationStatus.EXPIRED)
            }
            return@synchronized false
        }
        reservations[index] = reservation.copy(
            status = ReservationStatus.IN_REVIEW,
            receiptUri = receiptUri,
            reviewDeadlineEpochMillis = minOf(
                now + REVIEW_WINDOW_MILLIS,
                reservation.activityStartEpochMillis()
            )
        )
        true
    }

    override suspend fun cancelReservation(reservationId: Long, ownerEmail: String): Boolean =
        synchronized(lock) {
            expireReservations(clock.millis())
            val now = clock.millis()
            val index = reservations.indexOfFirst { it.id == reservationId }
            if (index < 0) return@synchronized false
            val reservation = reservations[index]
            val activityStart = reservation.activityStartEpochMillis()
            if (reservation.ownerEmail != ownerEmail.trim().lowercase() ||
                reservation.status !in ACTIVE_RESERVATION_STATUSES ||
                activityStart <= now
            ) {
                return@synchronized false
            }
            reservations[index] = reservation.copy(
                status = ReservationStatus.CANCELLED,
                passToken = null,
                cancellationLate = now > activityStart - CANCELLATION_WINDOW_MILLIS
            )
            true
        }

    override suspend fun reviewReceipt(
        reservationId: Long,
        reviewerEmail: String,
        approved: Boolean,
        reason: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(reviewerEmail)
        expireReservations(clock.millis())
        val now = clock.millis()
        val index = reservations.indexOfFirst { it.id == reservationId }
        if (index < 0) return@synchronized false
        val reservation = reservations[index]
        val deadline = reservation.reviewDeadlineEpochMillis
        if (reservation.status != ReservationStatus.IN_REVIEW ||
            deadline == null || now >= deadline ||
            reservation.activityStartEpochMillis() <= now ||
            (!approved && reason.isBlank())
        ) {
            return@synchronized false
        }
        reservations[index] = reservation.copy(
            status = if (approved) ReservationStatus.CONFIRMED else ReservationStatus.REJECTED,
            reviewReason = if (approved) null else reason.trim(),
            passToken = if (approved) UUID.randomUUID().toString() else null
        )
        true
    }

    private fun expireReservations(nowEpochMillis: Long) {
        for (index in reservations.indices) {
            val reservation = reservations[index]
            val isExpired = when (reservation.status) {
                ReservationStatus.PENDING_RECEIPT ->
                    reservation.receiptDeadlineEpochMillis?.let { it <= nowEpochMillis } ?: true
                ReservationStatus.IN_REVIEW ->
                    reservation.reviewDeadlineEpochMillis?.let { it <= nowEpochMillis } ?: true
                else -> false
            }
            if (isExpired) {
                reservations[index] = reservation.copy(status = ReservationStatus.EXPIRED)
            }
        }
    }

    private fun activeEnrollmentCount(sessionId: Long): Int =
        reservations.count {
            it.workshopSessionId == sessionId &&
                it.status in ACTIVE_RESERVATION_STATUSES
        }

    private fun addWorkshopSession(draft: WorkshopSessionDraft) {
        val workshop = Workshop(
            id = nextWorkshopId++,
            name = draft.workshopName.trim(),
            sport = draft.sport.trim(),
            description = draft.description.trim(),
            level = draft.level.trim(),
            requirements = draft.requirements.trim(),
            instructor = draft.instructor.trim(),
            pricePEN = draft.pricePEN
        )
        workshopSessions += WorkshopSession(
            id = nextWorkshopSessionId++,
            workshop = workshop,
            courtName = draft.courtName.trim(),
            date = draft.date,
            startMinutes = draft.startMinutes,
            endMinutes = draft.endMinutes,
            capacity = draft.capacity,
            enrolledCount = 0,
            status = WorkshopSessionStatus.OPEN
        )
    }

    private fun requireVenueAdmin(email: String) {
        if (accounts[email.trim().lowercase()]?.profile?.role != UserRole.VENUE_ADMIN) {
            throw RepositoryException("Esta función requiere una cuenta de administrador.")
        }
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
        const val DEMO_ADMIN_EMAIL = "admin@gmail.com"
        const val DEMO_ADMIN_DOCUMENT = "00000001"
        const val DEMO_ADMIN_PASSWORD = "Admin123"

        internal fun demoWorkshopSessionDrafts(today: LocalDate): List<WorkshopSessionDraft> =
            listOf(
                WorkshopSessionDraft(
                    workshopName = "Fundamentos de fútbol 7",
                    sport = "Fútbol 7",
                    description = "Práctica de control, pase y juego en equipo.",
                    level = "Inicial",
                    requirements = "Ropa deportiva y zapatillas adecuadas.",
                    instructor = "Profesor Demo",
                    courtName = "Cancha Sintética N.° 2",
                    date = today.plusDays(3),
                    startMinutes = 16 * 60,
                    endMinutes = 17 * 60,
                    capacity = 8,
                    pricePEN = 0
                ),
                WorkshopSessionDraft(
                    workshopName = "Técnica básica de tenis",
                    sport = "Tenis",
                    description = "Sesión introductoria de golpes y desplazamiento.",
                    level = "Inicial",
                    requirements = "Traer raqueta o solicitar una en la sede.",
                    instructor = "Entrenadora Demo",
                    courtName = "Cancha de tenis 1",
                    date = today.plusDays(4),
                    startMinutes = 17 * 60,
                    endMinutes = 18 * 60,
                    capacity = 4,
                    pricePEN = 15
                )
            )
    }
}

private val ACTIVE_RESERVATION_STATUSES = setOf(
    ReservationStatus.PENDING_RECEIPT,
    ReservationStatus.IN_REVIEW,
    ReservationStatus.CONFIRMED
)

private const val RECEIPT_WINDOW_MILLIS = 30 * 60 * 1000L
private const val REVIEW_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
private const val CANCELLATION_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
private val SPORTCONNECT_ZONE: ZoneId = ZoneId.of("America/Lima")
