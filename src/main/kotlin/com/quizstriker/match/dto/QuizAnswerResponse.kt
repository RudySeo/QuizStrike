package com.quizstriker.match.dto

import com.quizstriker.match.domain.QuizResultType

data class QuizAnswerResponse(
    val quizResultId: Long,
    val matchQuizId: Long,
    val attemptNo: Int,
    val correct: Boolean,
    val replayed: Boolean,
    val resultType: QuizResultType,
    val wrongCount: Int,
    val earnedScore: Int,
    val nextAttemptNo: Int?,
)
