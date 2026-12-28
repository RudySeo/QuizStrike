package com.quizstriker.match.dto

import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.quiz.domain.QuizDifficulty
import java.time.Instant

data class MatchStateResponse(
    val id: Long,
    val hostPlayerId: Long,
    val maxPlayers: MaxPlayers,
    val quizCount: QuizCount,
    val status: MatchStatus,
    val startedAt: Instant?,
    val endsAt: Instant?,
    val endedAt: Instant?,
    val remainingMillis: Long,
    val participants: List<MatchParticipantState>,
    val board: List<MatchBoardCell>,
    val activeQuiz: QuizSelectionResponse? = null,
    val rankings: List<MatchRanking>? = null,
)

data class MatchParticipantState(
    val id: Long,
    val playerId: Long,
    val nickname: String,
    val score: Int,
)

data class MatchBoardCell(
    val matchQuizId: Long,
    val boardPosition: Int,
    val difficulty: QuizDifficulty,
    val status: MatchQuizStatus,
    val solvingCount: Long,
    val myResultType: QuizResultType?,
)

data class MatchRanking(val rank: Int, val playerId: Long, val nickname: String, val score: Int)

internal fun List<MatchParticipantState>.toMatchRankings(): List<MatchRanking> {
    val ordered = sortedByDescending { it.score }
    var rank = 0
    return ordered.mapIndexed { index, entry ->
        if (index == 0 || entry.score != ordered[index - 1].score) rank = index + 1
        MatchRanking(rank, entry.playerId, entry.nickname, entry.score)
    }
}
