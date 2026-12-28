package com.quizstriker.statistics

import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.QuizResultRepository
import com.quizstriker.quiz.domain.QuizDifficulty
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

@Service
class PlayerStatisticsService(
    private val participants: MatchParticipantRepository,
    private val results: QuizResultRepository,
) {
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun get(playerId: Long): PlayerStatisticsResponse {
        // 시작 전 퇴장은 참가 기록을 삭제하고, 재접속은 기존 참가 기록을 사용한다.
        val totalMatches = participants.countStartedMatches(playerId)
        val outcomes = results.findPlayerDifficultyOutcomeCounts(playerId).associateBy { it.difficulty }
        val difficulties = QuizDifficulty.entries.map { difficulty ->
            val counts = outcomes[difficulty]
            val successes = counts?.successes ?: 0L
            val failures = counts?.failures ?: 0L
            val total = successes + failures
            PlayerDifficultyStatistics(difficulty, total, percentage(successes, total), percentage(failures, total))
        }
        return PlayerStatisticsResponse(totalMatches, difficulties)
    }
}
