package com.quizstriker.match.domain

import com.quizstriker.testing.testPlayer
import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime

class MatchQuizTest {
    private val match = Match(testPlayer("방장"), MaxPlayers.TWO_2, QuizCount.NINE_9)
    private val quiz = Quiz("문제", "정답", QuizDifficulty.EASY)
    private val solvedAt = LocalDateTime.of(2026, 12, 15, 12, 0)

    @Test
    fun `accepts the first and last slots and rejects positions outside the board`() {
        assertEquals(1, MatchQuiz(match, quiz, 1).boardPosition)
        assertEquals(9, MatchQuiz(match, quiz, 9).boardPosition)
        assertThrows<IllegalArgumentException> { MatchQuiz(match, quiz, 0) }
        assertThrows<IllegalArgumentException> { MatchQuiz(match, quiz, 10) }
    }

    @Test
    fun `only an open quiz can be solved and record a solve time`() {
        val matchQuiz = MatchQuiz(match, quiz, 1)
        assertEquals(MatchQuizStatus.OPEN, matchQuiz.status)
        assertNull(matchQuiz.solvedAt)

        matchQuiz.markSolved(solvedAt)
        assertThrows<IllegalStateException> { matchQuiz.markSolved(solvedAt.plusSeconds(1)) }
        assertThrows<IllegalStateException> { matchQuiz.markUnsolved() }
        assertEquals(MatchQuizStatus.SOLVED, matchQuiz.status)
        assertEquals(solvedAt, matchQuiz.solvedAt)
    }

    @Test
    fun `closing a quiz as unsolved leaves its solve time empty`() {
        val matchQuiz = MatchQuiz(match, quiz, 1)

        matchQuiz.markUnsolved()
        assertThrows<IllegalStateException> { matchQuiz.markSolved(solvedAt) }
        assertEquals(MatchQuizStatus.UNSOLVED, matchQuiz.status)
        assertNull(matchQuiz.solvedAt)
    }
}
