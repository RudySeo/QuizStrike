package com.quizstriker.match.dto

import com.quizstriker.match.domain.MatchStatus
import java.time.Instant

data class MatchStartResponse(
    val id: Long,
    val status: MatchStatus,
    val startedAt: Instant,
    val endsAt: Instant,
)
