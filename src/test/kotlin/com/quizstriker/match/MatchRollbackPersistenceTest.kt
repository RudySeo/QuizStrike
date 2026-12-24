package com.quizstriker.match

import com.quizstriker.testing.testPlayer
import com.quizstriker.PersistenceTest
import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchQuiz
import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchQuizRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.repository.QuizResultRepository
import com.quizstriker.player.repository.PlayerRepository
import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import com.quizstriker.quiz.repository.QuizRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime
import java.util.UUID

@PersistenceTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MatchRollbackPersistenceTest @Autowired constructor(
    transactionManager: PlatformTransactionManager,
    private val players: PlayerRepository,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val quizzes: QuizRepository,
    private val matchQuizzes: MatchQuizRepository,
    private val results: QuizResultRepository,
    private val entityManager: EntityManager,
    private val jdbc: JdbcTemplate,
) {
    private val transaction = TransactionTemplate(transactionManager)
    private val startedAt = LocalDateTime.of(2026, 12, 16, 12, 0)
    private val solvedAt = startedAt.plusSeconds(5)

    @Test
    fun `flushed quiz state score and result are rolled back together on failure`() {
        val fixture = createCommittedFixture()
        try {
            val failure = assertThrows<IllegalStateException> {
                transaction.executeWithoutResult {
                    applyChanges(fixture)
                    entityManager.flush()
                    entityManager.clear()
                    assertDatabaseState(fixture, MatchQuizStatus.SOLVED, solvedAt, 6, 1)
                    error("Rollback requested after flush")
                }
            }
            assertEquals("Rollback requested after flush", failure.message)

            transaction.executeWithoutResult {
                assertDatabaseState(fixture, MatchQuizStatus.OPEN, null, 0, 0)
            }

            transaction.executeWithoutResult { applyChanges(fixture) }
            transaction.executeWithoutResult {
                assertDatabaseState(fixture, MatchQuizStatus.SOLVED, solvedAt, 6, 1)
            }
        } finally {
            deleteFixture(fixture)
        }
    }

    private fun createCommittedFixture(): Fixture = requireNotNull(transaction.execute {
        val host = players.save(testPlayer("롤백-${UUID.randomUUID()}"))
        val match = matches.save(Match(host, MaxPlayers.TWO_2, QuizCount.NINE_9))
        match.start(startedAt)
        val participant = participants.save(MatchParticipant(match, host))
        val quiz = quizzes.save(Quiz("롤백 문제", "정답", QuizDifficulty.HARD))
        val matchQuiz = matchQuizzes.saveAndFlush(MatchQuiz(match, quiz, 1))
        Fixture(
            requireNotNull(host.id), requireNotNull(match.id), requireNotNull(participant.id),
            requireNotNull(quiz.id), requireNotNull(matchQuiz.id),
        )
    })

    private fun applyChanges(fixture: Fixture) {
        val matchQuiz = matchQuizzes.findById(fixture.matchQuizId).orElseThrow()
        val participant = participants.findById(fixture.participantId).orElseThrow()
        results.save(QuizResult(matchQuiz, participant, startedAt))
        matchQuiz.markSolved(solvedAt)
        participant.addScore(6)
    }

    private fun assertDatabaseState(
        fixture: Fixture,
        expectedStatus: MatchQuizStatus,
        expectedSolvedAt: LocalDateTime?,
        expectedScore: Int,
        expectedResults: Int,
    ) {
        val matchQuiz = matchQuizzes.findById(fixture.matchQuizId).orElseThrow()
        val participant = participants.findById(fixture.participantId).orElseThrow()
        val resultCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM quiz_results WHERE match_quiz_id = ? AND match_participant_id = ?",
            Int::class.java, fixture.matchQuizId, fixture.participantId,
        )
        assertEquals(expectedStatus, matchQuiz.status)
        assertEquals(expectedSolvedAt, matchQuiz.solvedAt)
        assertEquals(expectedScore, participant.score)
        assertEquals(expectedResults, resultCount)
    }

    private fun deleteFixture(fixture: Fixture) {
        // These rows were committed outside the rollback test and need explicit cleanup.
        transaction.executeWithoutResult {
            jdbc.update("DELETE FROM quiz_results WHERE match_quiz_id = ?", fixture.matchQuizId)
            jdbc.update("DELETE FROM match_quizzes WHERE id = ?", fixture.matchQuizId)
            jdbc.update("DELETE FROM match_participants WHERE id = ?", fixture.participantId)
            jdbc.update("DELETE FROM matches WHERE id = ?", fixture.matchId)
            jdbc.update("DELETE FROM quizzes WHERE id = ?", fixture.quizId)
            jdbc.update("DELETE FROM players WHERE id = ?", fixture.playerId)
        }
    }

    private data class Fixture(
        val playerId: Long,
        val matchId: Long,
        val participantId: Long,
        val quizId: Long,
        val matchQuizId: Long,
    )
}
