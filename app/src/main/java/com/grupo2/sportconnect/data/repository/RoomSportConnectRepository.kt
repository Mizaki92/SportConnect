package com.grupo2.sportconnect.data.repository

import androidx.room.withTransaction
import com.grupo2.sportconnect.data.local.AccountEntity
import com.grupo2.sportconnect.data.local.AccountSportEntity
import com.grupo2.sportconnect.data.local.AccountWithSports
import com.grupo2.sportconnect.data.local.CourtEntity
import com.grupo2.sportconnect.data.local.CourtSlotEntity
import com.grupo2.sportconnect.data.local.RecoveryRequestEntity
import com.grupo2.sportconnect.data.local.ReservationEntity
import com.grupo2.sportconnect.data.local.SportConnectDatabase
import com.grupo2.sportconnect.data.security.LocalPasswordHasher
import com.grupo2.sportconnect.data.security.PasswordDigest
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.PasswordRecoveryRequest
import com.grupo2.sportconnect.domain.model.RecoveryIdentifierType
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.SlotAvailability
import com.grupo2.sportconnect.domain.model.activityStartEpochMillis
import com.grupo2.sportconnect.domain.model.SportLevel
import com.grupo2.sportconnect.domain.model.SportProfile
import com.grupo2.sportconnect.domain.model.TimeSlot
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.UserRole
import com.grupo2.sportconnect.domain.repository.AuthRepository
import com.grupo2.sportconnect.domain.repository.CourtRepository
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.usecase.IsReservationAvailableUseCase
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Clock
import java.util.UUID

class RoomSportConnectRepository(
    private val database: SportConnectDatabase,
    private val isReservationAvailable: IsReservationAvailableUseCase =
        IsReservationAvailableUseCase(),
    private val clock: Clock = Clock.systemUTC()
) : CourtRepository, AuthRepository {
    private val dao = database.sportConnectDao()
    private val initializationMutex = Mutex()
    @Volatile
    private var initialized = false

    override suspend fun getCourts(): List<Court> {
        initializeIfNeeded()
        return dao.getCourtsWithSlots().map { row ->
            Court(
                name = row.court.name,
                venue = row.court.venue,
                address = row.court.address,
                sport = row.court.sport,
                surface = row.court.surface,
                features = row.court.features,
                hourlyPricePEN = row.court.hourlyPricePEN,
                capacity = row.court.capacity,
                conditions = row.court.conditions,
                scheduleByDay = row.slots.groupBy(CourtSlotEntity::dayKey)
                    .mapValues { (_, slots) ->
                        slots.sortedBy(CourtSlotEntity::startMinutes).map { slot ->
                            TimeSlot(
                                startMinutes = slot.startMinutes,
                                endMinutes = slot.endMinutes,
                                availability = SlotAvailability.valueOf(slot.availability)
                            )
                        }
                    }
            )
        }
    }

    override suspend fun getReservations(): List<Reservation> {
        initializeIfNeeded()
        dao.expireReservations(clock.millis())
        return dao.getReservations().map { it.toDomain() }
    }

    override suspend fun getMyReservations(ownerEmail: String): List<Reservation> {
        initializeIfNeeded()
        dao.expireReservations(clock.millis())
        return dao.getReservationsForOwner(ownerEmail.trim().lowercase())
            .map { it.toDomain() }
    }

    override suspend fun getPendingReceiptReviews(adminEmail: String): List<Reservation> {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        dao.expireReservations(clock.millis())
        return dao.getPendingReceiptReviews().map { it.toDomain() }
    }

    override suspend fun requestReservation(
        request: ReservationRequest,
        ownerEmail: String
    ): Boolean {
        initializeIfNeeded()
        val normalizedEmail = ownerEmail.trim().lowercase()
        return database.withTransaction {
            val now = clock.millis()
            dao.expireReservations(now)
            if (normalizedEmail.isBlank() || dao.getAccountByEmail(normalizedEmail) == null) {
                return@withTransaction false
            }
            val activityStart = request.activityStartEpochMillis()
            if (activityStart <= now) return@withTransaction false
            val reservationsForCourt = dao.getReservations()
                .filter { it.courtName == request.court.name }
                .map(ReservationEntity::toDomain)
            if (!isReservationAvailable(request, reservationsForCourt)) {
                return@withTransaction false
            }

            val isFree = request.court.hourlyPricePEN == 0
            dao.insertReservation(
                ReservationEntity(
                    courtName = request.court.name,
                    date = request.date.toString(),
                    startMinutes = request.slot.startMinutes,
                    endMinutes = request.slot.endMinutes,
                    amountPEN = request.court.hourlyPricePEN,
                    status = if (isFree) {
                        ReservationStatus.CONFIRMED.name
                    } else {
                        ReservationStatus.PENDING_RECEIPT.name
                    },
                    ownerEmail = normalizedEmail,
                    createdAtEpochMillis = now,
                    receiptDeadlineEpochMillis = if (isFree) null else {
                        minOf(now + RECEIPT_WINDOW_MILLIS, activityStart)
                    },
                    passToken = if (isFree) UUID.randomUUID().toString() else null
                )
            )
            true
        }
    }

    override suspend fun submitReceipt(
        reservationId: Long,
        ownerEmail: String,
        receiptUri: String
    ): Boolean {
        initializeIfNeeded()
        val normalizedEmail = ownerEmail.trim().lowercase()
        if (!receiptUri.startsWith("content://")) return false
        return database.withTransaction {
            val now = clock.millis()
            dao.expireReservations(now)
            val reservation = dao.getReservation(reservationId) ?: return@withTransaction false
            if (reservation.ownerEmail != normalizedEmail ||
                reservation.status != ReservationStatus.PENDING_RECEIPT.name
            ) {
                return@withTransaction false
            }
            val activityStart = reservation.toDomain().activityStartEpochMillis()
            val receiptDeadline = reservation.receiptDeadlineEpochMillis ?: return@withTransaction false
            if (now >= receiptDeadline || now >= activityStart) {
                dao.updateReservation(reservation.copy(status = ReservationStatus.EXPIRED.name))
                return@withTransaction false
            }
            val reviewDeadline = minOf(now + REVIEW_WINDOW_MILLIS, activityStart)
            if (reviewDeadline <= now) {
                dao.updateReservation(reservation.copy(status = ReservationStatus.EXPIRED.name))
                return@withTransaction false
            }
            dao.updateReservation(
                reservation.copy(
                    status = ReservationStatus.IN_REVIEW.name,
                    receiptUri = receiptUri,
                    reviewDeadlineEpochMillis = reviewDeadline
                )
            )
            true
        }
    }

    override suspend fun cancelReservation(reservationId: Long, ownerEmail: String): Boolean {
        initializeIfNeeded()
        val normalizedEmail = ownerEmail.trim().lowercase()
        return database.withTransaction {
            val now = clock.millis()
            dao.expireReservations(now)
            val reservation = dao.getReservation(reservationId) ?: return@withTransaction false
            val domainReservation = reservation.toDomain()
            if (reservation.ownerEmail != normalizedEmail ||
                reservation.status !in ACTIVE_RESERVATION_STATUSES ||
                domainReservation.activityStartEpochMillis() <= now
            ) {
                return@withTransaction false
            }
            dao.updateReservation(
                reservation.copy(
                    status = ReservationStatus.CANCELLED.name,
                    passToken = null,
                    cancellationLate = now >
                        domainReservation.activityStartEpochMillis() - CANCELLATION_WINDOW_MILLIS
                )
            )
            true
        }
    }

    override suspend fun reviewReceipt(
        reservationId: Long,
        reviewerEmail: String,
        approved: Boolean,
        reason: String
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(reviewerEmail)
        return database.withTransaction {
            val now = clock.millis()
            dao.expireReservations(now)
            val reservation = dao.getReservation(reservationId) ?: return@withTransaction false
            val domainReservation = reservation.toDomain()
            val reviewDeadline = reservation.reviewDeadlineEpochMillis
            if (reservation.status != ReservationStatus.IN_REVIEW.name ||
                reviewDeadline == null || now >= reviewDeadline ||
                domainReservation.activityStartEpochMillis() <= now ||
                (!approved && reason.isBlank())
            ) {
                return@withTransaction false
            }
            dao.updateReservation(
                reservation.copy(
                    status = if (approved) {
                        ReservationStatus.CONFIRMED.name
                    } else {
                        ReservationStatus.REJECTED.name
                    },
                    reviewReason = if (approved) null else reason.trim(),
                    passToken = if (approved) UUID.randomUUID().toString() else null
                )
            )
            true
        }
    }

    override suspend fun authenticate(email: String, password: String): UserProfile? {
        initializeIfNeeded()
        val normalizedEmail = email.trim().lowercase()
        val account = dao.getAccountByEmail(normalizedEmail) ?: return null
        val authenticated = withContext(Dispatchers.Default) {
            LocalPasswordHasher.verify(
                password,
                PasswordDigest(account.passwordHash, account.passwordSalt)
            )
        }
        return if (authenticated) dao.getAccountWithSports(normalizedEmail)?.toDomain() else null
    }

    override suspend fun registerAthlete(registration: AthleteRegistration): Boolean {
        initializeIfNeeded()
        val digest = withContext(Dispatchers.Default) {
            LocalPasswordHasher.hash(registration.password)
        }
        return dao.insertAccount(
            AccountEntity(
                email = registration.email.trim().lowercase(),
                document = registration.document,
                passwordHash = digest.hash,
                passwordSalt = digest.salt,
                firstName = registration.firstName.trim(),
                lastName = registration.lastName.trim(),
                phone = registration.phone.trim(),
                district = registration.district.trim(),
                role = UserRole.ATHLETE.name
            )
        ) != -1L
    }

    override suspend fun getProfile(email: String): UserProfile? {
        initializeIfNeeded()
        return dao.getAccountWithSports(email.trim().lowercase())?.toDomain()
    }

    override suspend fun updateProfile(profile: UserProfile): Boolean {
        initializeIfNeeded()
        val email = profile.email.trim().lowercase()
        return database.withTransaction {
            val account = dao.getAccountByEmail(email) ?: return@withTransaction false
            dao.updateAccount(
                account.copy(
                    firstName = profile.firstName.trim(),
                    lastName = profile.lastName.trim(),
                    phone = profile.phone.trim(),
                    district = profile.district.trim()
                )
            )
            dao.deleteAccountSports(email)
            dao.insertAccountSports(
                profile.sports.map { sport ->
                    AccountSportEntity(
                        email = email,
                        sport = sport.sport.trim(),
                        level = sport.level.name
                    )
                }
            )
            true
        }
    }

    override suspend fun requestPasswordRecovery(request: PasswordRecoveryRequest) {
        initializeIfNeeded()
        val identifier = when (request.type) {
            RecoveryIdentifierType.EMAIL -> request.identifier.trim().lowercase()
            RecoveryIdentifierType.DOCUMENT -> request.identifier.trim()
        }
        val account = when (request.type) {
            RecoveryIdentifierType.EMAIL -> dao.getAccountByEmail(identifier)
            RecoveryIdentifierType.DOCUMENT -> dao.getAccountByDocument(identifier)
        }
        if (account != null) {
            dao.insertRecoveryRequest(
                RecoveryRequestEntity(
                    type = request.type.name,
                    identifier = identifier
                )
            )
        }
    }

    private suspend fun initializeIfNeeded() {
        if (initialized) return
        initializationMutex.withLock {
            if (initialized) return
            database.withTransaction {
                if (dao.getCourtCount() == 0) {
                    val courts = InMemorySportConnectRepository().demoCourts()
                    dao.insertCourts(courts.map(Court::toEntity))
                    dao.insertCourtSlots(courts.flatMap(Court::toSlotEntities))
                }
                if (dao.getAccountByEmail(InMemorySportConnectRepository.DEMO_EMAIL) == null) {
                    seedDemoAccount(
                        email = InMemorySportConnectRepository.DEMO_EMAIL,
                        document = InMemorySportConnectRepository.DEMO_DOCUMENT,
                        password = InMemorySportConnectRepository.DEMO_PASSWORD,
                        firstName = "Deportista",
                        lastName = "Demo",
                        phone = "900000001",
                        district = "San Borja",
                        role = UserRole.ATHLETE,
                        sports = listOf(SportProfile("Fútbol 7", SportLevel.INTERMEDIATE))
                    )
                }
                if (dao.getAccountByEmail(InMemorySportConnectRepository.DEMO_ADMIN_EMAIL) == null) {
                    seedDemoAccount(
                        email = InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
                        document = InMemorySportConnectRepository.DEMO_ADMIN_DOCUMENT,
                        password = InMemorySportConnectRepository.DEMO_ADMIN_PASSWORD,
                        firstName = "Administrador",
                        lastName = "Demo",
                        phone = "900000002",
                        district = "Lima",
                        role = UserRole.VENUE_ADMIN
                    )
                }
            }
            initialized = true
        }
    }

    private suspend fun seedDemoAccount(
        email: String,
        document: String,
        password: String,
        firstName: String,
        lastName: String,
        phone: String,
        district: String,
        role: UserRole,
        sports: List<SportProfile> = emptyList()
    ) {
        val digest = withContext(Dispatchers.Default) {
            LocalPasswordHasher.hash(password)
        }
        dao.insertAccount(
            AccountEntity(
                email = email,
                document = document,
                passwordHash = digest.hash,
                passwordSalt = digest.salt,
                firstName = firstName,
                lastName = lastName,
                phone = phone,
                district = district,
                role = role.name
            )
        )
        if (sports.isNotEmpty()) {
            dao.insertAccountSports(
                sports.map { sport ->
                    AccountSportEntity(email, sport.sport, sport.level.name)
                }
            )
        }
    }

    private suspend fun requireVenueAdmin(email: String) {
        val account = dao.getAccountByEmail(email.trim().lowercase())
        if (account?.role != UserRole.VENUE_ADMIN.name) {
            throw RepositoryException("Esta función requiere una cuenta de administrador.")
        }
    }
}

private fun AccountWithSports.toDomain() = UserProfile(
    email = account.email,
    firstName = account.firstName,
    lastName = account.lastName,
    document = account.document,
    phone = account.phone,
    district = account.district,
    role = UserRole.valueOf(account.role),
    sports = sports.map { SportProfile(it.sport, SportLevel.valueOf(it.level)) }
)

private fun Court.toEntity() = CourtEntity(
    name = name,
    venue = venue,
    address = address,
    sport = sport,
    surface = surface,
    features = features,
    hourlyPricePEN = hourlyPricePEN,
    capacity = capacity,
    conditions = conditions
)

private fun Court.toSlotEntities(): List<CourtSlotEntity> =
    scheduleByDay.flatMap { (day, slots) ->
        slots.map { slot ->
            CourtSlotEntity(
                courtName = name,
                dayKey = day,
                startMinutes = slot.startMinutes,
                endMinutes = slot.endMinutes,
                availability = slot.availability.name
            )
        }
    }

private fun ReservationEntity.toDomain() = Reservation(
    courtName = courtName,
    date = LocalDate.parse(date),
    startMinutes = startMinutes,
    endMinutes = endMinutes,
    amountPEN = amountPEN,
    status = ReservationStatus.valueOf(status),
    id = id,
    ownerEmail = ownerEmail,
    receiptUri = receiptUri,
    createdAtEpochMillis = createdAtEpochMillis,
    receiptDeadlineEpochMillis = receiptDeadlineEpochMillis,
    reviewDeadlineEpochMillis = reviewDeadlineEpochMillis,
    reviewReason = reviewReason,
    passToken = passToken,
    cancellationLate = cancellationLate
)

private val ACTIVE_RESERVATION_STATUSES = setOf(
    ReservationStatus.PENDING_RECEIPT.name,
    ReservationStatus.IN_REVIEW.name,
    ReservationStatus.CONFIRMED.name
)

private const val RECEIPT_WINDOW_MILLIS = 30 * 60 * 1000L
private const val REVIEW_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
private const val CANCELLATION_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
