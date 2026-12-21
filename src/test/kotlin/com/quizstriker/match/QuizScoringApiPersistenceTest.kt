package com.quizstriker.match

import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.service.QuizPlayService
import com.quizstriker.quiz.domain.QuizDifficulty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.JsonNode
import java.net.http.HttpResponse
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class QuizScoringApiPersistenceTest @Autowired constructor(
    private val quizPlay: QuizPlayService,
    private val matches: MatchRepository,
    private val transactionManager: PlatformTransactionManager,
) : GameplayApiTestSupport() {
    @Test
    fun `four concurrent correct submissions award one best and three good results`() {
        val game = startGame(4)
        val quiz = quizForDifficulty(game.id, QuizDifficulty.HARD)
        val players = listOf(game.host) + game.guests
        val selections = players.map { selectResult(it, game, quiz) }
        val requests = players.zip(selections).map { (player, result) ->
            player.browser.sendAsync(answerRequest(game.id, result, 1, " 세종 대왕 "), HttpResponse.BodyHandlers.ofString())
        }
        val responses = requests.map { successfulAnswer(it.get(20, TimeUnit.SECONDS)) }

        assertEquals(listOf("BEST", "GOOD", "GOOD", "GOOD"), responses.map { it.get("resultType").asString() }.sorted())
        assertEquals(listOf(3, 3, 3, 6), responses.map { it.get("earnedScore").asInt() }.sorted())
        assertEquals(1, bestCount(quiz))
        assertEquals("SOLVED", quizStatus(quiz))
        assertEquals(15, players.sumOf { score(game.id, it.id) })
        players.zip(responses).forEach { (player, result) ->
            assertEquals(result.get("earnedScore").asInt(), score(game.id, player.id))
        }
        assertTrue(responses.all { !it.has("answer") && it.get("correct").asBoolean() })
    }

    @Test
    fun `each difficulty awards its specified best and good points and scores accumulate`() {
        val game = startGame()
        val guest = game.guests.single()
        val baseScores = mapOf(
            QuizDifficulty.EASY to 1, QuizDifficulty.MEDIUM to 2,
            QuizDifficulty.HARD to 3, QuizDifficulty.HARDEST to 5,
        )
        for ((difficulty, base) in baseScores) {
            val quiz = quizForDifficulty(game.id, difficulty)
            val hostResult = selectResult(game.host, game, quiz)
            val guestResult = selectResult(guest, game, quiz)
            val best = successfulAnswer(answer(game.host, game.id, hostResult))
            val good = successfulAnswer(answer(guest, game.id, guestResult))
            assertEquals("BEST", best.get("resultType").asString())
            assertEquals("GOOD", good.get("resultType").asString())
            assertEquals(base * 2, best.get("earnedScore").asInt())
            assertEquals(base, good.get("earnedScore").asInt())
        }
        assertEquals(22, score(game.id, game.host.id))
        assertEquals(11, score(game.id, guest.id))
    }

    @Test
    fun `wrong attempts and successful attempt replays do not add extra points`() {
        val game = startGame()
        val quiz = quizForDifficulty(game.id, QuizDifficulty.HARD)
        val resultId = selectResult(game.host, game, quiz)
        val wrong = successfulAnswer(answer(game.host, game.id, resultId, 1, "오답"))
        assertEquals(1, wrong.get("wrongCount").asInt())
        assertEquals(2, wrong.get("nextAttemptNo").asInt())
        val best = successfulAnswer(answer(game.host, game.id, resultId, 2))
        assertEquals("BEST", best.get("resultType").asString())
        clock.set(initialTime.plusSeconds(180))
        val replay = successfulAnswer(answer(game.host, game.id, resultId, 2))
        assertTrue(replay.get("replayed").asBoolean())
        assertTrue(replay.get("correct").asBoolean())
        val oldWrong = successfulAnswer(answer(game.host, game.id, resultId, 1, "오답"))
        assertFalse(oldWrong.get("correct").asBoolean())
        assertTrue(oldWrong.get("replayed").asBoolean())
        assertEquals(409, answer(game.host, game.id, resultId, 3).statusCode())
        assertEquals(6, score(game.id, game.host.id))
        assertEquals(1, bestCount(quiz))
    }

    @Test
    fun `concurrent duplicates of one correct attempt award points once`() {
        val game = startGame()
        val quiz = quizForDifficulty(game.id, QuizDifficulty.EASY)
        val result = selectResult(game.host, game, quiz)
        val requests = List(2) {
            game.host.browser.sendAsync(answerRequest(game.id, result, 1, "세종대왕"), HttpResponse.BodyHandlers.ofString())
        }
        val responses = requests.map { successfulAnswer(it.get(20, TimeUnit.SECONDS)) }
        assertEquals(1, responses.count { it.get("replayed").asBoolean() })
        assertEquals(1, bestCount(quiz))
        assertEquals(2, score(game.id, game.host.id))
    }

    @Test
    fun `all wrong answers through the public API exhaust exactly three attempts`() {
        val game = startGame()
        val result = selectResult(game.host, game, quizIds(game.id).first())
        for (attempt in 1..3) {
            val response = successfulAnswer(answer(game.host, game.id, result, attempt, "오답"))
            assertEquals(attempt, response.get("wrongCount").asInt())
            assertEquals(if (attempt == 3) "WRONG_LIMIT" else "SOLVING", response.get("resultType").asString())
        }
        assertEquals(0, score(game.id, game.host.id))
        assertEquals(0, jdbc.queryForObject("SELECT earned_score FROM quiz_results WHERE id = ?", Int::class.java, result))
    }

    @Test
    fun `best follows the first successful processing even if another answer arrived earlier`() {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizIds(game.id).first()
        val earlier = selectResult(game.host, game, quiz)
        val later = selectResult(guest, game, quiz)
        clock.set(initialTime.plusSeconds(3))
        assertEquals(QuizResultType.BEST, quizPlay.submit(guest.id, game.id, later, 1, "세종대왕", initialTime.plusSeconds(2)).resultType)
        assertEquals(QuizResultType.GOOD, quizPlay.submit(game.host.id, game.id, earlier, 1, "세종대왕", initialTime.plusSeconds(1)).resultType)
        assertEquals(1, bestCount(quiz))
    }

    @Test
    fun `a rolled back best allows the waiting correct submission to become best`() {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizForDifficulty(game.id, QuizDifficulty.HARD)
        val hostResult = selectResult(game.host, game, quiz)
        val guestResult = selectResult(guest, game, quiz)
        lateinit var pending: CompletableFuture<HttpResponse<String>>

        assertThrows<DataIntegrityViolationException> {
            TransactionTemplate(transactionManager).executeWithoutResult {
                assertEquals(QuizResultType.BEST, quizPlay.submit(game.host.id, game.id, hostResult, 1, "세종대왕", initialTime).resultType)
                matches.flush()
                assertEquals(6, score(game.id, game.host.id))
                assertEquals("SOLVED", quizStatus(quiz))
                pending = guest.browser.sendAsync(answerRequest(game.id, guestResult, 1, "세종대왕"), HttpResponse.BodyHandlers.ofString())
                assertThrows<TimeoutException> { pending.get(350, TimeUnit.MILLISECONDS) }
                clock.set(initialTime.plusSeconds(4))
                throw DataIntegrityViolationException("Injected failure after best and score changes")
            }
        }

        val committed = successfulAnswer(pending.get(20, TimeUnit.SECONDS))
        assertEquals("BEST", committed.get("resultType").asString())
        assertEquals(0, score(game.id, game.host.id))
        assertEquals("SOLVING", jdbc.queryForObject("SELECT result_type FROM quiz_results WHERE id = ?", String::class.java, hostResult))
        assertEquals(0, jdbc.queryForObject("SELECT earned_score FROM quiz_results WHERE id = ?", Int::class.java, hostResult))
        assertEquals(6, score(game.id, guest.id))
        assertEquals(1, bestCount(quiz))
        assertEquals(
            LocalDateTime.ofInstant(initialTime.plusSeconds(4), ZoneOffset.UTC),
            jdbc.queryForObject("SELECT solved_at FROM match_quizzes WHERE id = ?", LocalDateTime::class.java, quiz),
        )
        assertEquals("GOOD", successfulAnswer(answer(game.host, game.id, hostResult)).get("resultType").asString())
    }

    @Test
    fun `a waiting correct submission observes good after the conditional update commits`() {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizForDifficulty(game.id, QuizDifficulty.HARD)
        val first = selectResult(game.host, game, quiz)
        val second = selectResult(guest, game, quiz)

        val pending = requireNotNull(TransactionTemplate(transactionManager).execute {
            assertEquals(QuizResultType.BEST, quizPlay.submit(game.host.id, game.id, first, 1, "세종대왕", initialTime).resultType)
            matches.flush()
            val competing = guest.browser.sendAsync(answerRequest(game.id, second, 1, "세종대왕"), HttpResponse.BodyHandlers.ofString())
            assertThrows<TimeoutException> { competing.get(350, TimeUnit.MILLISECONDS) }
            competing
        })

        assertEquals("GOOD", successfulAnswer(pending.get(20, TimeUnit.SECONDS)).get("resultType").asString())
        assertEquals(1, bestCount(quiz))
        assertEquals(6, score(game.id, game.host.id))
        assertEquals(3, score(game.id, guest.id))
    }

    @Test
    fun `different quizzes can commit independently in the same MySQL match`() {
        val game = startGame()
        val guest = game.guests.single()
        val firstQuiz = quizForDifficulty(game.id, QuizDifficulty.EASY)
        val secondQuiz = quizForDifficulty(game.id, QuizDifficulty.HARD)
        val first = selectResult(game.host, game, firstQuiz)
        val second = selectResult(guest, game, secondQuiz)
        val mysql = jdbc.execute(ConnectionCallback { connection -> connection.metaData.databaseProductName == "MySQL" }) == true

        val pending = requireNotNull(TransactionTemplate(transactionManager).execute {
            assertEquals(QuizResultType.BEST, quizPlay.submit(game.host.id, game.id, first, 1, "세종대왕", initialTime).resultType)
            val competing = guest.browser.sendAsync(answerRequest(game.id, second, 1, "세종대왕"), HttpResponse.BodyHandlers.ofString())
            // 실제 MySQL의 공유 락에서는 첫 커밋을 기다리지 않고 다른 문제를 처리할 수 있다.
            if (mysql) {
                assertEquals("BEST", successfulAnswer(competing.get(5, TimeUnit.SECONDS)).get("resultType").asString())
            }
            competing
        })

        assertEquals("BEST", successfulAnswer(pending.get(20, TimeUnit.SECONDS)).get("resultType").asString())
        assertEquals(1, bestCount(firstQuiz))
        assertEquals(1, bestCount(secondQuiz))
        assertEquals(2, score(game.id, game.host.id))
        assertEquals(6, score(game.id, guest.id))
    }

    @Test
    fun `a completed selection remains eligible when the first correct update waits for it`() {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizIds(game.id).first()
        val hostResult = selectResult(game.host, game, quiz)
        val (guestResult, pending) = requireNotNull(TransactionTemplate(transactionManager).execute {
            val selected = quizPlay.select(guest.id, game.id, quiz)
            val submitting = game.host.browser.sendAsync(answerRequest(game.id, hostResult, 1, "세종대왕"), HttpResponse.BodyHandlers.ofString())
            assertThrows<TimeoutException> { submitting.get(350, TimeUnit.MILLISECONDS) }
            selected.quizResultId to submitting
        })
        assertEquals("BEST", successfulAnswer(pending.get(20, TimeUnit.SECONDS)).get("resultType").asString())
        assertEquals("GOOD", successfulAnswer(answer(guest, game.id, guestResult)).get("resultType").asString())
        assertEquals(2, resultCount(game.id))
    }

    @Test
    fun `the same player's next selection waits for its current answer to commit`() {
        val game = startGame()
        val (firstQuiz, secondQuiz) = quizIds(game.id)
        val result = selectResult(game.host, game, firstQuiz)
        val pending = requireNotNull(TransactionTemplate(transactionManager).execute {
            assertEquals(QuizResultType.BEST, quizPlay.submit(game.host.id, game.id, result, 1, "세종대왕", initialTime).resultType)
            val selecting = game.host.browser.sendAsync(selectionRequest(game.id, secondQuiz), HttpResponse.BodyHandlers.ofString())
            assertThrows<TimeoutException> { selecting.get(350, TimeUnit.MILLISECONDS) }
            selecting
        })

        assertEquals(200, pending.get(20, TimeUnit.SECONDS).statusCode())
        assertEquals(2, resultCount(game.id))
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM quiz_results WHERE match_participant_id = ? AND result_type = 'SOLVING'",
            Int::class.java, participantId(game.id, game.host.id),
        ))
    }

    @Test
    fun `a new selection waiting behind a committed best is rejected`() {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizIds(game.id).first()
        val result = selectResult(game.host, game, quiz)

        val pending = requireNotNull(TransactionTemplate(transactionManager).execute {
            assertEquals(QuizResultType.BEST, quizPlay.submit(game.host.id, game.id, result, 1, "세종대왕", initialTime).resultType)
            val selecting = guest.browser.sendAsync(selectionRequest(game.id, quiz), HttpResponse.BodyHandlers.ofString())
            assertThrows<TimeoutException> { selecting.get(350, TimeUnit.MILLISECONDS) }
            selecting
        })
        assertEquals(409, pending.get(20, TimeUnit.SECONDS).statusCode())
        assertEquals(1, resultCount(game.id))
        assertEquals(1, bestCount(quiz))
    }

    @ParameterizedTest
    @ValueSource(longs = [30L, 180L])
    fun `an HTTP answer received just before a deadline still scores after waiting for a lock`(deadlineSeconds: Long) {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizIds(game.id).first()
        if (deadlineSeconds == 180L) {
            clock.set(initialTime.plusSeconds(170))
        }
        val first = selectResult(game.host, game, quiz)
        val second = selectResult(guest, game, quiz)
        val deadline = initialTime.plusSeconds(deadlineSeconds)
        clock.set(deadline.minusMillis(100))

        val pending = requireNotNull(TransactionTemplate(transactionManager).execute {
            requireNotNull(matches.findByIdForUpdate(game.id))
            val received = clock.observeNextRead()
            val request = game.host.browser.sendAsync(answerRequest(game.id, first, 1, "세종대왕"), HttpResponse.BodyHandlers.ofString())
            assertTrue(received.await(5, TimeUnit.SECONDS))
            assertThrows<TimeoutException> { request.get(350, TimeUnit.MILLISECONDS) }
            clock.set(deadline.plusMillis(1))
            request
        })

        assertEquals("BEST", successfulAnswer(pending.get(20, TimeUnit.SECONDS)).get("resultType").asString())
        clock.set(deadline)
        assertEquals(409, answer(guest, game.id, second).statusCode())
        assertEquals(0, score(game.id, guest.id))
    }

    @Test
    fun `an existing solver receives good on the original problem after its board position is replaced`() {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizIds(game.id).first()
        val first = selectResult(game.host, game, quiz)
        val second = selectResult(guest, game, quiz)
        assertEquals("BEST", successfulAnswer(answer(game.host, game.id, first)).get("resultType").asString())
        val difficulty = QuizDifficulty.valueOf(requireNotNull(jdbc.queryForObject(
            "SELECT q.difficulty FROM quizzes q JOIN match_quizzes mq ON mq.quiz_id = q.id WHERE mq.id = ?", String::class.java, quiz,
        )))
        val replacement = seedQuiz(difficulty)
        jdbc.update("INSERT INTO match_quizzes (match_id, quiz_id, board_position, status) VALUES (?, ?, 1, 'OPEN')", game.id, replacement)
        val newestId = requireNotNull(jdbc.queryForObject("SELECT MAX(id) FROM match_quizzes WHERE match_id = ? AND board_position = 1", Long::class.java, game.id))

        clock.set(initialTime.plusSeconds(11))
        assertEquals("GOOD", successfulAnswer(answer(guest, game.id, second)).get("resultType").asString())
        assertEquals(difficulty.baseScore, score(game.id, guest.id))
        assertEquals("OPEN", quizStatus(newestId))
        assertEquals(1, bestCount(quiz))
    }

    @Test
    fun `the answer API validates field types and the owner of the original result`() {
        val game = startGame()
        val quiz = quizIds(game.id).first()
        val result = selectResult(game.host, game, quiz)
        val url = "/api/matches/${game.id}/quiz-results/$result/answers"
        val invalidBodies = listOf(
            mapOf("attemptNo" to 1.5, "answer" to "세종대왕"),
            mapOf("attemptNo" to "1", "answer" to "세종대왕"),
            mapOf("attemptNo" to 4, "answer" to "세종대왕"),
            mapOf("attemptNo" to 1, "answer" to 123),
            mapOf("attemptNo" to 1, "answer" to " "),
            mapOf("attemptNo" to 1),
            mapOf("attemptNo" to null, "answer" to "세종대왕"),
            mapOf("answer" to "세종대왕"),
            mapOf("attemptNo" to 1, "answer" to null),
        )
        invalidBodies.forEach { assertEquals(400, post(game.host, url, it).statusCode(), it.toString()) }
        assertEquals(401, send(browser(), answerRequest(game.id, result, 1, "세종대왕")).statusCode())
        assertEquals(403, answer(game.guests.single(), game.id, result).statusCode())
        assertEquals(404, answer(game.host, game.id, -1).statusCode())
        assertEquals(0, score(game.id, game.host.id))
        assertEquals("OPEN", quizStatus(quiz))
    }

    private fun selectResult(guest: Guest, game: Game, quizId: Long): Long =
        selectQuiz(guest, game.id, quizId).get("quizResultId").asLong()

    private fun successfulAnswer(response: HttpResponse<String>): JsonNode {
        assertEquals(200, response.statusCode(), response.body())
        return json(response)
    }

    private fun quizForDifficulty(matchId: Long, difficulty: QuizDifficulty): Long =
        requireNotNull(jdbc.queryForObject(
            "SELECT mq.id FROM match_quizzes mq JOIN quizzes q ON q.id = mq.quiz_id WHERE mq.match_id = ? AND q.difficulty = ? ORDER BY mq.id LIMIT 1",
            Long::class.java, matchId, difficulty.name,
        ))

    private fun score(matchId: Long, playerId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT score FROM match_participants WHERE match_id = ? AND player_id = ?", Int::class.java, matchId, playerId))

    private fun bestCount(quizId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM quiz_results WHERE match_quiz_id = ? AND result_type = 'BEST'", Int::class.java, quizId))

    private fun quizStatus(quizId: Long): String? =
        jdbc.queryForObject("SELECT status FROM match_quizzes WHERE id = ?", String::class.java, quizId)
}
