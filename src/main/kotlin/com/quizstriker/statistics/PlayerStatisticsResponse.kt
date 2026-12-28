package com.quizstriker.statistics

import com.quizstriker.quiz.domain.QuizDifficulty
import java.math.BigDecimal

data class PlayerDifficultyOutcomeCounts(
    val difficulty: QuizDifficulty,
    val successes: Long,
    val failures: Long,
)

data class PlayerStatisticsResponse(
    val totalMatches: Long,
    val difficulties: List<PlayerDifficultyStatistics>,
)

data class PlayerDifficultyStatistics(
    val difficulty: QuizDifficulty,
    val completedCount: Long,
    val successRate: BigDecimal?,
    val failureRate: BigDecimal?,
)
