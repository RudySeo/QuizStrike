package com.quizstriker.match.exception

import com.quizstriker.quiz.domain.QuizDifficulty

class InvalidMatchSettingsException(message: String) : RuntimeException(message)

class ActiveMatchParticipationException : RuntimeException("Player already participates in a waiting or running match.")

class MatchNotFoundException : RuntimeException("Match not found.")

class MatchNotWaitingException(message: String = "Only a waiting match can be joined.") : RuntimeException(message)

class MatchFullException : RuntimeException("Match is full.")

class MatchNotFullException : RuntimeException("Match must be full before starting.")

class MatchHostRequiredException : RuntimeException("Only the host can start the match.")

class MatchParticipationRequiredException : RuntimeException("Player does not participate in this match.")

class MatchParticipantAccessException : RuntimeException("Only match participants can access the game.")

class MatchPlayUnavailableException : RuntimeException("The match is not accepting gameplay requests at this time.")

class MatchQuizNotFoundException : RuntimeException("Match quiz not found.")

class QuizSelectionConflictException(message: String) : RuntimeException(message)

class QuizResultNotFoundException : RuntimeException("Quiz result not found.")

class InvalidQuizSubmissionException(message: String) : RuntimeException(message)

class QuizSubmissionConflictException(message: String) : RuntimeException(message)

class InsufficientQuizzesException(
    val difficulty: QuizDifficulty,
    val requiredCount: Int,
    val availableCount: Int,
) : RuntimeException("Not enough $difficulty quizzes: required $requiredCount, available $availableCount.")
