package com.quizstriker.match.domain

import com.quizstriker.quiz.domain.QuizDifficulty

enum class QuizCount(
    val count: Int,
    hardest: Int,
    hard: Int,
    medium: Int,
    easy: Int,
) {
    NINE_9(9, hardest = 1, hard = 3, medium = 3, easy = 2),
    TWENTY_FIVE_25(25, hardest = 5, hard = 7, medium = 7, easy = 6),
    FORTY_NINE_49(49, hardest = 11, hard = 13, medium = 13, easy = 12),
    EIGHTY_ONE_81(81, hardest = 19, hard = 21, medium = 21, easy = 20);

    val difficultyCounts: Map<QuizDifficulty, Int> = mapOf(
        QuizDifficulty.HARDEST to hardest,
        QuizDifficulty.HARD to hard,
        QuizDifficulty.MEDIUM to medium,
        QuizDifficulty.EASY to easy,
    )
}
