package com.quizstriker.match.dto

import com.quizstriker.match.domain.MatchStatus

data class MatchResponse(
    val id: Long,
    val hostPlayerId: Long,
    val maxPlayers: Int,
    val quizCount: Int,
    val status: MatchStatus,
    val participantCount: Int,
)
