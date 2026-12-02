package com.grupo2.sportconnect.domain.repository

import com.grupo2.sportconnect.domain.model.CommunityGame
import com.grupo2.sportconnect.domain.model.CommunityGameDraft

interface CommunityGameRepository {
    suspend fun getOpenCommunityGames(): List<CommunityGame>
    suspend fun getMyCommunityGames(email: String): List<CommunityGame>
    suspend fun createCommunityGame(draft: CommunityGameDraft, organizerEmail: String): Boolean
    suspend fun joinCommunityGame(gameId: Long, email: String): Boolean
    suspend fun leaveCommunityGame(gameId: Long, email: String): Boolean
    suspend fun closeCommunityGame(gameId: Long, organizerEmail: String): Boolean
}
