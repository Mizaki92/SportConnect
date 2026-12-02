package com.grupo2.sportconnect.data.repository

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
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.NoShowIncident
import com.grupo2.sportconnect.domain.model.ParticipationStatus
import com.grupo2.sportconnect.domain.model.SpaceBlock
import com.grupo2.sportconnect.domain.model.SpaceBlockDraft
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
import com.grupo2.sportconnect.domain.repository.CommunityGameRepository
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.repository.ParticipationRestrictionRepository
import com.grupo2.sportconnect.domain.repository.VenueAdminRepository
import com.grupo2.sportconnect.domain.repository.WorkshopRepository
import com.grupo2.sportconnect.domain.usecase.IsReservationAvailableUseCase
import com.grupo2.sportconnect.domain.usecase.NoShowRestrictionPolicy
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class InMemorySportConnectRepository(
    private val isReservationAvailable: IsReservationAvailableUseCase =
        IsReservationAvailableUseCase(),
    private val clock: Clock = Clock.systemUTC()
) : CourtRepository, AuthRepository, WorkshopRepository, CommunityGameRepository,
    VenueAdminRepository, ParticipationRestrictionRepository {
    private val lock = Any()
    private val courts = demoCourts().toMutableList()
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
    private val communityGames = mutableListOf<StoredCommunityGame>()
    private var nextCommunityGameId = 1L
    private val attendanceRecords = mutableMapOf<Pair<Long, String>, StoredAttendance>()
    private val attendanceAudit = mutableListOf<AttendanceAuditEntry>()
    private var nextAttendanceAuditId = 1L
    private val spaceBlocks = mutableListOf<SpaceBlock>()
    private var nextSpaceBlockId = 1L

    init {
        demoWorkshopSessionDrafts(LocalDate.now(clock.withZone(SPORTCONNECT_ZONE)))
            .forEach(::addWorkshopSession)
    }

    override suspend fun getCourts(): List<Court> =
        synchronized(lock) {
            courts.map { court ->
                court.copy(
                    blockedIntervals = spaceBlocks.filter {
                        it.isActive && it.courtName == court.name
                    }
                )
            }
        }

    override suspend fun getWorkshopSessions(): List<WorkshopSession> =
        synchronized(lock) {
            expireReservations(clock.millis())
            workshopSessions.map { session ->
                session.copy(enrolledCount = activeEnrollmentCount(session.id))
            }
        }

    override suspend fun getOpenCommunityGames(): List<CommunityGame> =
        synchronized(lock) {
            communityGames.map { it.game }
                .filter { game ->
                    game.status == CommunityGameStatus.OPEN &&
                        game.reservationId.let { id ->
                            reservations.any { reservation ->
                                reservation.id == id &&
                                    reservation.status == ReservationStatus.CONFIRMED &&
                                    reservation.activityStartEpochMillis() > clock.millis()
                            }
                        }
                }
                .sortedWith(compareBy(CommunityGame::date, CommunityGame::startMinutes))
        }

    override suspend fun getMyCommunityGames(email: String): List<CommunityGame> =
        synchronized(lock) {
            val normalizedEmail = email.trim().lowercase()
            communityGames
                .filter { stored ->
                    stored.game.organizerEmail == normalizedEmail ||
                        stored.membershipStatuses.containsKey(normalizedEmail)
                }
                .sortedWith(compareBy({ it.game.date }, { it.game.startMinutes }))
                .map { stored ->
                    stored.game.copy(
                        membershipStatus = stored.membershipStatuses[normalizedEmail]
                    )
                }
        }

    override suspend fun createCommunityGame(
        draft: CommunityGameDraft,
        organizerEmail: String
    ): Boolean = synchronized(lock) {
        val normalizedEmail = organizerEmail.trim().lowercase()
        val reservation = reservations.firstOrNull { it.id == draft.reservationId }
            ?: return@synchronized false
        val court = courts.firstOrNull { it.name == reservation.courtName }
            ?: return@synchronized false
        val reservedPlaces =
            1L + draft.confirmedFriends.toLong() + draft.openSlots.toLong()
        val organizer = accounts[normalizedEmail]
            ?.takeIf { it.profile.role == UserRole.ATHLETE }
            ?: return@synchronized false
        if (reservation.ownerEmail != normalizedEmail ||
            reservation.status != ReservationStatus.CONFIRMED ||
            reservation.activityType != ActivityType.COURT ||
            reservation.activityStartEpochMillis() <= clock.millis() ||
            draft.level.isBlank() ||
            draft.description.isBlank() ||
            draft.confirmedFriends < 0 ||
            draft.openSlots <= 0 ||
            draft.contributionPEN < 0 ||
            reservedPlaces > court.capacity.toLong() ||
            communityGames.any { it.game.reservationId == reservation.id }
        ) {
            return@synchronized false
        }
        communityGames += StoredCommunityGame(
            game = CommunityGame(
                id = nextCommunityGameId++,
                reservationId = reservation.id,
                organizerEmail = normalizedEmail,
                organizerName = listOf(
                    organizer.profile.firstName,
                    organizer.profile.lastName
                ).filter(String::isNotBlank).joinToString(" ").ifBlank { normalizedEmail },
                sport = court.sport,
                courtName = court.name,
                venue = court.venue,
                date = reservation.date,
                startMinutes = reservation.startMinutes,
                endMinutes = reservation.endMinutes,
                courtCapacity = court.capacity,
                level = draft.level.trim(),
                description = draft.description.trim(),
                confirmedFriends = draft.confirmedFriends,
                openSlots = draft.openSlots,
                contributionPEN = draft.contributionPEN,
                status = CommunityGameStatus.OPEN
            )
        )
        true
    }

    override suspend fun joinCommunityGame(gameId: Long, email: String): Boolean =
        synchronized(lock) {
            val normalizedEmail = email.trim().lowercase()
            val stored = communityGames.firstOrNull { it.game.id == gameId }
                ?: return@synchronized false
            val game = stored.game
            val reservation = reservations.firstOrNull { it.id == game.reservationId }
            val account = accounts[normalizedEmail]
            if (account?.profile?.role == UserRole.ATHLETE) {
                ensureNotRestricted(normalizedEmail, clock.millis())
            }
            if (account?.profile?.role != UserRole.ATHLETE ||
                game.status != CommunityGameStatus.OPEN ||
                reservation?.status != ReservationStatus.CONFIRMED ||
                reservation.activityStartEpochMillis() <= clock.millis() ||
                game.organizerEmail == normalizedEmail ||
                stored.membershipStatuses[normalizedEmail] == GameMembershipStatus.JOINED ||
                game.participants.size >= game.openSlots ||
                1 + game.confirmedFriends + game.participants.size >=
                    (courts.firstOrNull { it.name == game.courtName }?.capacity ?: 0)
            ) {
                return@synchronized false
            }
            stored.membershipStatuses[normalizedEmail] = GameMembershipStatus.JOINED
            stored.game = game.copy(
                participants = game.participants.filterNot { it.email == normalizedEmail } +
                    CommunityGameParticipant(
                        email = normalizedEmail,
                        displayName = listOf(account.profile.firstName, account.profile.lastName)
                            .filter(String::isNotBlank)
                            .joinToString(" ")
                            .ifBlank { normalizedEmail },
                        district = account.profile.district
                    )
            )
            true
        }

    override suspend fun leaveCommunityGame(gameId: Long, email: String): Boolean =
        synchronized(lock) {
            val normalizedEmail = email.trim().lowercase()
            val stored = communityGames.firstOrNull { it.game.id == gameId }
                ?: return@synchronized false
            val reservation = reservations.firstOrNull { it.id == stored.game.reservationId }
                ?: return@synchronized false
            if (stored.membershipStatuses[normalizedEmail] != GameMembershipStatus.JOINED ||
                stored.game.organizerEmail == normalizedEmail ||
                stored.game.status == CommunityGameStatus.CANCELLED ||
                reservation.activityStartEpochMillis() <= clock.millis()
            ) {
                return@synchronized false
            }
            stored.membershipStatuses[normalizedEmail] = GameMembershipStatus.LEFT
            stored.game = stored.game.copy(
                participants = stored.game.participants.filterNot { it.email == normalizedEmail }
            )
            true
        }

    override suspend fun closeCommunityGame(gameId: Long, organizerEmail: String): Boolean =
        synchronized(lock) {
            val normalizedEmail = organizerEmail.trim().lowercase()
            val stored = communityGames.firstOrNull { it.game.id == gameId }
                ?: return@synchronized false
            val reservation = reservations.firstOrNull { it.id == stored.game.reservationId }
            if (stored.game.organizerEmail != normalizedEmail ||
                stored.game.status != CommunityGameStatus.OPEN ||
                reservation?.status != ReservationStatus.CONFIRMED ||
                reservation.activityStartEpochMillis() <= clock.millis()
            ) {
                return@synchronized false
            }
            stored.game = stored.game.copy(status = CommunityGameStatus.CLOSED)
            true
        }

    override suspend fun createWorkshopSession(
        draft: WorkshopSessionDraft,
        adminEmail: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        val court = courts.firstOrNull { it.name == draft.courtName }
        if (!draft.isValidAt(clock.millis()) ||
            court == null ||
            draft.capacity > court.capacity ||
            spaceBlocks.any { block ->
                block.isActive && block.courtName == draft.courtName &&
                    block.date == draft.date &&
                    intervalsOverlap(
                        block.startMinutes,
                        block.endMinutes,
                        draft.startMinutes,
                        draft.endMinutes
                    )
            }
        ) {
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
            if (account?.profile?.role == UserRole.ATHLETE) {
                ensureNotRestricted(normalizedEmail, clock.millis())
            }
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

    override suspend fun getAdminAgenda(adminEmail: String): List<AdminAgendaItem> =
        synchronized(lock) {
            requireVenueAdmin(adminEmail)
            expireReservations(clock.millis())
            reservations.sortedWith(compareBy(Reservation::date, Reservation::startMinutes))
                .map { reservation ->
                    val court = courts.firstOrNull { it.name == reservation.courtName }
                        ?: throw RepositoryException("No se encontró el espacio de la actividad.")
                    val attendeeEmails = linkedMapOf(
                        reservation.ownerEmail to if (reservation.activityType == ActivityType.COURT) {
                            "Responsable"
                        } else {
                            "Inscrito"
                        }
                    )
                    if (reservation.activityType == ActivityType.COURT) {
                        communityGames.firstOrNull { it.game.reservationId == reservation.id }
                            ?.membershipStatuses
                            ?.filterValues { it == GameMembershipStatus.JOINED }
                            ?.keys
                            ?.forEach { attendeeEmails.putIfAbsent(it, "Jugador de Busco Equipo") }
                    }
                    AdminAgendaItem(
                        reservation = reservation,
                        venue = court.venue,
                        sport = court.sport,
                        attendees = attendeeEmails.map { (email, roleLabel) ->
                            val account = accounts[email]?.profile
                            val attendance = attendanceRecords[reservation.id to email]
                            AdminAttendee(
                                email = email,
                                displayName = account?.let {
                                    listOf(it.firstName, it.lastName)
                                        .filter(String::isNotBlank)
                                        .joinToString(" ")
                                }.orEmpty().ifBlank { email },
                                roleLabel = roleLabel,
                                attendanceStatus = attendance?.status,
                                recordedAtEpochMillis = attendance?.recordedAtEpochMillis
                            )
                        },
                        workshopSessionStatus = reservation.workshopSessionId?.let { sessionId ->
                            workshopSessions.firstOrNull { it.id == sessionId }?.status
                        }
                    )
                }
        }

    override suspend fun getAdminWorkshopSessions(adminEmail: String): List<WorkshopSession> =
        synchronized(lock) {
            requireVenueAdmin(adminEmail)
            expireReservations(clock.millis())
            workshopSessions.map { session ->
                session.copy(enrolledCount = activeEnrollmentCount(session.id))
            }
        }

    override suspend fun getAttendanceAudit(adminEmail: String): List<AttendanceAuditEntry> =
        synchronized(lock) {
            requireVenueAdmin(adminEmail)
            attendanceAudit.sortedByDescending(AttendanceAuditEntry::createdAtEpochMillis)
        }

    override suspend fun getParticipationStatus(email: String): ParticipationStatus =
        synchronized(lock) {
            val normalizedEmail = email.trim().lowercase()
            if (accounts[normalizedEmail] == null) {
                throw RepositoryException("No se encontró una cuenta para consultar las inasistencias.")
            }
            calculateParticipationStatus(normalizedEmail, clock.millis())
        }

    override suspend fun checkInWithPass(
        adminEmail: String,
        venue: String,
        token: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        val reservation = reservations.firstOrNull { it.passToken == token }
            ?: return@synchronized false
        val court = courts.firstOrNull { it.name == reservation.courtName }
            ?: return@synchronized false
        if (court.venue != venue.trim() ||
            reservation.status != ReservationStatus.CONFIRMED ||
            !reservation.isWithinAttendanceWindow(clock.millis()) ||
            !isExpectedAttendee(reservation, reservation.ownerEmail)
        ) {
            return@synchronized false
        }
        recordAttendance(
            reservation = reservation,
            attendeeEmail = reservation.ownerEmail,
            adminEmail = adminEmail,
            status = AttendanceStatus.PRESENT,
            method = AttendanceMethod.QR,
            action = "CHECK_IN_QR",
            reason = "Ingreso validado mediante QR"
        )
    }

    override suspend fun recordManualAttendance(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        reason: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        val reservation = reservations.firstOrNull { it.id == reservationId }
            ?: return@synchronized false
        val email = attendeeEmail.trim().lowercase()
        if (reason.isBlank() ||
            reservation.status != ReservationStatus.CONFIRMED ||
            !reservation.isWithinAttendanceWindow(clock.millis()) ||
            !isExpectedAttendee(reservation, email) ||
            attendanceRecords.containsKey(reservationId to email)
        ) {
            return@synchronized false
        }
        recordAttendance(
            reservation,
            email,
            adminEmail,
            AttendanceStatus.PRESENT,
            AttendanceMethod.MANUAL,
            "CHECK_IN_MANUAL",
            reason.trim()
        )
    }

    override suspend fun correctAttendance(
        adminEmail: String,
        reservationId: Long,
        attendeeEmail: String,
        status: AttendanceStatus,
        reason: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        val reservation = reservations.firstOrNull { it.id == reservationId }
            ?: return@synchronized false
        val email = attendeeEmail.trim().lowercase()
        val key = reservationId to email
        val previous = attendanceRecords[key] ?: return@synchronized false
        if (reason.isBlank() ||
            previous.status == status ||
            !isExpectedAttendee(reservation, email)
        ) {
            return@synchronized false
        }
        val now = clock.millis()
        attendanceRecords[key] = previous.copy(
            status = status,
            method = AttendanceMethod.CORRECTION,
            recordedAtEpochMillis = now,
            recordedByEmail = adminEmail.trim().lowercase(),
            reason = reason.trim()
        )
        appendAttendanceAudit(
            reservationId,
            email,
            adminEmail,
            "ATTENDANCE_CORRECTION",
            previous.status,
            status,
            reason.trim()
        )
        true
    }

    override suspend fun closeAttendance(adminEmail: String, reservationId: Long): Boolean =
        synchronized(lock) {
            requireVenueAdmin(adminEmail)
            val reservation = reservations.firstOrNull { it.id == reservationId }
                ?: return@synchronized false
            closeReservationAttendance(reservation, adminEmail)
        }

    override suspend fun closeWorkshopAttendance(adminEmail: String, sessionId: Long): Boolean =
        synchronized(lock) {
            requireVenueAdmin(adminEmail)
            val session = workshopSessions.firstOrNull { it.id == sessionId }
                ?: return@synchronized false
            if (session.status == WorkshopSessionStatus.CANCELLED ||
                session.activityEndEpochMillis() > clock.millis()
            ) {
                return@synchronized false
            }
            val enrollments = reservations.filter {
                it.workshopSessionId == sessionId &&
                    it.status == ReservationStatus.CONFIRMED
            }
            enrollments.forEach { closeReservationAttendance(it, adminEmail) }
            true
        }

    override suspend fun cancelReservationByAdmin(
        adminEmail: String,
        reservationId: Long,
        reason: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        val index = reservations.indexOfFirst { it.id == reservationId }
        if (index < 0 || reason.isBlank()) return@synchronized false
        val reservation = reservations[index]
        if (reservation.status !in ACTIVE_RESERVATION_STATUSES ||
            reservation.activityStartEpochMillis() <= clock.millis()
        ) {
            return@synchronized false
        }
        reservations[index] = reservation.copy(
            status = ReservationStatus.CANCELLED,
            passToken = null,
            cancellationReason = reason.trim(),
            cancelledByEmail = adminEmail.trim().lowercase(),
            cancelledAtEpochMillis = clock.millis(),
            cancellationLate = false
        )
        cancelLinkedGame(reservation.id)
        true
    }

    override suspend fun cancelWorkshopSessionByAdmin(
        adminEmail: String,
        sessionId: Long,
        reason: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        val sessionIndex = workshopSessions.indexOfFirst { it.id == sessionId }
        if (sessionIndex < 0 || reason.isBlank()) return@synchronized false
        val session = workshopSessions[sessionIndex]
        if (session.status == WorkshopSessionStatus.CANCELLED ||
            session.activityStartEpochMillis() <= clock.millis()
        ) {
            return@synchronized false
        }
        val normalizedAdmin = adminEmail.trim().lowercase()
        val now = clock.millis()
        workshopSessions[sessionIndex] = session.copy(
            status = WorkshopSessionStatus.CANCELLED,
            cancellationReason = reason.trim(),
            cancelledByEmail = normalizedAdmin,
            cancelledAtEpochMillis = now
        )
        reservations.indices
            .filter { reservations[it].workshopSessionId == sessionId }
            .forEach { index ->
                val reservation = reservations[index]
                if (reservation.status in ACTIVE_RESERVATION_STATUSES) {
                    reservations[index] = reservation.copy(
                        status = ReservationStatus.CANCELLED,
                        passToken = null,
                        cancellationReason = reason.trim(),
                        cancelledByEmail = normalizedAdmin,
                        cancelledAtEpochMillis = now,
                        cancellationLate = false
                    )
                }
            }
        true
    }

    override suspend fun getSpaceBlocks(adminEmail: String): List<SpaceBlock> =
        synchronized(lock) {
            requireVenueAdmin(adminEmail)
            spaceBlocks.sortedWith(compareBy(SpaceBlock::date, SpaceBlock::startMinutes))
        }

    override suspend fun createSpaceBlock(
        adminEmail: String,
        draft: SpaceBlockDraft
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        val now = clock.millis()
        if (draft.reason.isBlank() ||
            draft.startMinutes !in 0 until 1440 ||
            draft.endMinutes !in 1..1440 ||
            draft.startMinutes >= draft.endMinutes ||
            draft.date.toActivityStartEpochMillis(draft.startMinutes) <= now
        ) {
            return@synchronized false
        }
        if (courts.none { it.name == draft.courtName } ||
            spaceBlocks.any { block ->
                block.isActive && block.courtName == draft.courtName &&
                    block.date == draft.date &&
                    intervalsOverlap(
                        block.startMinutes,
                        block.endMinutes,
                        draft.startMinutes,
                        draft.endMinutes
                    )
            }
        ) {
            return@synchronized false
        }
        val reason = draft.reason.trim()
        val normalizedAdmin = adminEmail.trim().lowercase()
        val dateReservations = reservations.filter {
            it.courtName == draft.courtName && it.date == draft.date &&
                it.status in ACTIVE_RESERVATION_STATUSES &&
                intervalsOverlap(
                    it.startMinutes,
                    it.endMinutes,
                    draft.startMinutes,
                    draft.endMinutes
                )
        }
        val affectedSessions = workshopSessions.withIndex()
            .filter { (_, session) ->
                session.courtName == draft.courtName &&
                    session.status != WorkshopSessionStatus.CANCELLED &&
                    session.date == draft.date &&
                    intervalsOverlap(
                        session.startMinutes,
                        session.endMinutes,
                        draft.startMinutes,
                        draft.endMinutes
                    )
            }
        val cancelledAt = clock.millis()
        affectedSessions.forEach { (index, session) ->
            workshopSessions[index] = session.copy(
                status = WorkshopSessionStatus.CANCELLED,
                cancellationReason = reason,
                cancelledByEmail = normalizedAdmin,
                cancelledAtEpochMillis = cancelledAt
            )
        }
        dateReservations.forEach { reservation ->
            val index = reservations.indexOfFirst { it.id == reservation.id }
            if (index >= 0) {
                reservations[index] = reservation.copy(
                    status = ReservationStatus.CANCELLED,
                    passToken = null,
                    cancellationLate = false,
                    cancellationReason = reason,
                    cancelledByEmail = normalizedAdmin,
                    cancelledAtEpochMillis = cancelledAt
                )
                if (reservation.activityType == ActivityType.COURT) {
                    cancelLinkedGame(reservation.id)
                }
            }
        }
        spaceBlocks += SpaceBlock(
            id = nextSpaceBlockId++,
            courtName = draft.courtName,
            date = draft.date,
            startMinutes = draft.startMinutes,
            endMinutes = draft.endMinutes,
            reason = reason,
            createdByEmail = normalizedAdmin,
            createdAtEpochMillis = cancelledAt,
            isActive = true
        )
        true
    }

    override suspend fun removeSpaceBlock(
        adminEmail: String,
        blockId: Long,
        reason: String
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        val index = spaceBlocks.indexOfFirst { it.id == blockId }
        if (index < 0 || reason.isBlank()) return@synchronized false
        val block = spaceBlocks[index]
        if (!block.isActive ||
            block.date.toActivityStartEpochMillis(block.startMinutes) <= clock.millis()
        ) {
            return@synchronized false
        }
        spaceBlocks[index] = block.copy(
            isActive = false,
            removedByEmail = adminEmail.trim().lowercase(),
            removedAtEpochMillis = clock.millis(),
            removalReason = reason.trim()
        )
        true
    }

    override suspend fun updateCourtCapacity(
        adminEmail: String,
        courtName: String,
        capacity: Int
    ): Boolean = synchronized(lock) {
        requireVenueAdmin(adminEmail)
        if (capacity <= 0) return@synchronized false
        val courtIndex = courts.indexOfFirst { it.name == courtName }
        if (courtIndex < 0) return@synchronized false
        val now = clock.millis()
        for (stored in communityGames) {
            val game = stored.game
            val reservation = reservations.firstOrNull { it.id == game.reservationId }
            if (game.courtName == courtName &&
                game.status != CommunityGameStatus.CANCELLED &&
                reservation?.status == ReservationStatus.CONFIRMED &&
                reservation.activityStartEpochMillis() > now &&
                capacity < 1 + game.confirmedFriends + game.participants.size
            ) {
                return@synchronized false
            }
        }
        for (session in workshopSessions) {
            if (session.courtName == courtName &&
                session.status != WorkshopSessionStatus.CANCELLED &&
                session.activityStartEpochMillis() > now &&
                activeEnrollmentCount(session.id) > capacity
            ) {
                return@synchronized false
            }
        }
        val court = courts[courtIndex]
        courts[courtIndex] = court.copy(capacity = capacity)
        communityGames.forEach { stored ->
            if (stored.game.courtName == courtName) {
                stored.game = stored.game.copy(courtCapacity = capacity)
            }
        }
        workshopSessions.indices
            .filter {
                workshopSessions[it].courtName == courtName &&
                    workshopSessions[it].status != WorkshopSessionStatus.CANCELLED &&
                    workshopSessions[it].capacity > capacity
            }
            .forEach { index ->
                workshopSessions[index] =
                    workshopSessions[index].copy(capacity = capacity)
            }
        true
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
            if (accounts[normalizedEmail] == null) return@synchronized false
            ensureNotRestricted(normalizedEmail, now)
            if (activityStart <= now || spaceBlocks.any { block ->
                    block.isActive && block.courtName == request.court.name &&
                        block.date == request.date &&
                        intervalsOverlap(
                            block.startMinutes,
                            block.endMinutes,
                            request.slot.startMinutes,
                            request.slot.endMinutes
                        )
                }
            ) {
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
                cancellationLate = now > activityStart - CANCELLATION_WINDOW_MILLIS,
                cancelledByEmail = reservation.ownerEmail,
                cancelledAtEpochMillis = now
            )
            communityGames.firstOrNull { it.game.reservationId == reservation.id }?.let { stored ->
                stored.game = stored.game.copy(
                    status = CommunityGameStatus.CANCELLED,
                    participants = emptyList()
                )
                stored.membershipStatuses.keys.toList().forEach { email ->
                    if (stored.membershipStatuses[email] == GameMembershipStatus.JOINED) {
                        stored.membershipStatuses[email] = GameMembershipStatus.CANCELLED
                    }
                }
            }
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

    private fun recordAttendance(
        reservation: Reservation,
        attendeeEmail: String,
        adminEmail: String,
        status: AttendanceStatus,
        method: AttendanceMethod,
        action: String,
        reason: String
    ): Boolean {
        val key = reservation.id to attendeeEmail
        if (attendanceRecords.containsKey(key) ||
            accounts[attendeeEmail]?.profile == null
        ) {
            return false
        }
        val now = clock.millis()
        val normalizedAdmin = adminEmail.trim().lowercase()
        attendanceRecords[key] = StoredAttendance(
            status = status,
            method = method,
            recordedAtEpochMillis = now,
            recordedByEmail = normalizedAdmin,
            reason = reason
        )
        appendAttendanceAudit(
            reservation.id,
            attendeeEmail,
            normalizedAdmin,
            action,
            null,
            status,
            reason
        )
        return true
    }

    private fun appendAttendanceAudit(
        reservationId: Long,
        attendeeEmail: String,
        adminEmail: String,
        action: String,
        previousStatus: AttendanceStatus?,
        newStatus: AttendanceStatus,
        reason: String
    ) {
        attendanceAudit += AttendanceAuditEntry(
            id = nextAttendanceAuditId++,
            reservationId = reservationId,
            attendeeEmail = attendeeEmail,
            actorEmail = adminEmail.trim().lowercase(),
            action = action,
            previousStatus = previousStatus,
            newStatus = newStatus,
            reason = reason,
            createdAtEpochMillis = clock.millis()
        )
    }

    private fun ensureNotRestricted(email: String, nowEpochMillis: Long) {
        calculateParticipationStatus(email, nowEpochMillis)
            .activeRestrictionAt(nowEpochMillis)
            ?.let { throw RepositoryException(it.userMessage()) }
    }

    private fun calculateParticipationStatus(
        email: String,
        nowEpochMillis: Long
    ): ParticipationStatus {
        val absences = attendanceRecords.mapNotNull { (key, attendance) ->
            if (key.second != email || attendance.status != AttendanceStatus.ABSENT) {
                return@mapNotNull null
            }
            val reservation = reservations.firstOrNull { it.id == key.first }
                ?: return@mapNotNull null
            if (reservation.ownerEmail != email ||
                reservation.activityType !in setOf(ActivityType.COURT, ActivityType.WORKSHOP)
            ) {
                return@mapNotNull null
            }
            if (reservation.activityType == ActivityType.COURT &&
                attendanceRecords.any { (recordKey, record) ->
                    recordKey.first == reservation.id &&
                        record.status == AttendanceStatus.PRESENT
                }
            ) {
                return@mapNotNull null
            }
            NoShowIncident(
                reservationId = reservation.id,
                activityName = reservation.activityName,
                activityDate = reservation.date,
                activityStartMinutes = reservation.startMinutes,
                confirmedAtEpochMillis = attendance.recordedAtEpochMillis
            )
        }
        return NoShowRestrictionPolicy.evaluate(absences, nowEpochMillis)
    }

    private fun closeReservationAttendance(
        reservation: Reservation,
        adminEmail: String
    ): Boolean {
        if (reservation.status != ReservationStatus.CONFIRMED ||
            reservation.activityEndEpochMillis() > clock.millis()
        ) {
            return false
        }
        expectedAttendeeEmails(reservation).forEach { email ->
            if (!attendanceRecords.containsKey(reservation.id to email)) {
                recordAttendance(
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

    private fun expectedAttendeeEmails(reservation: Reservation): List<String> {
        val attendees = linkedSetOf(reservation.ownerEmail)
        if (reservation.activityType == ActivityType.COURT) {
            communityGames.firstOrNull { it.game.reservationId == reservation.id }
                ?.membershipStatuses
                ?.filterValues { it == GameMembershipStatus.JOINED }
                ?.keys
                ?.let(attendees::addAll)
        }
        return attendees.toList()
    }

    private fun isExpectedAttendee(reservation: Reservation, attendeeEmail: String): Boolean {
        if (reservation.activityType == ActivityType.WORKSHOP) {
            return reservation.ownerEmail == attendeeEmail &&
                reservation.workshopSessionId?.let { sessionId ->
                    workshopSessions.firstOrNull { it.id == sessionId }?.status !=
                        WorkshopSessionStatus.CANCELLED
                } == true
        }
        if (reservation.ownerEmail == attendeeEmail) return true
        return communityGames.firstOrNull {
            it.game.reservationId == reservation.id &&
                it.game.status != CommunityGameStatus.CANCELLED
        }?.membershipStatuses?.get(attendeeEmail) == GameMembershipStatus.JOINED
    }

    private fun cancelLinkedGame(reservationId: Long) {
        communityGames.firstOrNull { it.game.reservationId == reservationId }?.let { stored ->
            stored.game = stored.game.copy(
                status = CommunityGameStatus.CANCELLED,
                participants = emptyList()
            )
            stored.membershipStatuses.keys.toList().forEach { email ->
                if (stored.membershipStatuses[email] == GameMembershipStatus.JOINED) {
                    stored.membershipStatuses[email] = GameMembershipStatus.CANCELLED
                }
            }
        }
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

    private data class StoredAttendance(
        val status: AttendanceStatus,
        val method: AttendanceMethod,
        val recordedAtEpochMillis: Long,
        val recordedByEmail: String,
        val reason: String
    )

    private data class StoredAccount(
        val password: String,
        val profile: UserProfile
    )

    private data class StoredCommunityGame(
        var game: CommunityGame,
        val membershipStatuses: MutableMap<String, GameMembershipStatus> = mutableMapOf()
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

private fun LocalDate.toActivityStartEpochMillis(startMinutes: Int): Long =
    atStartOfDay()
        .plusMinutes(startMinutes.toLong())
        .atZone(SPORTCONNECT_ZONE)
        .toInstant()
        .toEpochMilli()

private fun Reservation.activityEndEpochMillis(): Long =
    date.atStartOfDay()
        .plusMinutes(endMinutes.toLong())
        .atZone(SPORTCONNECT_ZONE)
        .toInstant()
        .toEpochMilli()

private fun Reservation.isWithinAttendanceWindow(nowEpochMillis: Long): Boolean =
    nowEpochMillis >= activityStartEpochMillis() - ATTENDANCE_EARLY_WINDOW_MILLIS &&
        nowEpochMillis <= activityEndEpochMillis()

private fun WorkshopSession.activityEndEpochMillis(): Long =
    date.atStartOfDay()
        .plusMinutes(endMinutes.toLong())
        .atZone(SPORTCONNECT_ZONE)
        .toInstant()
        .toEpochMilli()

private const val ATTENDANCE_EARLY_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
