package com.grupo2.sportconnect

import android.content.Context
import com.grupo2.sportconnect.data.local.SportConnectDatabase
import com.grupo2.sportconnect.data.remote.SportConnectApiService
import com.grupo2.sportconnect.data.repository.ApiAuthRepository
import com.grupo2.sportconnect.data.repository.ApiCourtRepository
import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.data.repository.RoomSportConnectRepository
import com.grupo2.sportconnect.domain.repository.AuthRepository
import com.grupo2.sportconnect.domain.repository.CourtRepository
import com.grupo2.sportconnect.domain.repository.CommunityGameRepository
import com.grupo2.sportconnect.domain.repository.WorkshopRepository
import com.grupo2.sportconnect.domain.repository.VenueAdminRepository
import com.grupo2.sportconnect.domain.repository.ParticipationRestrictionRepository
import com.grupo2.sportconnect.domain.usecase.GetCourtsUseCase
import com.grupo2.sportconnect.domain.usecase.GetMyReservationsUseCase
import com.grupo2.sportconnect.domain.usecase.GetPendingReceiptReviewsUseCase
import com.grupo2.sportconnect.domain.usecase.GetProfileUseCase
import com.grupo2.sportconnect.domain.usecase.GetReservationsUseCase
import com.grupo2.sportconnect.domain.usecase.IsReservationAvailableUseCase
import com.grupo2.sportconnect.domain.usecase.LoginUseCase
import com.grupo2.sportconnect.domain.usecase.RegisterAthleteUseCase
import com.grupo2.sportconnect.domain.usecase.CancelReservationUseCase
import com.grupo2.sportconnect.domain.usecase.RequestPasswordRecoveryUseCase
import com.grupo2.sportconnect.domain.usecase.RequestReservationUseCase
import com.grupo2.sportconnect.domain.usecase.ReviewReservationReceiptUseCase
import com.grupo2.sportconnect.domain.usecase.SearchCourtsUseCase
import com.grupo2.sportconnect.domain.usecase.SubmitReservationReceiptUseCase
import com.grupo2.sportconnect.domain.usecase.UpdateProfileUseCase
import com.grupo2.sportconnect.domain.usecase.GetWorkshopSessionsUseCase
import com.grupo2.sportconnect.domain.usecase.CreateWorkshopSessionUseCase
import com.grupo2.sportconnect.domain.usecase.EnrollWorkshopSessionUseCase
import com.grupo2.sportconnect.domain.usecase.CloseWorkshopSessionUseCase
import com.grupo2.sportconnect.domain.usecase.CloseCommunityGameUseCase
import com.grupo2.sportconnect.domain.usecase.CreateCommunityGameUseCase
import com.grupo2.sportconnect.domain.usecase.GetMyCommunityGamesUseCase
import com.grupo2.sportconnect.domain.usecase.GetOpenCommunityGamesUseCase
import com.grupo2.sportconnect.domain.usecase.JoinCommunityGameUseCase
import com.grupo2.sportconnect.domain.usecase.LeaveCommunityGameUseCase
import com.grupo2.sportconnect.domain.usecase.GetAdminAgendaUseCase
import com.grupo2.sportconnect.domain.usecase.GetAdminWorkshopSessionsUseCase
import com.grupo2.sportconnect.domain.usecase.GetAttendanceAuditUseCase
import com.grupo2.sportconnect.domain.usecase.CheckInWithPassUseCase
import com.grupo2.sportconnect.domain.usecase.RecordManualAttendanceUseCase
import com.grupo2.sportconnect.domain.usecase.CorrectAttendanceUseCase
import com.grupo2.sportconnect.domain.usecase.CloseAttendanceUseCase
import com.grupo2.sportconnect.domain.usecase.CloseWorkshopAttendanceUseCase
import com.grupo2.sportconnect.domain.usecase.CancelReservationByAdminUseCase
import com.grupo2.sportconnect.domain.usecase.CancelWorkshopSessionByAdminUseCase
import com.grupo2.sportconnect.domain.usecase.GetSpaceBlocksUseCase
import com.grupo2.sportconnect.domain.usecase.CreateSpaceBlockUseCase
import com.grupo2.sportconnect.domain.usecase.RemoveSpaceBlockUseCase
import com.grupo2.sportconnect.domain.usecase.UpdateCourtCapacityUseCase
import com.grupo2.sportconnect.domain.usecase.GetParticipationStatusUseCase

class SportConnectContainer private constructor(
    val demoCredentialsHint: String?,
    val getCourts: GetCourtsUseCase,
    val getReservations: GetReservationsUseCase,
    val getMyReservations: GetMyReservationsUseCase,
    val getPendingReceiptReviews: GetPendingReceiptReviewsUseCase,
    val searchCourts: SearchCourtsUseCase,
    val isReservationAvailable: IsReservationAvailableUseCase,
    val requestReservation: RequestReservationUseCase,
    val submitReservationReceipt: SubmitReservationReceiptUseCase,
    val cancelReservation: CancelReservationUseCase,
    val reviewReservationReceipt: ReviewReservationReceiptUseCase,
    val login: LoginUseCase,
    val getProfile: GetProfileUseCase,
    val updateProfile: UpdateProfileUseCase,
    val registerAthlete: RegisterAthleteUseCase,
    val requestPasswordRecovery: RequestPasswordRecoveryUseCase,
    val getWorkshopSessions: GetWorkshopSessionsUseCase,
    val createWorkshopSession: CreateWorkshopSessionUseCase,
    val enrollWorkshopSession: EnrollWorkshopSessionUseCase,
    val closeWorkshopSession: CloseWorkshopSessionUseCase,
    val getOpenCommunityGames: GetOpenCommunityGamesUseCase,
    val getMyCommunityGames: GetMyCommunityGamesUseCase,
    val createCommunityGame: CreateCommunityGameUseCase,
    val joinCommunityGame: JoinCommunityGameUseCase,
    val leaveCommunityGame: LeaveCommunityGameUseCase,
    val closeCommunityGame: CloseCommunityGameUseCase,
    val getAdminAgenda: GetAdminAgendaUseCase,
    val getAdminWorkshopSessions: GetAdminWorkshopSessionsUseCase,
    val getAttendanceAudit: GetAttendanceAuditUseCase,
    val checkInWithPass: CheckInWithPassUseCase,
    val recordManualAttendance: RecordManualAttendanceUseCase,
    val correctAttendance: CorrectAttendanceUseCase,
    val closeAttendance: CloseAttendanceUseCase,
    val closeWorkshopAttendance: CloseWorkshopAttendanceUseCase,
    val cancelReservationByAdmin: CancelReservationByAdminUseCase,
    val cancelWorkshopSessionByAdmin: CancelWorkshopSessionByAdminUseCase,
    val getSpaceBlocks: GetSpaceBlocksUseCase,
    val createSpaceBlock: CreateSpaceBlockUseCase,
    val removeSpaceBlock: RemoveSpaceBlockUseCase,
    val updateCourtCapacity: UpdateCourtCapacityUseCase,
    val getParticipationStatus: GetParticipationStatusUseCase
) {
    companion object {
        fun createDemo(context: Context): SportConnectContainer {
            val repository = RoomSportConnectRepository(
                SportConnectDatabase.getInstance(context)
            )
            return create(
                courtRepository = repository,
                workshopRepository = repository,
                communityGameRepository = repository,
                venueAdminRepository = repository,
                participationRestrictionRepository = repository,
                authRepository = repository,
                demoCredentialsHint = "Deportista: ${InMemorySportConnectRepository.DEMO_EMAIL} · " +
                    "${InMemorySportConnectRepository.DEMO_PASSWORD}\n" +
                    "Administrador: ${InMemorySportConnectRepository.DEMO_ADMIN_EMAIL} · " +
                    InMemorySportConnectRepository.DEMO_ADMIN_PASSWORD
            )
        }

        fun createWithApi(apiService: SportConnectApiService): SportConnectContainer {
            val repository = ApiCourtRepository(apiService)
            return create(
                courtRepository = repository,
                workshopRepository = repository,
                communityGameRepository = repository,
                venueAdminRepository = repository,
                participationRestrictionRepository = repository,
                authRepository = ApiAuthRepository(apiService),
                demoCredentialsHint = null
            )
        }

        private fun create(
            courtRepository: CourtRepository,
            workshopRepository: WorkshopRepository,
            communityGameRepository: CommunityGameRepository,
            venueAdminRepository: VenueAdminRepository,
            participationRestrictionRepository: ParticipationRestrictionRepository,
            authRepository: AuthRepository,
            demoCredentialsHint: String?
        ): SportConnectContainer {
            return SportConnectContainer(
                demoCredentialsHint = demoCredentialsHint,
                getCourts = GetCourtsUseCase(courtRepository),
                getReservations = GetReservationsUseCase(courtRepository),
                getMyReservations = GetMyReservationsUseCase(courtRepository),
                getPendingReceiptReviews = GetPendingReceiptReviewsUseCase(courtRepository),
                searchCourts = SearchCourtsUseCase(),
                isReservationAvailable = IsReservationAvailableUseCase(),
                requestReservation = RequestReservationUseCase(courtRepository),
                submitReservationReceipt = SubmitReservationReceiptUseCase(courtRepository),
                cancelReservation = CancelReservationUseCase(courtRepository),
                reviewReservationReceipt = ReviewReservationReceiptUseCase(courtRepository),
                login = LoginUseCase(authRepository),
                getProfile = GetProfileUseCase(authRepository),
                updateProfile = UpdateProfileUseCase(authRepository),
                registerAthlete = RegisterAthleteUseCase(authRepository),
                requestPasswordRecovery = RequestPasswordRecoveryUseCase(authRepository),
                getWorkshopSessions = GetWorkshopSessionsUseCase(workshopRepository),
                createWorkshopSession = CreateWorkshopSessionUseCase(workshopRepository),
                enrollWorkshopSession = EnrollWorkshopSessionUseCase(workshopRepository),
                closeWorkshopSession = CloseWorkshopSessionUseCase(workshopRepository),
                getOpenCommunityGames = GetOpenCommunityGamesUseCase(communityGameRepository),
                getMyCommunityGames = GetMyCommunityGamesUseCase(communityGameRepository),
                createCommunityGame = CreateCommunityGameUseCase(communityGameRepository),
                joinCommunityGame = JoinCommunityGameUseCase(communityGameRepository),
                leaveCommunityGame = LeaveCommunityGameUseCase(communityGameRepository),
                closeCommunityGame = CloseCommunityGameUseCase(communityGameRepository),
                getAdminAgenda = GetAdminAgendaUseCase(venueAdminRepository),
                getAdminWorkshopSessions = GetAdminWorkshopSessionsUseCase(venueAdminRepository),
                getAttendanceAudit = GetAttendanceAuditUseCase(venueAdminRepository),
                checkInWithPass = CheckInWithPassUseCase(venueAdminRepository),
                recordManualAttendance = RecordManualAttendanceUseCase(venueAdminRepository),
                correctAttendance = CorrectAttendanceUseCase(venueAdminRepository),
                closeAttendance = CloseAttendanceUseCase(venueAdminRepository),
                closeWorkshopAttendance = CloseWorkshopAttendanceUseCase(venueAdminRepository),
                cancelReservationByAdmin = CancelReservationByAdminUseCase(venueAdminRepository),
                cancelWorkshopSessionByAdmin = CancelWorkshopSessionByAdminUseCase(
                    venueAdminRepository
                ),
                getSpaceBlocks = GetSpaceBlocksUseCase(venueAdminRepository),
                createSpaceBlock = CreateSpaceBlockUseCase(venueAdminRepository),
                removeSpaceBlock = RemoveSpaceBlockUseCase(venueAdminRepository),
                updateCourtCapacity = UpdateCourtCapacityUseCase(venueAdminRepository),
                getParticipationStatus = GetParticipationStatusUseCase(
                    participationRestrictionRepository
                )
            )
        }
    }
}
