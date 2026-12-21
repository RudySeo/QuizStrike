package com.quizstriker.match.dto

import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.quiz.domain.QuizDifficulty

data class MatchBoardRow(
    val matchQuizId: Long,
    val boardPosition: Int,
    val difficulty: QuizDifficulty,
    val status: MatchQuizStatus,
    val solvingCount: Long,
)

data class QuizResultSummary(
    val matchQuizId: Long,
    val resultType: QuizResultType,
)
