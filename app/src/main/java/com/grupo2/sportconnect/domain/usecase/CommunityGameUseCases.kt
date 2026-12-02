package com.grupo2.sportconnect.domain.usecase

import com.grupo2.sportconnect.domain.model.CommunityGame
import com.grupo2.sportconnect.domain.model.CommunityGameDraft
import com.grupo2.sportconnect.domain.repository.CommunityGameRepository

class GetOpenCommunityGamesUseCase(private val repository: CommunityGameRepository) {
    suspend operator fun invoke(): List<CommunityGame> = repository.getOpenCommunityGames()
}

class GetMyCommunityGamesUseCase(private val repository: CommunityGameRepository) {
    suspend operator fun invoke(email: String): List<CommunityGame> =
        repository.getMyCommunityGames(email)
}

class CreateCommunityGameUseCase(private val repository: CommunityGameRepository) {
    suspend operator fun invoke(draft: CommunityGameDraft, organizerEmail: String): Boolean {
        if (draft.reservationId <= 0 ||
            draft.level.isBlank() ||
            draft.description.isBlank() ||
            draft.confirmedFriends < 0 ||
            draft.openSlots <= 0 ||
            draft.contributionPEN < 0 ||
            organizerEmail.isBlank()
        ) {
            return false
        }
        return repository.createCommunityGame(draft, organizerEmail)
    }
}

class JoinCommunityGameUseCase(private val repository: CommunityGameRepository) {
    suspend operator fun invoke(gameId: Long, email: String): Boolean =
        gameId > 0 && email.isNotBlank() && repository.joinCommunityGame(gameId, email)
}

class LeaveCommunityGameUseCase(private val repository: CommunityGameRepository) {
    suspend operator fun invoke(gameId: Long, email: String): Boolean =
        gameId > 0 && email.isNotBlank() && repository.leaveCommunityGame(gameId, email)
}

class CloseCommunityGameUseCase(private val repository: CommunityGameRepository) {
    suspend operator fun invoke(gameId: Long, organizerEmail: String): Boolean =
        gameId > 0 && organizerEmail.isNotBlank() &&
            repository.closeCommunityGame(gameId, organizerEmail)
}
