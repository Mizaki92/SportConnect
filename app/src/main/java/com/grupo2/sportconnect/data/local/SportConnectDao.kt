package com.grupo2.sportconnect.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface SportConnectDao {
    @Transaction
    @Query("SELECT * FROM courts ORDER BY name")
    suspend fun getCourtsWithSlots(): List<CourtWithSlots>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCourts(courts: List<CourtEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCourtSlots(slots: List<CourtSlotEntity>)

    @Query("SELECT COUNT(*) FROM courts")
    suspend fun getCourtCount(): Int

    @Query("SELECT COUNT(*) FROM courts WHERE name = :courtName")
    suspend fun getCourtCountByName(courtName: String): Int

    @Query("SELECT * FROM courts WHERE name = :courtName LIMIT 1")
    suspend fun getCourt(courtName: String): CourtEntity?

    @Update
    suspend fun updateCourt(court: CourtEntity)

    @Query(
        """
        SELECT * FROM space_blocks
        WHERE isActive = 1 AND courtName = :courtName
        ORDER BY date, startMinutes
        """
    )
    suspend fun getActiveSpaceBlocks(courtName: String): List<SpaceBlockEntity>

    @Query("SELECT * FROM space_blocks ORDER BY date, startMinutes")
    suspend fun getSpaceBlocks(): List<SpaceBlockEntity>

    @Query("SELECT * FROM space_blocks WHERE id = :blockId LIMIT 1")
    suspend fun getSpaceBlock(blockId: Long): SpaceBlockEntity?

    @Query(
        """
        SELECT * FROM space_blocks
        WHERE isActive = 1 AND courtName = :courtName AND date = :date
          AND startMinutes < :endMinutes AND :startMinutes < endMinutes
        LIMIT 1
        """
    )
    suspend fun getOverlappingSpaceBlock(
        courtName: String,
        date: String,
        startMinutes: Int,
        endMinutes: Int
    ): SpaceBlockEntity?

    @Insert
    suspend fun insertSpaceBlock(block: SpaceBlockEntity): Long

    @Update
    suspend fun updateSpaceBlock(block: SpaceBlockEntity)

    @Query("SELECT * FROM reservations ORDER BY date, startMinutes")
    suspend fun getReservations(): List<ReservationEntity>

    @Query("SELECT * FROM reservations WHERE ownerEmail = :ownerEmail ORDER BY date, startMinutes")
    suspend fun getReservationsForOwner(ownerEmail: String): List<ReservationEntity>

    @Query(
        """
        SELECT * FROM reservations
        WHERE courtName = :courtName AND date = :date
          AND status IN ('PENDING_RECEIPT', 'IN_REVIEW', 'CONFIRMED')
        """
    )
    suspend fun getActiveReservationsForSpaceDate(
        courtName: String,
        date: String
    ): List<ReservationEntity>

    @Query("SELECT * FROM reservations WHERE status = 'IN_REVIEW' ORDER BY date, startMinutes")
    suspend fun getPendingReceiptReviews(): List<ReservationEntity>

    @Query("SELECT * FROM reservations WHERE id = :reservationId LIMIT 1")
    suspend fun getReservation(reservationId: Long): ReservationEntity?

    @Query("SELECT * FROM reservations WHERE passToken = :token LIMIT 1")
    suspend fun getReservationByPassToken(token: String): ReservationEntity?

    @Query(
        """
        SELECT * FROM reservations
        WHERE workshopSessionId = :sessionId
          AND status IN ('PENDING_RECEIPT', 'IN_REVIEW', 'CONFIRMED')
        ORDER BY ownerEmail
        """
    )
    suspend fun getActiveWorkshopEnrollments(sessionId: Long): List<ReservationEntity>

    @Query("SELECT * FROM attendance_records WHERE reservationId = :reservationId")
    suspend fun getAttendanceForReservation(reservationId: Long): List<AttendanceRecordEntity>

    @Query(
        """
        SELECT a.reservationId, a.attendeeEmail, a.recordedAtEpochMillis,
               r.activityType, r.activityName, r.ownerEmail, r.date, r.startMinutes
        FROM attendance_records AS a
        INNER JOIN reservations AS r ON r.id = a.reservationId
        WHERE a.attendeeEmail = :email AND a.attendeeEmail = r.ownerEmail
          AND a.status = 'ABSENT'
          AND r.activityType IN ('COURT', 'WORKSHOP')
          AND (
              r.activityType != 'COURT' OR NOT EXISTS (
                  SELECT 1 FROM attendance_records AS presence
                  WHERE presence.reservationId = r.id AND presence.status = 'PRESENT'
              )
          )
        ORDER BY a.recordedAtEpochMillis, a.reservationId
        """
    )
    suspend fun getAbsencePolicyRows(email: String): List<AbsencePolicyRow>

    @Query(
        """
        SELECT * FROM attendance_records
        WHERE reservationId = :reservationId AND attendeeEmail = :attendeeEmail
        LIMIT 1
        """
    )
    suspend fun getAttendance(
        reservationId: Long,
        attendeeEmail: String
    ): AttendanceRecordEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAttendance(record: AttendanceRecordEntity)

    @Update
    suspend fun updateAttendance(record: AttendanceRecordEntity)

    @Insert
    suspend fun insertAttendanceAudit(entry: AttendanceAuditEntity): Long

    @Query("SELECT * FROM attendance_audit ORDER BY createdAtEpochMillis DESC, id DESC")
    suspend fun getAttendanceAudit(): List<AttendanceAuditEntity>

    @Query("SELECT * FROM community_games WHERE reservationId = :reservationId LIMIT 1")
    suspend fun getCommunityGameForReservation(reservationId: Long): CommunityGameEntity?

    @Query("SELECT * FROM community_games WHERE id = :gameId LIMIT 1")
    suspend fun getCommunityGame(gameId: Long): CommunityGameEntity?

    @Query("SELECT * FROM community_games")
    suspend fun getCommunityGames(): List<CommunityGameEntity>

    @Transaction
    @Query(
        """
        SELECT community_games.* FROM community_games
        INNER JOIN reservations ON reservations.id = community_games.reservationId
        WHERE community_games.status = 'OPEN'
        ORDER BY reservations.date, reservations.startMinutes
        """
    )
    suspend fun getOpenCommunityGames(): List<CommunityGameWithReservation>

    @Transaction
    @Query(
        """
        SELECT DISTINCT community_games.* FROM community_games
        LEFT JOIN community_game_participants
          ON community_game_participants.gameId = community_games.id
        WHERE community_games.organizerEmail = :email
           OR community_game_participants.email = :email
        ORDER BY (SELECT date FROM reservations WHERE id = community_games.reservationId),
                 (SELECT startMinutes FROM reservations WHERE id = community_games.reservationId)
        """
    )
    suspend fun getCommunityGamesForMember(email: String): List<CommunityGameWithReservation>

    @Insert
    suspend fun insertCommunityGame(game: CommunityGameEntity): Long

    @Update
    suspend fun updateCommunityGame(game: CommunityGameEntity)

    @Query(
        """
        SELECT community_game_participants.*, accounts.firstName AS firstName,
               accounts.lastName AS lastName, accounts.district AS district
        FROM community_game_participants
        INNER JOIN accounts ON accounts.email = community_game_participants.email
        WHERE community_game_participants.gameId = :gameId
          AND community_game_participants.status = 'JOINED'
        ORDER BY community_game_participants.joinedAtEpochMillis
        """
    )
    suspend fun getCommunityGameParticipants(gameId: Long): List<CommunityGameParticipantWithAccount>

    @Query(
        """
        SELECT * FROM community_game_participants
        WHERE gameId = :gameId AND email = :email LIMIT 1
        """
    )
    suspend fun getCommunityGameMembership(
        gameId: Long,
        email: String
    ): CommunityGameParticipantEntity?

    @Query(
        """
        SELECT COUNT(*) FROM community_game_participants
        WHERE gameId = :gameId AND status = 'JOINED'
        """
    )
    suspend fun getCommunityGameParticipantCount(gameId: Long): Int

    @Insert
    suspend fun insertCommunityGameParticipant(participant: CommunityGameParticipantEntity)

    @Update
    suspend fun updateCommunityGameParticipant(participant: CommunityGameParticipantEntity)

    @Query(
        """
        UPDATE community_game_participants SET status = 'CANCELLED'
        WHERE gameId = :gameId AND status = 'JOINED'
        """
    )
    suspend fun cancelCommunityGameParticipants(gameId: Long)

    @Insert
    suspend fun insertReservation(reservation: ReservationEntity): Long

    @Update
    suspend fun updateReservation(reservation: ReservationEntity)

    @Query(
        """
        UPDATE reservations
        SET status = 'EXPIRED'
        WHERE (status = 'PENDING_RECEIPT' AND
               (receiptDeadlineEpochMillis IS NULL OR receiptDeadlineEpochMillis <= :nowEpochMillis))
           OR (status = 'IN_REVIEW' AND
               (reviewDeadlineEpochMillis IS NULL OR reviewDeadlineEpochMillis <= :nowEpochMillis))
        """
    )
    suspend fun expireReservations(nowEpochMillis: Long)

    @Query("SELECT COUNT(*) FROM workshops")
    suspend fun getWorkshopCount(): Int

    @Insert
    suspend fun insertWorkshop(workshop: WorkshopEntity): Long

    @Insert
    suspend fun insertWorkshopSession(session: WorkshopSessionEntity): Long

    @Update
    suspend fun updateWorkshopSession(session: WorkshopSessionEntity)

    @Transaction
    @Query("SELECT * FROM workshop_sessions ORDER BY date, startMinutes")
    suspend fun getWorkshopSessions(): List<WorkshopSessionWithWorkshop>

    @Transaction
    @Query("SELECT * FROM workshop_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getWorkshopSession(sessionId: Long): WorkshopSessionWithWorkshop?

    @Query(
        """
        SELECT * FROM workshop_sessions
        WHERE courtName = :courtName AND date = :date AND status != 'CANCELLED'
          AND startMinutes < :endMinutes AND :startMinutes < endMinutes
        """
    )
    suspend fun getOverlappingWorkshopSessions(
        courtName: String,
        date: String,
        startMinutes: Int,
        endMinutes: Int
    ): List<WorkshopSessionEntity>

    @Query(
        """
        SELECT COUNT(*) FROM reservations
        WHERE workshopSessionId = :sessionId
          AND status IN ('PENDING_RECEIPT', 'IN_REVIEW', 'CONFIRMED')
        """
    )
    suspend fun getActiveEnrollmentCount(sessionId: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM reservations
        WHERE workshopSessionId = :sessionId AND ownerEmail = :ownerEmail
          AND status IN ('PENDING_RECEIPT', 'IN_REVIEW', 'CONFIRMED')
        """
    )
    suspend fun getActiveEnrollmentCountForOwner(sessionId: Long, ownerEmail: String): Int

    @Query("SELECT * FROM accounts WHERE email = :email LIMIT 1")
    suspend fun getAccountByEmail(email: String): AccountEntity?

    @Transaction
    @Query("SELECT * FROM accounts WHERE email = :email LIMIT 1")
    suspend fun getAccountWithSports(email: String): AccountWithSports?

    @Query("SELECT * FROM accounts WHERE document = :document LIMIT 1")
    suspend fun getAccountByDocument(document: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAccount(account: AccountEntity): Long

    @Update
    suspend fun updateAccount(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccountSports(sports: List<AccountSportEntity>)

    @Query("DELETE FROM account_sports WHERE email = :email")
    suspend fun deleteAccountSports(email: String)

    @Insert
    suspend fun insertRecoveryRequest(request: RecoveryRequestEntity)
}

data class CourtWithSlots(
    @Embedded val court: CourtEntity,
    @Relation(parentColumn = "name", entityColumn = "courtName")
    val slots: List<CourtSlotEntity>
)

data class AccountWithSports(
    @Embedded val account: AccountEntity,
    @Relation(parentColumn = "email", entityColumn = "email")
    val sports: List<AccountSportEntity>
)

data class WorkshopSessionWithWorkshop(
    @Embedded val session: WorkshopSessionEntity,
    @Relation(parentColumn = "workshopId", entityColumn = "id")
    val workshop: WorkshopEntity
)

data class CommunityGameWithReservation(
    @Embedded val game: CommunityGameEntity,
    @Relation(parentColumn = "reservationId", entityColumn = "id")
    val reservation: ReservationEntity
)

data class CommunityGameParticipantWithAccount(
    @Embedded val participant: CommunityGameParticipantEntity,
    val firstName: String,
    val lastName: String,
    val district: String
)

data class AbsencePolicyRow(
    val reservationId: Long,
    val attendeeEmail: String,
    val recordedAtEpochMillis: Long,
    val activityType: String,
    val activityName: String,
    val ownerEmail: String,
    val date: String,
    val startMinutes: Int
)
