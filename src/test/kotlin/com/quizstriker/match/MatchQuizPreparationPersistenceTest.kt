package com.quizstriker.match

import com.quizstriker.testing.testPlayer
import com.quizstriker.PersistenceTest
import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.exception.InsufficientQuizzesException
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.service.MatchQuizService
import com.quizstriker.player.repository.PlayerRepository
import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import com.quizstriker.quiz.repository.QuizRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import java.util.UUID

@PersistenceTest
@Import(MatchQuizService::class)
class MatchQuizPreparationPersistenceTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val players: PlayerRepository,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val quizzes: QuizRepository,
    private val matchQuizService: MatchQuizService,
) {
    private val nineQuizDistribution = mapOf(
        QuizDifficulty.HARDEST to 1,
        QuizDifficulty.HARD to 3,
        QuizDifficulty.MEDIUM to 3,
        QuizDifficulty.EASY to 2,
    )
    private val eightyOneQuizDistribution = mapOf(
        QuizDifficulty.HARDEST to 19,
        QuizDifficulty.HARD to 21,
        QuizDifficulty.MEDIUM to 21,
        QuizDifficulty.EASY to 20,
    )

    @Test
    fun `a pool of ten mock quizzes is sufficient for the nine quiz board`() {
        seedQuizzes(nineQuizDistribution + (QuizDifficulty.EASY to 3))

        assertInitialBoard(createMatch(QuizCount.NINE_9), nineQuizDistribution)
    }

    @Test
    fun `larger boards have the required difficulty distributions and unique positions`() {
        seedQuizzes(QuizDifficulty.entries.associateWith { 25 })

        assertInitialBoard(
            createMatch(QuizCount.TWENTY_FIVE_25),
            mapOf(QuizDifficulty.HARDEST to 5, QuizDifficulty.HARD to 7, QuizDifficulty.MEDIUM to 7, QuizDifficulty.EASY to 6),
        )
        assertInitialBoard(
            createMatch(QuizCount.FORTY_NINE_49),
            mapOf(QuizDifficulty.HARDEST to 11, QuizDifficulty.HARD to 13, QuizDifficulty.MEDIUM to 13, QuizDifficulty.EASY to 12),
        )
        assertInitialBoard(createMatch(QuizCount.EIGHTY_ONE_81), eightyOneQuizDistribution)
    }

    @Test
    fun `the largest board can be prepared when every difficulty has exactly enough quizzes`() {
        seedQuizzes(eightyOneQuizDistribution)

        assertInitialBoard(createMatch(QuizCount.EIGHTY_ONE_81), eightyOneQuizDistribution)
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty::class)
    fun `a shortage in any required difficulty leaves the match waiting without persisting a board`(difficulty: QuizDifficulty) {
        val required = nineQuizDistribution.getValue(difficulty)
        seedQuizzes(nineQuizDistribution + (difficulty to required - 1))
        val match = createMatch(QuizCount.NINE_9)

        val exception = assertThrows<InsufficientQuizzesException> { matchQuizService.prepareInitialBoard(match) }
        assertEquals(difficulty, exception.difficulty)
        assertEquals(required, exception.requiredCount)
        assertEquals(required - 1, exception.availableCount)
        assertEquals(MatchStatus.WAITING, match.status)
        assertEquals(0, persistedQuizCount(match))
    }

    @Test
    fun `the initial board is prepared only for a waiting match`() {
        seedQuizzes(nineQuizDistribution)
        val match = createMatch(QuizCount.NINE_9)
        match.start(LocalDateTime.of(2026, 12, 20, 12, 0))

        assertThrows<IllegalStateException> { matchQuizService.prepareInitialBoard(match) }
        assertEquals(0, persistedQuizCount(match))
    }

    private fun createMatch(quizCount: QuizCount): Match {
        val host = players.save(testPlayer("quiz-board-${UUID.randomUUID()}"))
        val match = matches.save(Match(host, MaxPlayers.TWO_2, quizCount))
        participants.save(MatchParticipant(match, host))
        return match
    }

    private fun seedQuizzes(counts: Map<QuizDifficulty, Int>) {
        val samples = counts.flatMap { (difficulty, count) ->
            List(count) { index -> Quiz("테스트 문제 $difficulty $index", "정답 $index", difficulty) }
        }
        quizzes.saveAll(samples)
    }

    private fun assertInitialBoard(match: Match, expected: Map<QuizDifficulty, Int>) {
        val board = matchQuizService.prepareInitialBoard(match)

        assertEquals(match.quizCount.count, board.size)
        assertEquals(expected, board.groupingBy { it.quiz.difficulty }.eachCount())
        assertEquals((1..match.quizCount.count).toList(), board.map { it.boardPosition })
        assertEquals(match.quizCount.count, board.map { requireNotNull(it.quiz.id) }.toSet().size)
        assertTrue(board.all { it.match.id == match.id && it.id == null && it.status == MatchQuizStatus.OPEN && it.solvedAt == null })
        assertEquals(MatchStatus.WAITING, match.status)
        assertEquals(0, persistedQuizCount(match))
    }

    private fun persistedQuizCount(match: Match): Int =
        requireNotNull(jdbc.queryForObject(
            "SELECT COUNT(*) FROM match_quizzes WHERE match_id = ?", Int::class.java, requireNotNull(match.id),
        ))
}
