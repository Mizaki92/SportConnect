package com.grupo2.sportconnect.domain.model

import java.time.LocalDate

data class CommunityGameDraft(
    val reservationId: Long,
    val level: String,
    val description: String,
    val confirmedFriends: Int,
    val openSlots: Int,
    val contributionPEN: Int
)

data class CommunityGameParticipant(
    val email: String,
    val displayName: String,
    val district: String
)

data class CommunityGame(
    val id: Long,
    val reservationId: Long,
    val organizerEmail: String,
    val organizerName: String,
    val sport: String,
    val courtName: String,
    val venue: String,
    val date: LocalDate,
    val startMinutes: Int,
    val endMinutes: Int,
    val courtCapacity: Int,
    val level: String,
    val description: String,
    val confirmedFriends: Int,
    val openSlots: Int,
    val contributionPEN: Int,
    val status: CommunityGameStatus,
    val participants: List<CommunityGameParticipant> = emptyList(),
    val membershipStatus: GameMembershipStatus? = null
) {
    val availablePlaces: Int
        get() = if (status == CommunityGameStatus.OPEN) {
            minOf(
                openSlots - participants.size,
                courtCapacity - committedPlaces
            ).coerceAtLeast(0)
        } else {
            0
        }

    val committedPlaces: Int
        get() = 1 + confirmedFriends + participants.size
}

enum class CommunityGameStatus {
    OPEN,
    CLOSED,
    CANCELLED
}

enum class GameMembershipStatus {
    JOINED,
    LEFT,
    CANCELLED
}
