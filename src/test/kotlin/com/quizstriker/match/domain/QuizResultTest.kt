package com.quizstriker.match.domain

import com.quizstriker.testing.testPlayer
import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime

class QuizResultTest {
    private val player = testPlayer("참가자")
    private val match = Match(player, MaxPlayers.TWO_2, QuizCount.NINE_9)
    private val matchQuiz = MatchQuiz(match, Quiz("문제", "정답", QuizDifficulty.EASY), 1)
    private val startedAt = LocalDateTime.of(2026, 12, 15, 12, 0)

    @Test
    fun `a new result starts solving with no wrong answers or points`() {
        val result = QuizResult(matchQuiz, MatchParticipant(match, player), startedAt)

        assertEquals(QuizResultType.SOLVING, result.resultType)
        assertEquals(0, result.wrongCount)
        assertEquals(0, result.earnedScore)
        assertEquals(startedAt, result.startedAt)
    }

    @Test
    fun `rejects a participant from another match`() {
        val anotherMatch = Match(player, MaxPlayers.TWO_2, QuizCount.NINE_9)
        val participant = MatchParticipant(anotherMatch, player)

        assertThrows<IllegalArgumentException> { QuizResult(matchQuiz, participant, startedAt) }
    }
}
