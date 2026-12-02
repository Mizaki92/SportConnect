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
import com.grupo2.sportconnect.domain.model.SportLevel
import com.grupo2.sportconnect.domain.model.SportProfile
import com.grupo2.sportconnect.domain.model.TimeSlot
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.UserRole
import com.grupo2.sportconnect.domain.repository.AuthRepository
import com.grupo2.sportconnect.domain.repository.CourtRepository
import com.grupo2.sportconnect.domain.usecase.IsReservationAvailableUseCase
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

class RoomSportConnectRepository(
    private val database: SportConnectDatabase,
    private val isReservationAvailable: IsReservationAvailableUseCase =
        IsReservationAvailableUseCase()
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
        return dao.getReservations().map { it.toDomain() }
    }

    override suspend fun requestReservation(request: ReservationRequest): Boolean {
        initializeIfNeeded()
        return database.withTransaction {
            val reservationsForCourt = dao.getReservations()
                .filter { it.courtName == request.court.name }
                .map(ReservationEntity::toDomain)
            if (!isReservationAvailable(request, reservationsForCourt)) {
                return@withTransaction false
            }

            dao.insertReservation(
                ReservationEntity(
                    courtName = request.court.name,
                    date = request.date.toString(),
                    startMinutes = request.slot.startMinutes,
                    endMinutes = request.slot.endMinutes,
                    amountPEN = request.court.hourlyPricePEN,
                    status = if (request.court.hourlyPricePEN == 0) {
                        ReservationStatus.CONFIRMED.name
                    } else {
                        ReservationStatus.PENDING_RECEIPT.name
                    }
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
    status = ReservationStatus.valueOf(status)
)
