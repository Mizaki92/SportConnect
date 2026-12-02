package com.grupo2.sportconnect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.grupo2.sportconnect.ui.LoginScreen
import com.grupo2.sportconnect.ui.RecoveryScreen
import com.grupo2.sportconnect.ui.RegisterScreen
import com.grupo2.sportconnect.ui.ExploreScreen
import com.grupo2.sportconnect.ui.ProfileScreen
import com.grupo2.sportconnect.ui.MyActivitiesScreen
import com.grupo2.sportconnect.ui.ReceiptReviewScreen
import com.grupo2.sportconnect.ui.WorkshopCatalogScreen
import com.grupo2.sportconnect.ui.CommunityGamesScreen
import com.grupo2.sportconnect.ui.VenueAdminScreen
import com.grupo2.sportconnect.domain.model.ProfileUpdateResult
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.ui.theme.SportConnectTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SportConnectTheme {
                val container = remember {
                    SportConnectContainer.createDemo(applicationContext)
                }
                var destination by remember { mutableStateOf("explore") }
                var currentUser by remember { mutableStateOf<UserProfile?>(null) }
                when (destination) {
                    "login" -> LoginScreen(
                        demoCredentialsHint = container.demoCredentialsHint,
                        onLogin = { email, password -> container.login(email, password) },
                        onLoginSuccess = {
                            currentUser = it
                            destination = "explore"
                        },
                        onRegister = { destination = "register" },
                        onRecoverPassword = { destination = "recovery" },
                        onExploreAsGuest = { destination = "explore" }
                    )
                    "register" -> RegisterScreen(
                        onRegister = { registration -> container.registerAthlete(registration) },
                        onBackToLogin = { destination = "login" }
                    )
                    "recovery" -> RecoveryScreen(
                        onRequestRecovery = { request -> container.requestPasswordRecovery(request) },
                        onBackToLogin = { destination = "login" }
                    )
                    "profile" -> currentUser?.let { profile ->
                        ProfileScreen(
                            profile = profile,
                            onSave = { updatedProfile ->
                                val result = container.updateProfile(updatedProfile)
                                if (result == ProfileUpdateResult.UPDATED) {
                                    currentUser = updatedProfile.copy(role = profile.role)
                                }
                                result
                            },
                            onBack = { destination = "explore" },
                            onLogout = {
                                currentUser = null
                                destination = "explore"
                            }
                        )
                    } ?: ExploreScreen(
                        onLoginClick = { destination = "login" },
                        getCourts = container.getCourts,
                        getReservations = container.getReservations,
                        getWorkshopSessions = container.getWorkshopSessions,
                        searchCourts = container.searchCourts,
                        isReservationAvailable = container.isReservationAvailable,
                        requestReservation = container.requestReservation
                    )
                    "my-activities" -> currentUser?.let { profile ->
                        MyActivitiesScreen(
                            profile = profile,
                            getMyReservations = container.getMyReservations,
                            getMyCommunityGames = container.getMyCommunityGames,
                            getParticipationStatus = container.getParticipationStatus,
                            submitReceipt = container.submitReservationReceipt,
                            cancelReservation = container.cancelReservation,
                            onCommunityGamesClick = { destination = "community-games" },
                            onBack = { destination = "explore" }
                        )
                    } ?: ExploreScreen(
                        onLoginClick = { destination = "login" },
                        getCourts = container.getCourts,
                        getReservations = container.getReservations,
                        getWorkshopSessions = container.getWorkshopSessions,
                        searchCourts = container.searchCourts,
                        isReservationAvailable = container.isReservationAvailable,
                        requestReservation = container.requestReservation
                    )
                    "receipt-review" -> currentUser?.let { profile ->
                        ReceiptReviewScreen(
                            profile = profile,
                            getPendingReviews = container.getPendingReceiptReviews,
                            reviewReceipt = container.reviewReservationReceipt,
                            onBack = { destination = "explore" }
                        )
                    } ?: ExploreScreen(
                        onLoginClick = { destination = "login" },
                        getCourts = container.getCourts,
                        getReservations = container.getReservations,
                        getWorkshopSessions = container.getWorkshopSessions,
                        searchCourts = container.searchCourts,
                        isReservationAvailable = container.isReservationAvailable,
                        requestReservation = container.requestReservation
                    )
                    "workshops" -> WorkshopCatalogScreen(
                        profile = currentUser,
                        getCourts = container.getCourts,
                        getWorkshopSessions = container.getWorkshopSessions,
                        getMyReservations = container.getMyReservations,
                        createWorkshopSession = container.createWorkshopSession,
                        enrollWorkshopSession = container.enrollWorkshopSession,
                        closeWorkshopSession = container.closeWorkshopSession,
                        onLoginClick = { destination = "login" },
                        onBack = { destination = "explore" }
                    )
                    "community-games" -> CommunityGamesScreen(
                        profile = currentUser,
                        getCourts = container.getCourts,
                        getMyReservations = container.getMyReservations,
                        getOpenGames = container.getOpenCommunityGames,
                        getMyGames = container.getMyCommunityGames,
                        createGame = container.createCommunityGame,
                        joinGame = container.joinCommunityGame,
                        leaveGame = container.leaveCommunityGame,
                        closeGame = container.closeCommunityGame,
                        onLoginClick = { destination = "login" },
                        onBack = { destination = "explore" }
                    )
                    "admin" -> currentUser?.let { profile ->
                        VenueAdminScreen(
                            profile = profile,
                            getCourts = container.getCourts,
                            getAgenda = container.getAdminAgenda,
                            getWorkshopSessions = container.getAdminWorkshopSessions,
                            getAttendanceAudit = container.getAttendanceAudit,
                            checkInWithPass = container.checkInWithPass,
                            recordManualAttendance = container.recordManualAttendance,
                            correctAttendance = container.correctAttendance,
                            closeAttendance = container.closeAttendance,
                            closeWorkshopAttendance = container.closeWorkshopAttendance,
                            cancelReservation = container.cancelReservationByAdmin,
                            cancelWorkshopSession = container.cancelWorkshopSessionByAdmin,
                            getSpaceBlocks = container.getSpaceBlocks,
                            createSpaceBlock = container.createSpaceBlock,
                            removeSpaceBlock = container.removeSpaceBlock,
                            updateCourtCapacity = container.updateCourtCapacity,
                            onReceiptReview = { destination = "receipt-review" },
                            onBack = { destination = "explore" }
                        )
                    } ?: ExploreScreen(
                        onLoginClick = { destination = "login" },
                        getCourts = container.getCourts,
                        getReservations = container.getReservations,
                        getWorkshopSessions = container.getWorkshopSessions,
                        searchCourts = container.searchCourts,
                        isReservationAvailable = container.isReservationAvailable,
                        requestReservation = container.requestReservation
                    )
                    else -> ExploreScreen(
                        onLoginClick = { destination = "login" },
                        getCourts = container.getCourts,
                        getReservations = container.getReservations,
                        getWorkshopSessions = container.getWorkshopSessions,
                        searchCourts = container.searchCourts,
                        isReservationAvailable = container.isReservationAvailable,
                        requestReservation = container.requestReservation,
                        currentUser = currentUser,
                        onMyActivitiesClick = { destination = "my-activities" },
                        onAdminReviewClick = { destination = "receipt-review" },
                        onAdminDashboardClick = { destination = "admin" },
                        onWorkshopsClick = { destination = "workshops" },
                        onCommunityGamesClick = { destination = "community-games" },
                        onProfileClick = {
                            destination = if (currentUser == null) "login" else "profile"
                        }
                    )
                }
            }
        }
    }
}
