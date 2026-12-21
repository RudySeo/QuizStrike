package com.quizstriker.match.dto

import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount

data class CreateMatchRequest(
    val maxPlayers: MaxPlayers,
    val quizCount: QuizCount,
)
