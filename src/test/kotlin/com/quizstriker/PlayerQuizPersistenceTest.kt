package com.quizstriker

import com.quizstriker.testing.testPlayer
import com.quizstriker.player.repository.PlayerRepository
import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import com.quizstriker.quiz.repository.QuizRepository
import jakarta.persistence.EntityManager
import org.hibernate.Hibernate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException

@PersistenceTest
class PlayerQuizPersistenceTest @Autowired constructor(
    private val players: PlayerRepository,
    private val quizzes: QuizRepository,
    private val entityManager: EntityManager,
) {
    @Test
    fun `saves and reloads a player with a generated ID`() {
        val saved = players.saveAndFlush(testPlayer("퀴즈 도전자"))
        entityManager.clear()

        val reloaded = players.getReferenceById(requireNotNull(saved.id))

        assertFalse(Hibernate.isInitialized(reloaded))
        assertEquals(saved.nickname, reloaded.nickname)
    }

    @Test
    fun `database rejects duplicate nicknames`() {
        players.saveAndFlush(testPlayer("같은 닉네임"))

        assertThrows<DataIntegrityViolationException> {
            players.saveAndFlush(testPlayer("같은 닉네임"))
        }
    }

    @Test
    fun `saves and reloads a quiz for every difficulty`() {
        val questions = QuizDifficulty.entries.mapIndexed { index, difficulty ->
            Quiz("문제 ${index + 1}", "정답 ${index + 1}", difficulty)
        }
        val saved = quizzes.saveAllAndFlush(questions)
        entityManager.clear()

        saved.forEach { quiz ->
            val reloaded = quizzes.getReferenceById(requireNotNull(quiz.id))

            assertFalse(Hibernate.isInitialized(reloaded))
            assertEquals(quiz.question, reloaded.question)
            assertEquals(quiz.answer, reloaded.answer)
            assertEquals(quiz.difficulty, reloaded.difficulty)
        }
    }
}
