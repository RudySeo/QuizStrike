package com.quizstriker.statistics

import com.quizstriker.quiz.domain.QuizDifficulty
import java.math.BigDecimal

data class QuizOutcomeCounts(
    val quizId: Long,
    val difficulty: QuizDifficulty,
    val issuedCount: Long,
    val bestCount: Long,
    val goodCount: Long,
    val wrongLimitCount: Long,
    val timeoutCount: Long,
    val giveUpCount: Long,
)

data class QuizStatisticsResponse(
    val quizId: Long,
    val difficulty: QuizDifficulty,
    val issuedCount: Long,
    val bestCount: Long,
    val goodCount: Long,
    val wrongLimitCount: Long,
    val timeoutCount: Long,
    val giveUpCount: Long,
    val successRate: BigDecimal?,
    val failureRate: BigDecimal?,
)
