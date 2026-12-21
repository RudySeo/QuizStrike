package com.quizstriker.match.dto

import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.quiz.domain.QuizDifficulty
import java.time.Instant

data class QuizSelectionResponse(
    val quizResultId: Long,
    val matchQuizId: Long,
    val question: String,
    val difficulty: QuizDifficulty,
    val resultType: QuizResultType,
    val startedAt: Instant,
    val expiresAt: Instant,
    val wrongCount: Int,
    val nextAttemptNo: Int,
)
