package com.quizstriker.match.dto

import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.quiz.domain.QuizDifficulty
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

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

internal fun QuizResult.toSelectionResponse(matchDeadline: LocalDateTime): QuizSelectionResponse =
    QuizSelectionResponse(
        quizResultId = requireNotNull(id),
        matchQuizId = requireNotNull(matchQuiz.id),
        question = matchQuiz.quiz.question,
        difficulty = matchQuiz.quiz.difficulty,
        resultType = resultType,
        startedAt = startedAt.toInstant(ZoneOffset.UTC),
        expiresAt = minOf(expiresAt(), matchDeadline).toInstant(ZoneOffset.UTC),
        wrongCount = wrongCount,
        nextAttemptNo = requireNotNull(nextAttemptNo()),
    )
