package com.quizstriker.quiz.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class QuizTest {
    @Test
    fun `accepts an answer of 255 characters`() {
        val answer = "가".repeat(255)

        assertEquals(answer, Quiz("문제", answer, QuizDifficulty.HARDEST).answer)
    }

    @Test
    fun `rejects a blank question`() {
        assertThrows<IllegalArgumentException> { Quiz(" ", "정답", QuizDifficulty.EASY) }
    }

    @Test
    fun `rejects a blank answer`() {
        assertThrows<IllegalArgumentException> { Quiz("문제", " ", QuizDifficulty.EASY) }
    }

    @Test
    fun `rejects an answer longer than 255 characters`() {
        assertThrows<IllegalArgumentException> { Quiz("문제", "가".repeat(256), QuizDifficulty.EASY) }
    }
}
