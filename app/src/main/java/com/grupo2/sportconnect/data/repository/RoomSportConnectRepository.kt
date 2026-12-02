package com.grupo2.sportconnect.data.repository

import androidx.room.withTransaction
import com.grupo2.sportconnect.data.local.AccountEntity
import com.grupo2.sportconnect.data.local.AccountSportEntity
import com.grupo2.sportconnect.data.local.AccountWithSports
import com.grupo2.sportconnect.data.local.AttendanceAuditEntity
import com.grupo2.sportconnect.data.local.AttendanceRecordEntity
import com.grupo2.sportconnect.data.local.CourtEntity
import com.grupo2.sportconnect.data.local.CourtSlotEntity
import com.grupo2.sportconnect.data.local.CommunityGameEntity
import com.grupo2.sportconnect.data.local.CommunityGameParticipantEntity
import com.grupo2.sportconnect.data.local.CommunityGameWithReservation
import com.grupo2.sportconnect.data.local.RecoveryRequestEntity
import com.grupo2.sportconnect.data.local.ReservationEntity
import com.grupo2.sportconnect.data.local.SportConnectDatabase
import com.grupo2.sportconnect.data.local.SpaceBlockEntity
import com.grupo2.sportconnect.data.local.WorkshopEntity
import com.grupo2.sportconnect.data.local.WorkshopSessionEntity
import com.grupo2.sportconnect.data.local.WorkshopSessionWithWorkshop
import com.grupo2.sportconnect.data.security.LocalPasswordHasher
import com.grupo2.sportconnect.data.security.PasswordDigest
import com.grupo2.sportconnect.domain.model.AthleteRegistration
import com.grupo2.sportconnect.domain.model.AdminAgendaItem
import com.grupo2.sportconnect.domain.model.AdminAttendee
import com.grupo2.sportconnect.domain.model.ActivityType
import com.grupo2.sportconnect.domain.model.AttendanceAuditEntry
import com.grupo2.sportconnect.domain.model.AttendanceMethod
import com.grupo2.sportconnect.domain.model.AttendanceStatus
import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.CommunityGame
import com.grupo2.sportconnect.domain.model.CommunityGameDraft
import com.grupo2.sportconnect.domain.model.CommunityGameParticipant
import com.grupo2.sportconnect.domain.model.CommunityGameStatus
import com.grupo2.sportconnect.domain.model.GameMembershipStatus
import com.grupo2.sportconnect.domain.model.PasswordRecoveryRequest
import com.grupo2.sportconnect.domain.model.RecoveryIdentifierType
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.NoShowIncident
import com.grupo2.sportconnect.domain.model.ParticipationStatus
import com.grupo2.sportconnect.domain.model.SlotAvailability
import com.grupo2.sportconnect.domain.model.SpaceBlock
import com.grupo2.sportconnect.domain.model.SpaceBlockDraft
import com.grupo2.sportconnect.domain.model.activityStartEpochMillis
import com.grupo2.sportconnect.domain.model.SportLevel
import com.grupo2.sportconnect.domain.model.SportProfile
import com.grupo2.sportconnect.domain.model.TimeSlot
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.UserRole
import com.grupo2.sportconnect.domain.model.Workshop
import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft
import com.grupo2.sportconnect.domain.model.WorkshopSessionStatus
import com.grupo2.sportconnect.domain.model.intervalsOverlap
import com.grupo2.sportconnect.domain.model.isValidAt
import com.grupo2.sportconnect.domain.repository.AuthRepository
import com.grupo2.sportconnect.domain.repository.CourtRepository
import com.grupo2.sportconnect.domain.repository.CommunityGameRepository
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.repository.ParticipationRestrictionRepository
import com.grupo2.sportconnect.domain.repository.VenueAdminRepository
import com.grupo2.sportconnect.domain.repository.WorkshopRepository
import com.grupo2.sportconnect.domain.usecase.IsReservationAvailableUseCase
import com.grupo2.sportconnect.domain.usecase.NoShowRestrictionPolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Clock
import java.time.ZoneId
import java.util.UUID

class RoomSportConnectRepository(
    private val database: SportConnectDatabase,
    private val isReservationAvailable: IsReservationAvailableUseCase =
        IsReservationAvailableUseCase(),
    private val clock: Clock = Clock.systemUTC()
) : CourtRepository, AuthRepository, WorkshopRepository, CommunityGameRepository,
    VenueAdminRepository, ParticipationRestrictionRepository {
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
                    },
                blockedIntervals = dao.getActiveSpaceBlocks(row.court.name).map {
                    it.toDomain()
                }
            )
        }
    }

    override suspend fun getParticipationStatus(email: String): ParticipationStatus {
        initializeIfNeeded()
        val normalizedEmail = email.trim().lowercase()
        if (normalizedEmail.isBlank() || dao.getAccountByEmail(normalizedEmail) == null) {
            throw RepositoryException("No se encontró una cuenta para consultar las inasistencias.")
        }
        return calculateParticipationStatus(normalizedEmail, clock.millis())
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

    override suspend fun getAdminAgenda(adminEmail: String): List<AdminAgendaItem> {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        dao.expireReservations(clock.millis())
        return dao.getReservations().map { reservation ->
            val court = dao.getCourt(reservation.courtName)
                ?: throw RepositoryException("No se encontró el espacio de la actividad.")
            val attendeeRoles = linkedMapOf(
                reservation.ownerEmail to if (reservation.activityType == ActivityType.COURT.name) {
                    "Responsable"
                } else {
                    "Inscrito"
                }
            )
            if (reservation.activityType == ActivityType.COURT.name) {
                dao.getCommunityGameForReservation(reservation.id)?.let { game ->
                    dao.getCommunityGameParticipants(game.id).forEach { participant ->
                        attendeeRoles.putIfAbsent(
                            participant.participant.email,
                            "Jugador de Busco Equipo"
                        )
                    }
                }
            }
            val attendance = dao.getAttendanceForReservation(reservation.id)
                .associateBy(AttendanceRecordEntity::attendeeEmail)
            val attendees = attendeeRoles.map { (email, roleLabel) ->
                val account = dao.getAccountByEmail(email)
                    ?: throw RepositoryException("No se encontró la cuenta de un asistente.")
                val record = attendance[email]
                AdminAttendee(
                    email = email,
                    displayName = listOf(account.firstName, account.lastName)
                        .filter(String::isNotBlank)
                        .joinToString(" ")
                        .ifBlank { account.email },
                    roleLabel = roleLabel,
                    attendanceStatus = record?.status?.let(AttendanceStatus::valueOf),
                    recordedAtEpochMillis = record?.recordedAtEpochMillis
                )
            }
            AdminAgendaItem(
                reservation = reservation.toDomain(),
                venue = court.venue,
                sport = court.sport,
                attendees = attendees,
                workshopSessionStatus = reservation.workshopSessionId?.let { sessionId ->
                    dao.getWorkshopSession(sessionId)?.session?.status
                        ?.let(WorkshopSessionStatus::valueOf)
                }
            )
        }
    }

    override suspend fun getAdminWorkshopSessions(adminEmail: String): List<WorkshopSession> {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        dao.expireReservations(clock.millis())
        return dao.getWorkshopSessions().map { row ->
            row.toDomain(dao.getActiveEnrollmentCount(row.session.id))
        }
    }

    override suspend fun getAttendanceAudit(adminEmail: String): List<AttendanceAuditEntry> {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return dao.getAttendanceAudit().map { entry ->
            AttendanceAuditEntry(
                id = entry.id,
                reservationId = entry.reservationId,
                attendeeEmail = entry.attendeeEmail,
                actorEmail = entry.actorEmail,
                action = entry.action,
                previousStatus = entry.previousStatus?.let(AttendanceStatus::valueOf),
                newStatus = AttendanceStatus.valueOf(entry.newStatus),
                reason = entry.reason,
                createdAtEpochMillis = entry.createdAtEpochMillis
            )
        }
    }

    override suspend fun checkInWithPass(
        adminEmail: String,
        venue: String,
        token: String
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val reservation = dao.getReservationByPassToken(token.trim())
                ?: return@withTransaction false
            val court = dao.getCourt(reservation.courtName)
                ?: return@withTransaction false
            val now = clock.millis()
            val domainReservation = reservation.toDomain()
            if (court.venue != venue.trim() ||
                reservation.status != ReservationStatus.CONFIRMED.name ||
                !domainReservation.isWithinAttendanceWindow(now) ||
                !isExpectedAttendee(reservation, reservation.ownerEmail)
            ) {
                return@withTransaction false
            }
            addAttendanceRecord(
                reservation = reservation,
                attendeeEmail = reservation.ownerEmail,
                adminEmail = adminEmail,
                status = AttendanceStatus.PRESENT,
                method = AttendanceMethod.QR,
                action = "CHECK_IN_QR",
                reason = "Ingreso validado mediante QR"
            )
        }
    }

    override suspend fun recordManualAttendance(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        reason: String
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val reservation = dao.getReservation(reservationId)
                ?: return@withTransaction false
            val email = attendeeEmail.trim().lowercase()
            val now = clock.millis()
            if (reason.isBlank() ||
                reservation.status != ReservationStatus.CONFIRMED.name ||
                !reservation.toDomain().isWithinAttendanceWindow(now) ||
                !isExpectedAttendee(reservation, email) ||
                dao.getAttendance(reservationId, email) != null
            ) {
                return@withTransaction false
            }
            addAttendanceRecord(
                reservation,
                email,
                adminEmail,
                AttendanceStatus.PRESENT,
                AttendanceMethod.MANUAL,
                "CHECK_IN_MANUAL",
                reason.trim()
            )
        }
    }

    override suspend fun correctAttendance(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        status: AttendanceStatus,
        reason: String
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val previous = dao.getAttendance(reservationId, attendeeEmail.trim().lowercase())
                ?: return@withTransaction false
            if (reason.isBlank() || previous.status == status.name) {
                return@withTransaction false
            }
            val now = clock.millis()
            dao.updateAttendance(
                previous.copy(
                    status = status.name,
                    method = AttendanceMethod.CORRECTION.name,
                    recordedAtEpochMillis = now,
                    recordedByEmail = adminEmail.trim().lowercase(),
                    reason = reason.trim()
                )
            )
            addAttendanceAudit(
                reservationId = reservationId,
                attendeeEmail = previous.attendeeEmail,
                adminEmail = adminEmail,
                action = "ATTENDANCE_CORRECTION",
                previousStatus = AttendanceStatus.valueOf(previous.status),
                newStatus = status,
                reason = reason.trim()
            )
            true
        }
    }

    override suspend fun closeAttendance(adminEmail: String, reservationId: Long): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val reservation = dao.getReservation(reservationId)
                ?: return@withTransaction false
            closeReservationAttendance(reservation, adminEmail)
        }
    }

    override suspend fun closeWorkshopAttendance(adminEmail: String, sessionId: Long): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val session = dao.getWorkshopSession(sessionId)?.session
                ?: return@withTransaction false
            if (session.status == WorkshopSessionStatus.CANCELLED.name ||
                session.date.toActivityStartEpochMillis(session.endMinutes) > clock.millis()
            ) {
                return@withTransaction false
            }
            dao.getActiveWorkshopEnrollments(sessionId)
                .filter { it.status == ReservationStatus.CONFIRMED.name }
                .forEach { closeReservationAttendance(it, adminEmail) }
            true
        }
    }

    override suspend fun cancelReservationByAdmin(
        adminEmail: String,
        reservationId: Long,
        reason: String
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val now = clock.millis()
            dao.expireReservations(now)
            val reservation = dao.getReservation(reservationId)
                ?: return@withTransaction false
            if (reason.isBlank() ||
                reservation.status !in ACTIVE_RESERVATION_STATUSES ||
                reservation.toDomain().activityStartEpochMillis() <= now
            ) {
                return@withTransaction false
            }
            dao.updateReservation(
                reservation.copy(
                    status = ReservationStatus.CANCELLED.name,
                    passToken = null,
                    cancellationLate = false,
                    cancellationReason = reason.trim(),
                    cancelledByEmail = adminEmail.trim().lowercase(),
                    cancelledAtEpochMillis = now
                )
            )
            dao.getCommunityGameForReservation(reservationId)?.let { game ->
                dao.updateCommunityGame(game.copy(status = CommunityGameStatus.CANCELLED.name))
                dao.cancelCommunityGameParticipants(game.id)
            }
            true
        }
    }

    override suspend fun cancelWorkshopSessionByAdmin(
        adminEmail: String,
        sessionId: Long,
        reason: String
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val now = clock.millis()
            dao.expireReservations(now)
            val session = dao.getWorkshopSession(sessionId)?.session
                ?: return@withTransaction false
            if (reason.isBlank() ||
                session.status == WorkshopSessionStatus.CANCELLED.name ||
                session.date.toActivityStartEpochMillis(session.startMinutes) <= now
            ) {
                return@withTransaction false
            }
            dao.updateWorkshopSession(
                session.copy(
                    status = WorkshopSessionStatus.CANCELLED.name,
                    cancellationReason = reason.trim(),
                    cancelledByEmail = adminEmail.trim().lowercase(),
                    cancelledAtEpochMillis = now
                )
            )
            dao.getActiveWorkshopEnrollments(sessionId).forEach { enrollment ->
                dao.updateReservation(
                    enrollment.copy(
                        status = ReservationStatus.CANCELLED.name,
                        passToken = null,
                        cancellationLate = false,
                        cancellationReason = reason.trim(),
                        cancelledByEmail = adminEmail.trim().lowercase(),
                        cancelledAtEpochMillis = now
                    )
                )
            }
            true
        }
    }

    override suspend fun getSpaceBlocks(adminEmail: String): List<SpaceBlock> {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return dao.getSpaceBlocks().map(SpaceBlockEntity::toDomain)
    }

    override suspend fun createSpaceBlock(
        adminEmail: String,
        draft: SpaceBlockDraft
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        if (draft.reason.isBlank() ||
            draft.startMinutes !in 0 until 1440 ||
            draft.endMinutes !in 1..1440 ||
            draft.startMinutes >= draft.endMinutes ||
            draft.date.toActivityStartEpochMillis(draft.startMinutes) <= clock.millis()
        ) {
            return false
        }
        return database.withTransaction {
            val court = dao.getCourt(draft.courtName) ?: return@withTransaction false
            val date = draft.date.toString()
            if (dao.getOverlappingSpaceBlock(
                    court.name,
                    date,
                    draft.startMinutes,
                    draft.endMinutes
                ) != null
            ) {
                return@withTransaction false
            }
            val now = clock.millis()
            val reason = draft.reason.trim()
            val admin = adminEmail.trim().lowercase()
            val affectedReservations = dao.getActiveReservationsForSpaceDate(court.name, date)
                .filter {
                    intervalsOverlap(
                        it.startMinutes,
                        it.endMinutes,
                        draft.startMinutes,
                        draft.endMinutes
                    )
                }
            val affectedSessions = dao.getOverlappingWorkshopSessions(
                court.name,
                date,
                draft.startMinutes,
                draft.endMinutes
            )
            affectedSessions.forEach { session ->
                dao.updateWorkshopSession(
                    session.copy(
                        status = WorkshopSessionStatus.CANCELLED.name,
                        cancellationReason = reason,
                        cancelledByEmail = admin,
                        cancelledAtEpochMillis = now
                    )
                )
                dao.getActiveWorkshopEnrollments(session.id).forEach { enrollment ->
                    dao.updateReservation(
                        enrollment.copy(
                            status = ReservationStatus.CANCELLED.name,
                            passToken = null,
                            cancellationLate = false,
                            cancellationReason = reason,
                            cancelledByEmail = admin,
                            cancelledAtEpochMillis = now
                        )
                    )
                }
            }
            affectedReservations.forEach { reservation ->
                dao.updateReservation(
                    reservation.copy(
                        status = ReservationStatus.CANCELLED.name,
                        passToken = null,
                        cancellationLate = false,
                        cancellationReason = reason,
                        cancelledByEmail = admin,
                        cancelledAtEpochMillis = now
                    )
                )
                if (reservation.activityType == ActivityType.COURT.name) {
                    dao.getCommunityGameForReservation(reservation.id)?.let { game ->
                        dao.updateCommunityGame(
                            game.copy(status = CommunityGameStatus.CANCELLED.name)
                        )
                        dao.cancelCommunityGameParticipants(game.id)
                    }
                }
            }
            dao.insertSpaceBlock(
                SpaceBlockEntity(
                    courtName = court.name,
                    date = date,
                    startMinutes = draft.startMinutes,
                    endMinutes = draft.endMinutes,
                    reason = reason,
                    createdByEmail = admin,
                    createdAtEpochMillis = now
                )
            )
            true
        }
    }

    override suspend fun removeSpaceBlock(
        adminEmail: String,
        blockId: Long,
        reason: String
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val block = dao.getSpaceBlock(blockId)
                ?: return@withTransaction false
            val now = clock.millis()
            if (reason.isBlank() || !block.isActive ||
                block.date.toActivityStartEpochMillis(block.startMinutes) <= now
            ) {
                return@withTransaction false
            }
            dao.updateSpaceBlock(
                block.copy(
                    isActive = false,
                    removedByEmail = adminEmail.trim().lowercase(),
                    removedAtEpochMillis = now,
                    removalReason = reason.trim()
                )
            )
            true
        }
    }

    override suspend fun updateCourtCapacity(
        adminEmail: String,
        courtName: String,
        capacity: Int
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        if (capacity <= 0) return false
        return database.withTransaction {
            val court = dao.getCourt(courtName) ?: return@withTransaction false
            if (capacity == court.capacity) return@withTransaction true
            val now = clock.millis()
            for (game in dao.getCommunityGames()) {
                if (game.status == CommunityGameStatus.CANCELLED.name) continue
                val reservation = dao.getReservation(game.reservationId) ?: continue
                if (reservation.courtName != courtName ||
                    reservation.status != ReservationStatus.CONFIRMED.name ||
                    reservation.toDomain().activityStartEpochMillis() <= now
                ) {
                    continue
                }
                val committedPlaces = 1 + game.confirmedFriends +
                    dao.getCommunityGameParticipantCount(game.id)
                if (capacity < committedPlaces) return@withTransaction false
            }
            for (session in dao.getWorkshopSessions()) {
                if (session.session.courtName == courtName &&
                    session.session.status != WorkshopSessionStatus.CANCELLED.name &&
                    session.session.date.toActivityStartEpochMillis(session.session.startMinutes) > now &&
                    dao.getActiveEnrollmentCount(session.session.id) > capacity
                ) {
                    return@withTransaction false
                }
            }
            dao.updateCourt(court.copy(capacity = capacity))
            dao.getWorkshopSessions()
                .filter {
                    it.session.courtName == courtName &&
                        it.session.status != WorkshopSessionStatus.CANCELLED.name &&
                        it.session.capacity > capacity
                }
                .forEach { row ->
                    dao.updateWorkshopSession(row.session.copy(capacity = capacity))
                }
            true
        }
    }

    override suspend fun getWorkshopSessions(): List<WorkshopSession> {
        initializeIfNeeded()
        dao.expireReservations(clock.millis())
        return dao.getWorkshopSessions().map { row ->
            row.toDomain(dao.getActiveEnrollmentCount(row.session.id))
        }
    }

    override suspend fun getOpenCommunityGames(): List<CommunityGame> {
        initializeIfNeeded()
        dao.expireReservations(clock.millis())
        val now = clock.millis()
        val openGames = dao.getOpenCommunityGames().filter { row ->
            row.reservation.status == ReservationStatus.CONFIRMED.name &&
                row.reservation.activityType == ActivityType.COURT.name &&
                row.reservation.toDomain().activityStartEpochMillis() > now
        }
        val games = mutableListOf<CommunityGame>()
        for (row in openGames) games += row.toDomain()
        return games
    }

    override suspend fun getMyCommunityGames(email: String): List<CommunityGame> {
        initializeIfNeeded()
        dao.expireReservations(clock.millis())
        val normalizedEmail = email.trim().lowercase()
        val rows = dao.getCommunityGamesForMember(normalizedEmail)
        val games = mutableListOf<CommunityGame>()
        for (row in rows) {
            val membership = dao.getCommunityGameMembership(row.game.id, normalizedEmail)
                ?.status?.let(GameMembershipStatus::valueOf)
            games += row.toDomain(membership)
        }
        return games
    }

    override suspend fun createCommunityGame(
        draft: CommunityGameDraft,
        organizerEmail: String
    ): Boolean {
        initializeIfNeeded()
        val normalizedEmail = organizerEmail.trim().lowercase()
        return database.withTransaction {
            val reservation = dao.getReservation(draft.reservationId)
                ?: return@withTransaction false
            val court = dao.getCourt(reservation.courtName)
                ?: return@withTransaction false
            val now = clock.millis()
            val reservedPlaces =
                1L + draft.confirmedFriends.toLong() + draft.openSlots.toLong()
            if (dao.getAccountByEmail(normalizedEmail)?.role != UserRole.ATHLETE.name ||
                reservation.ownerEmail != normalizedEmail ||
                reservation.status != ReservationStatus.CONFIRMED.name ||
                reservation.activityType != ActivityType.COURT.name ||
                reservation.toDomain().activityStartEpochMillis() <= now ||
                draft.level.isBlank() ||
                draft.description.isBlank() ||
                draft.confirmedFriends < 0 ||
                draft.openSlots <= 0 ||
                draft.contributionPEN < 0 ||
                reservedPlaces > court.capacity.toLong() ||
                dao.getCommunityGameForReservation(reservation.id) != null
            ) {
                return@withTransaction false
            }
            dao.insertCommunityGame(
                CommunityGameEntity(
                    reservationId = reservation.id,
                    organizerEmail = normalizedEmail,
                    level = draft.level.trim(),
                    description = draft.description.trim(),
                    confirmedFriends = draft.confirmedFriends,
                    openSlots = draft.openSlots,
                    contributionPEN = draft.contributionPEN,
                    status = CommunityGameStatus.OPEN.name,
                    createdAtEpochMillis = now
                )
            )
            true
        }
    }

    override suspend fun joinCommunityGame(gameId: Long, email: String): Boolean {
        initializeIfNeeded()
        val normalizedEmail = email.trim().lowercase()
        return database.withTransaction {
            val game = dao.getCommunityGame(gameId) ?: return@withTransaction false
            val reservation = dao.getReservation(game.reservationId)
                ?: return@withTransaction false
            val now = clock.millis()
            val account = dao.getAccountByEmail(normalizedEmail)
            val existingMembership = dao.getCommunityGameMembership(gameId, normalizedEmail)
            val court = dao.getCourt(reservation.courtName)
            if (account?.role == UserRole.ATHLETE.name) {
                ensureNotRestricted(normalizedEmail, now)
            }
            if (account?.role != UserRole.ATHLETE.name ||
                game.status != CommunityGameStatus.OPEN.name ||
                reservation.status != ReservationStatus.CONFIRMED.name ||
                reservation.toDomain().activityStartEpochMillis() <= now ||
                game.organizerEmail == normalizedEmail ||
                existingMembership?.status == GameMembershipStatus.JOINED.name ||
                dao.getCommunityGameParticipantCount(gameId) >= game.openSlots ||
                court == null ||
                1 + game.confirmedFriends + dao.getCommunityGameParticipantCount(gameId) >=
                    court.capacity
            ) {
                return@withTransaction false
            }
            if (existingMembership == null) {
                dao.insertCommunityGameParticipant(
                    CommunityGameParticipantEntity(
                        gameId = gameId,
                        email = normalizedEmail,
                        status = GameMembershipStatus.JOINED.name,
                        joinedAtEpochMillis = now
                    )
                )
            } else {
                dao.updateCommunityGameParticipant(
                    existingMembership.copy(
                        status = GameMembershipStatus.JOINED.name,
                        joinedAtEpochMillis = now
                    )
                )
            }
            true
        }
    }

    override suspend fun leaveCommunityGame(gameId: Long, email: String): Boolean {
        initializeIfNeeded()
        val normalizedEmail = email.trim().lowercase()
        return database.withTransaction {
            val game = dao.getCommunityGame(gameId) ?: return@withTransaction false
            val reservation = dao.getReservation(game.reservationId)
                ?: return@withTransaction false
            val membership = dao.getCommunityGameMembership(gameId, normalizedEmail)
                ?: return@withTransaction false
            if (membership.status != GameMembershipStatus.JOINED.name ||
                game.organizerEmail == normalizedEmail ||
                reservation.toDomain().activityStartEpochMillis() <= clock.millis() ||
                game.status == CommunityGameStatus.CANCELLED.name
            ) {
                return@withTransaction false
            }
            dao.updateCommunityGameParticipant(
                membership.copy(status = GameMembershipStatus.LEFT.name)
            )
            true
        }
    }

    override suspend fun closeCommunityGame(gameId: Long, organizerEmail: String): Boolean {
        initializeIfNeeded()
        val normalizedEmail = organizerEmail.trim().lowercase()
        return database.withTransaction {
            val game = dao.getCommunityGame(gameId) ?: return@withTransaction false
            val reservation = dao.getReservation(game.reservationId)
                ?: return@withTransaction false
            if (game.organizerEmail != normalizedEmail ||
                game.status != CommunityGameStatus.OPEN.name ||
                reservation.status != ReservationStatus.CONFIRMED.name ||
                reservation.toDomain().activityStartEpochMillis() <= clock.millis()
            ) {
                return@withTransaction false
            }
            dao.updateCommunityGame(game.copy(status = CommunityGameStatus.CLOSED.name))
            true
        }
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
            ensureNotRestricted(normalizedEmail, now)
            val activityStart = request.activityStartEpochMillis()
            if (activityStart <= now) return@withTransaction false
            if (dao.getOverlappingSpaceBlock(
                    request.court.name,
                    request.date.toString(),
                    request.slot.startMinutes,
                    request.slot.endMinutes
                ) != null
            ) {
                return@withTransaction false
            }
            if (dao.getOverlappingWorkshopSessions(
                    request.court.name,
                    request.date.toString(),
                    request.slot.startMinutes,
                    request.slot.endMinutes
                ).isNotEmpty()
            ) {
                return@withTransaction false
            }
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

    override suspend fun createWorkshopSession(
        draft: WorkshopSessionDraft,
        adminEmail: String
    ): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        if (!draft.isValidAt(clock.millis())) return false
        return database.withTransaction {
            val court = dao.getCourt(draft.courtName) ?: return@withTransaction false
            if (draft.capacity > court.capacity ||
                dao.getOverlappingSpaceBlock(
                    draft.courtName,
                    draft.date.toString(),
                    draft.startMinutes,
                    draft.endMinutes
                ) != null
            ) {
                return@withTransaction false
            }
            val date = draft.date.toString()
            val reservationConflict = dao.getActiveReservationsForSpaceDate(
                draft.courtName,
                date
            ).any {
                intervalsOverlap(
                    it.startMinutes,
                    it.endMinutes,
                    draft.startMinutes,
                    draft.endMinutes
                )
            }
            val sessionConflict = dao.getOverlappingWorkshopSessions(
                draft.courtName,
                date,
                draft.startMinutes,
                draft.endMinutes
            ).isNotEmpty()
            if (reservationConflict || sessionConflict) return@withTransaction false

            val workshopId = dao.insertWorkshop(draft.toWorkshopEntity())
            dao.insertWorkshopSession(draft.toSessionEntity(workshopId))
            true
        }
    }

    override suspend fun enrollWorkshopSession(sessionId: Long, ownerEmail: String): Boolean {
        initializeIfNeeded()
        val normalizedEmail = ownerEmail.trim().lowercase()
        return database.withTransaction {
            val now = clock.millis()
            dao.expireReservations(now)
            val account = dao.getAccountByEmail(normalizedEmail)
            if (account?.role != UserRole.ATHLETE.name) return@withTransaction false
            ensureNotRestricted(normalizedEmail, now)
            val row = dao.getWorkshopSession(sessionId) ?: return@withTransaction false
            val session = row.session
            val workshop = row.workshop
            val startsAt = session.date.toActivityStartEpochMillis(session.startMinutes)
            if (session.status != WorkshopSessionStatus.OPEN.name ||
                startsAt <= now ||
                dao.getActiveEnrollmentCountForOwner(sessionId, normalizedEmail) > 0 ||
                dao.getActiveEnrollmentCount(sessionId) >= session.capacity
            ) {
                return@withTransaction false
            }
            val isFree = workshop.pricePEN == 0
            dao.insertReservation(
                ReservationEntity(
                    courtName = session.courtName,
                    date = session.date,
                    startMinutes = session.startMinutes,
                    endMinutes = session.endMinutes,
                    amountPEN = workshop.pricePEN,
                    status = if (isFree) {
                        ReservationStatus.CONFIRMED.name
                    } else {
                        ReservationStatus.PENDING_RECEIPT.name
                    },
                    ownerEmail = normalizedEmail,
                    createdAtEpochMillis = now,
                    receiptDeadlineEpochMillis = if (isFree) null else {
                        minOf(now + RECEIPT_WINDOW_MILLIS, startsAt)
                    },
                    passToken = if (isFree) UUID.randomUUID().toString() else null,
                    activityType = ActivityType.WORKSHOP.name,
                    activityName = workshop.name,
                    workshopSessionId = sessionId
                )
            )
            true
        }
    }

    override suspend fun closeWorkshopSession(sessionId: Long, adminEmail: String): Boolean {
        initializeIfNeeded()
        requireVenueAdmin(adminEmail)
        return database.withTransaction {
            val row = dao.getWorkshopSession(sessionId) ?: return@withTransaction false
            if (row.session.status != WorkshopSessionStatus.OPEN.name ||
                row.session.date.toActivityStartEpochMillis(row.session.startMinutes) <= clock.millis()
            ) {
                return@withTransaction false
            }
            dao.updateWorkshopSession(row.session.copy(status = WorkshopSessionStatus.CLOSED.name))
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
                        domainReservation.activityStartEpochMillis() - CANCELLATION_WINDOW_MILLIS,
                    cancelledByEmail = normalizedEmail,
                    cancelledAtEpochMillis = now
                )
            )
            dao.getCommunityGameForReservation(reservation.id)?.let { game ->
                dao.updateCommunityGame(game.copy(status = CommunityGameStatus.CANCELLED.name))
                dao.cancelCommunityGameParticipants(game.id)
            }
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
                if (dao.getWorkshopCount() == 0) {
                    val today = LocalDate.now(clock.withZone(SPORTCONNECT_ZONE))
                    InMemorySportConnectRepository.demoWorkshopSessionDrafts(today)
                        .forEach { draft ->
                            val workshopId = dao.insertWorkshop(draft.toWorkshopEntity())
                            dao.insertWorkshopSession(draft.toSessionEntity(workshopId))
                        }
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

    private suspend fun ensureNotRestricted(email: String, nowEpochMillis: Long) {
        calculateParticipationStatus(email, nowEpochMillis)
            .activeRestrictionAt(nowEpochMillis)
            ?.let { throw RepositoryException(it.userMessage()) }
    }

    private suspend fun calculateParticipationStatus(
        email: String,
        nowEpochMillis: Long
    ): ParticipationStatus {
        val absences = dao.getAbsencePolicyRows(email).mapNotNull { row ->
            if (row.attendeeEmail != row.ownerEmail ||
                row.activityType !in setOf(ActivityType.COURT.name, ActivityType.WORKSHOP.name)
            ) {
                return@mapNotNull null
            }
            NoShowIncident(
                reservationId = row.reservationId,
                activityName = row.activityName,
                activityDate = LocalDate.parse(row.date),
                activityStartMinutes = row.startMinutes,
                confirmedAtEpochMillis = row.recordedAtEpochMillis
            )
        }
        return NoShowRestrictionPolicy.evaluate(absences, nowEpochMillis)
    }

    private suspend fun requireVenueAdmin(email: String) {
        val account = dao.getAccountByEmail(email.trim().lowercase())
        if (account?.role != UserRole.VENUE_ADMIN.name) {
            throw RepositoryException("Esta función requiere una cuenta de administrador.")
        }
    }

    private suspend fun addAttendanceRecord(
        reservation: ReservationEntity,
        attendeeEmail: String,
        adminEmail: String,
        status: AttendanceStatus,
        method: AttendanceMethod,
        action: String,
        reason: String
    ): Boolean {
        val normalizedAttendee = attendeeEmail.trim().lowercase()
        val normalizedAdmin = adminEmail.trim().lowercase()
        if (dao.getAccountByEmail(normalizedAttendee) == null ||
            dao.getAttendance(reservation.id, normalizedAttendee) != null
        ) {
            return false
        }
        val now = clock.millis()
        dao.insertAttendance(
            AttendanceRecordEntity(
                reservationId = reservation.id,
                attendeeEmail = normalizedAttendee,
                status = status.name,
                method = method.name,
                recordedAtEpochMillis = now,
                recordedByEmail = normalizedAdmin,
                reason = reason
            )
        )
        addAttendanceAudit(
            reservationId = reservation.id,
            attendeeEmail = normalizedAttendee,
            adminEmail = normalizedAdmin,
            action = action,
            previousStatus = null,
            newStatus = status,
            reason = reason
        )
        return true
    }

    private suspend fun addAttendanceAudit(
        reservationId: Long,
        attendeeEmail: String,
        adminEmail: String,
        action: String,
        previousStatus: AttendanceStatus?,
        newStatus: AttendanceStatus,
        reason: String
    ) {
        dao.insertAttendanceAudit(
            AttendanceAuditEntity(
                reservationId = reservationId,
                attendeeEmail = attendeeEmail.trim().lowercase(),
                actorEmail = adminEmail.trim().lowercase(),
                action = action,
                previousStatus = previousStatus?.name,
                newStatus = newStatus.name,
                reason = reason,
                createdAtEpochMillis = clock.millis()
            )
        )
    }

    private suspend fun closeReservationAttendance(
        reservation: ReservationEntity,
        adminEmail: String
    ): Boolean {
        if (reservation.status != ReservationStatus.CONFIRMED.name ||
            LocalDate.parse(reservation.date)
                .toActivityStartEpochMillis(reservation.endMinutes) > clock.millis() ||
            (reservation.workshopSessionId?.let { sessionId ->
                dao.getWorkshopSession(sessionId)?.session?.status ==
                    WorkshopSessionStatus.CANCELLED.name
            } == true)
        ) {
            return false
        }
        expectedAttendeeEmails(reservation).forEach { email ->
            if (dao.getAttendance(reservation.id, email) == null) {
                addAttendanceRecord(
                    reservation = reservation,
                    attendeeEmail = email,
                    adminEmail = adminEmail,
                    status = AttendanceStatus.ABSENT,
                    method = AttendanceMethod.ACTIVITY_CLOSED,
                    action = "ACTIVITY_CLOSED",
                    reason = "Inasistencia confirmada al cierre de la actividad"
                )
            }
        }
        return true
    }

    private suspend fun expectedAttendeeEmails(
        reservation: ReservationEntity
    ): List<String> {
        val attendees = linkedSetOf(reservation.ownerEmail)
        if (reservation.activityType == ActivityType.COURT.name) {
            dao.getCommunityGameForReservation(reservation.id)
                ?.takeIf { it.status != CommunityGameStatus.CANCELLED.name }
                ?.let { game ->
                    dao.getCommunityGameParticipants(game.id)
                        .forEach { attendees += it.participant.email }
                }
        }
        return attendees.toList()
    }

    private suspend fun isExpectedAttendee(
        reservation: ReservationEntity,
        attendeeEmail: String
    ): Boolean {
        if (reservation.activityType == ActivityType.WORKSHOP.name) {
            return reservation.ownerEmail == attendeeEmail &&
                reservation.workshopSessionId?.let { sessionId ->
                    dao.getWorkshopSession(sessionId)?.session?.status !=
                        WorkshopSessionStatus.CANCELLED.name
                } == true
        }
        if (reservation.ownerEmail == attendeeEmail) return true
        val game = dao.getCommunityGameForReservation(reservation.id)
            ?: return false
        if (game.status == CommunityGameStatus.CANCELLED.name) return false
        return dao.getCommunityGameMembership(game.id, attendeeEmail)?.status ==
            GameMembershipStatus.JOINED.name
    }

        private suspend fun CommunityGameWithReservation.toDomain(
            membershipStatus: GameMembershipStatus? = null
        ): CommunityGame {
            val court = dao.getCourt(reservation.courtName)
                ?: throw RepositoryException("No se encontró el espacio de la reserva.")
            val organizer = dao.getAccountByEmail(game.organizerEmail)
                ?: throw RepositoryException("No se encontró la cuenta organizadora.")
            val participants = dao.getCommunityGameParticipants(game.id).map { participant ->
                CommunityGameParticipant(
                    email = participant.participant.email,
                    displayName = listOf(participant.firstName, participant.lastName)
                        .filter(String::isNotBlank)
                        .joinToString(" ")
                        .ifBlank { participant.participant.email },
                    district = participant.district
                )
            }
            return CommunityGame(
                id = game.id,
                reservationId = game.reservationId,
                organizerEmail = game.organizerEmail,
                organizerName = listOf(organizer.firstName, organizer.lastName)
                    .filter(String::isNotBlank)
                    .joinToString(" ")
                    .ifBlank { organizer.email },
                sport = court.sport,
                courtName = reservation.courtName,
                venue = court.venue,
                date = LocalDate.parse(reservation.date),
                startMinutes = reservation.startMinutes,
                endMinutes = reservation.endMinutes,
                courtCapacity = court.capacity,
                level = game.level,
                description = game.description,
                confirmedFriends = game.confirmedFriends,
                openSlots = game.openSlots,
                contributionPEN = game.contributionPEN,
                status = CommunityGameStatus.valueOf(game.status),
                participants = participants,
                membershipStatus = membershipStatus
            )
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
    cancellationLate = cancellationLate,
    activityType = ActivityType.valueOf(activityType),
    activityName = activityName.ifBlank { courtName },
    workshopSessionId = workshopSessionId,
    cancellationReason = cancellationReason,
    cancelledByEmail = cancelledByEmail,
    cancelledAtEpochMillis = cancelledAtEpochMillis
)

private fun SpaceBlockEntity.toDomain() = SpaceBlock(
    id = id,
    courtName = courtName,
    date = LocalDate.parse(date),
    startMinutes = startMinutes,
    endMinutes = endMinutes,
    reason = reason,
    createdByEmail = createdByEmail,
    createdAtEpochMillis = createdAtEpochMillis,
    isActive = isActive,
    removedByEmail = removedByEmail,
    removedAtEpochMillis = removedAtEpochMillis,
    removalReason = removalReason
)

private fun WorkshopSessionWithWorkshop.toDomain(enrolledCount: Int) = WorkshopSession(
    id = session.id,
    workshop = Workshop(
        id = workshop.id,
        name = workshop.name,
        sport = workshop.sport,
        description = workshop.description,
        level = workshop.level,
        requirements = workshop.requirements,
        instructor = workshop.instructor,
        pricePEN = workshop.pricePEN
    ),
    courtName = session.courtName,
    date = LocalDate.parse(session.date),
    startMinutes = session.startMinutes,
    endMinutes = session.endMinutes,
    capacity = session.capacity,
    enrolledCount = enrolledCount,
    status = WorkshopSessionStatus.valueOf(session.status),
    cancellationReason = session.cancellationReason,
    cancelledByEmail = session.cancelledByEmail,
    cancelledAtEpochMillis = session.cancelledAtEpochMillis
)

private fun WorkshopSessionDraft.toWorkshopEntity() = WorkshopEntity(
    name = workshopName.trim(),
    sport = sport.trim(),
    description = description.trim(),
    level = level.trim(),
    requirements = requirements.trim(),
    instructor = instructor.trim(),
    pricePEN = pricePEN
)

private fun WorkshopSessionDraft.toSessionEntity(workshopId: Long) = WorkshopSessionEntity(
    workshopId = workshopId,
    courtName = courtName.trim(),
    date = date.toString(),
    startMinutes = startMinutes,
    endMinutes = endMinutes,
    capacity = capacity,
    status = WorkshopSessionStatus.OPEN.name
)

private fun String.toActivityStartEpochMillis(startMinutes: Int): Long =
    LocalDate.parse(this).toActivityStartEpochMillis(startMinutes)

private fun LocalDate.toActivityStartEpochMillis(startMinutes: Int): Long =
    atStartOfDay()
        .plusMinutes(startMinutes.toLong())
        .atZone(SPORTCONNECT_ZONE)
        .toInstant()
        .toEpochMilli()

private fun Reservation.isWithinAttendanceWindow(nowEpochMillis: Long): Boolean {
    val start = activityStartEpochMillis()
    val end = date.toActivityStartEpochMillis(endMinutes)
    return nowEpochMillis >= start - ATTENDANCE_EARLY_WINDOW_MILLIS &&
        nowEpochMillis <= end
}

private val ACTIVE_RESERVATION_STATUSES = setOf(
    ReservationStatus.PENDING_RECEIPT.name,
    ReservationStatus.IN_REVIEW.name,
    ReservationStatus.CONFIRMED.name
)

private const val RECEIPT_WINDOW_MILLIS = 30 * 60 * 1000L
private const val REVIEW_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
private const val CANCELLATION_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
private const val ATTENDANCE_EARLY_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
private val SPORTCONNECT_ZONE: ZoneId = ZoneId.of("America/Lima")
