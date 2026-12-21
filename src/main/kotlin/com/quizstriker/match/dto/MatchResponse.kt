package com.quizstriker.match.dto

import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount

data class MatchResponse(
    val id: Long,
    val hostPlayerId: Long,
    val maxPlayers: MaxPlayers,
    val quizCount: QuizCount,
    val status: MatchStatus,
    val participantCount: Int,
)
