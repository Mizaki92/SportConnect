package com.grupo2.sportconnect.data.repository

import androidx.room.withTransaction
import com.grupo2.sportconnect.data.local.AccountEntity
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
import com.grupo2.sportconnect.domain.model.TimeSlot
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

    override suspend fun authenticate(email: String, password: String): Boolean {
        initializeIfNeeded()
        val account = dao.getAccountByEmail(email.trim().lowercase()) ?: return false
        return withContext(Dispatchers.Default) {
            LocalPasswordHasher.verify(
                password,
                PasswordDigest(account.passwordHash, account.passwordSalt)
            )
        }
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
                passwordSalt = digest.salt
            )
        ) != -1L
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
                    dao.insertAccount(demoAccountEntity())
                }
            }
            initialized = true
        }
    }

    private suspend fun demoAccountEntity(): AccountEntity {
        val digest = withContext(Dispatchers.Default) {
            LocalPasswordHasher.hash(InMemorySportConnectRepository.DEMO_PASSWORD)
        }
        return AccountEntity(
            email = InMemorySportConnectRepository.DEMO_EMAIL,
            document = InMemorySportConnectRepository.DEMO_DOCUMENT,
            passwordHash = digest.hash,
            passwordSalt = digest.salt
        )
    }
}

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
