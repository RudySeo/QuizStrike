package com.quizstriker.match

import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.exception.InvalidQuizSubmissionException
import com.quizstriker.match.exception.MatchParticipantAccessException
import com.quizstriker.match.exception.MatchPlayUnavailableException
import com.quizstriker.match.exception.QuizResultNotFoundException
import com.quizstriker.match.exception.QuizSubmissionConflictException
import com.quizstriker.match.service.QuizPlayService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class QuizAnswerEvaluationPersistenceTest @Autowired constructor(
    private val quizPlay: QuizPlayService,
) : GameplayApiTestSupport() {
    @Test
    fun `three wrong attempts end the result and retransmissions do not consume attempts`() {
        val game = startGame()
        val resultId = selectedResult(game)

        val first = quizPlay.submit(game.host.id, game.id, resultId, 1, "오답", initialTime)
        assertFalse(first.correct)
        assertFalse(first.replayed)
        assertEquals(1, first.wrongCount)
        assertEquals(2, first.nextAttemptNo)
        val replay = quizPlay.submit(game.host.id, game.id, resultId, 1, "오답", initialTime)
        assertTrue(replay.replayed)
        assertEquals(1, replay.wrongCount)

        val second = quizPlay.submit(game.host.id, game.id, resultId, 2, "오답", initialTime)
        assertEquals(QuizResultType.SOLVING, second.resultType)
        assertEquals(2, second.wrongCount)
        assertEquals(3, second.nextAttemptNo)
        assertEquals(2, quizPlay.submit(game.host.id, game.id, resultId, 1, "오답", initialTime).wrongCount)

        val third = quizPlay.submit(game.host.id, game.id, resultId, 3, "오답", initialTime)
        assertEquals(QuizResultType.WRONG_LIMIT, third.resultType)
        assertEquals(3, third.wrongCount)
        assertEquals(0, third.earnedScore)
        assertNull(third.nextAttemptNo)
        assertTrue(quizPlay.submit(game.host.id, game.id, resultId, 3, "오답", initialTime).replayed)
        assertEquals(3, wrongCount(resultId))
    }

    @Test
    fun `invalid and skipped attempt numbers cannot change the result`() {
        val game = startGame()
        val resultId = selectedResult(game)
        assertThrows<QuizSubmissionConflictException> {
            quizPlay.submit(game.host.id, game.id, resultId, 2, "오답", initialTime)
        }
        for (number in listOf(0, 4)) {
            assertThrows<InvalidQuizSubmissionException> {
                quizPlay.submit(game.host.id, game.id, resultId, number, "오답", initialTime)
            }
        }
        assertThrows<InvalidQuizSubmissionException> {
            quizPlay.submit(game.host.id, game.id, resultId, 1, " ", initialTime)
        }
        assertEquals(0, wrongCount(resultId))
    }

    @Test
    fun `correct Korean answers ignore surrounding and internal whitespace`() {
        val game = startGame()
        val result = quizPlay.submit(game.host.id, game.id, selectedResult(game), 1, "  세종 대왕 ", initialTime)
        assertTrue(result.correct)
        assertEquals(0, result.wrongCount)
    }

    @Test
    fun `correct English answers use case insensitive normalization`() {
        val game = startGame(answer = "SQL")
        val result = quizPlay.submit(game.host.id, game.id, selectedResult(game), 1, " sql ", initialTime)
        assertTrue(result.correct)
        assertEquals(0, result.wrongCount)
    }

    @Test
    fun `answer time is based on receipt even when processing occurs after the personal deadline`() {
        val game = startGame()
        clock.set(initialTime.plusSeconds(10))
        val resultId = selectedResult(game)
        clock.set(initialTime.plusSeconds(41))

        assertThrows<QuizSubmissionConflictException> {
            quizPlay.submit(game.host.id, game.id, resultId, 1, "오답", initialTime.plusSeconds(9))
        }
        val accepted = quizPlay.submit(game.host.id, game.id, resultId, 1, "오답", initialTime.plusMillis(39999))
        assertEquals(1, accepted.wrongCount)
        assertThrows<QuizSubmissionConflictException> {
            quizPlay.submit(game.host.id, game.id, resultId, 2, "오답", initialTime.plusSeconds(40))
        }
        assertEquals(1, wrongCount(resultId))
    }

    @Test
    fun `game submission deadline also excludes answers received at exactly 180 seconds`() {
        val game = startGame()
        clock.set(initialTime.plusSeconds(170))
        val resultId = selectedResult(game)
        clock.set(initialTime.plusSeconds(181))
        val accepted = quizPlay.submit(game.host.id, game.id, resultId, 1, "오답", initialTime.plusMillis(179900))
        assertEquals(1, accepted.wrongCount)
        assertThrows<MatchPlayUnavailableException> {
            quizPlay.submit(game.host.id, game.id, resultId, 2, "오답", initialTime.plusSeconds(180))
        }
        assertEquals(1, wrongCount(resultId))
    }

    @Test
    fun `only the owner can submit an existing result from the specified match`() {
        val game = startGame()
        val resultId = selectedResult(game)
        val other = fullMatch()
        assertThrows<MatchParticipantAccessException> {
            quizPlay.submit(game.guests.single().id, game.id, resultId, 1, "오답", initialTime)
        }
        assertThrows<QuizResultNotFoundException> {
            quizPlay.submit(other.host.id, other.id, resultId, 1, "오답", initialTime)
        }
        assertEquals(0, wrongCount(resultId))
    }

    @Test
    fun `concurrent requests for the same wrong attempt increment only once`() {
        val game = startGame()
        val resultId = selectedResult(game)
        val gate = CountDownLatch(1)
        Executors.newFixedThreadPool(2).use { executor ->
            val requests = List(2) {
                executor.submit<com.quizstriker.match.dto.QuizAnswerResponse> {
                    gate.await()
                    quizPlay.submit(game.host.id, game.id, resultId, 1, "오답", initialTime)
                }
            }
            gate.countDown()
            val responses = requests.map { it.get(20, TimeUnit.SECONDS) }
            assertEquals(listOf(1, 1), responses.map { it.wrongCount })
            assertEquals(1, responses.count { it.replayed })
        }
        assertEquals(1, wrongCount(resultId))
    }

    private fun selectedResult(game: Game): Long =
        selectQuiz(game.host, game.id, quizIds(game.id).first()).get("quizResultId").asLong()

    private fun wrongCount(resultId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT wrong_count FROM quiz_results WHERE id = ?", Int::class.java, resultId))
}
