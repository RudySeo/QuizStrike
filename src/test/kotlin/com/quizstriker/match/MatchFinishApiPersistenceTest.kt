package com.quizstriker.match

import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.service.MatchFinishService
import com.quizstriker.match.service.PendingQuizAnswers
import com.quizstriker.testing.sendWithCsrfAsync
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MatchFinishApiPersistenceTest : GameplayApiTestSupport() {
    @Autowired
    private lateinit var finish: MatchFinishService

    @Autowired
    private lateinit var matches: MatchRepository

    @Autowired
    private lateinit var transactions: PlatformTransactionManager

    @Autowired
    private lateinit var pendingAnswers: PendingQuizAnswers

    @Test
    fun `진행 중 풀이와 무관한 요청이 게임 종료를 보류하지 않는다`() {
        val game = startGame()
        val deadline = initialTime.plusSeconds(180)
        clock.set(deadline.minusMillis(100))
        val selected = selectQuiz(game.host, game.id, quizIds(game.id).first())
        val unrelated = pendingAnswers.register(game.id, Long.MAX_VALUE)
        try {
            clock.set(deadline)
            assertNull(finish.finish(game.id))
            assertEquals("FINISHED", matchStatus(game.id))
            val resultId = selected.get("quizResultId").asLong()
            assertEquals("TIMEOUT", jdbc.queryForObject("SELECT result_type FROM quiz_results WHERE id = ?", String::class.java, resultId))
        } finally {
            pendingAnswers.remove(unrelated)
        }
    }

    @Test
    fun `마감 전 수신된 답변을 반영한 뒤 나머지 풀이를 종료한다`() {
        val game = startGame()
        val guest = game.guests.single()
        val (first, second) = quizIds(game.id)
        clock.set(initialTime.plusSeconds(170))
        val answered = selectQuiz(game.host, game.id, first).get("quizResultId").asLong()
        val unanswered = selectQuiz(guest, game.id, second).get("quizResultId").asLong()
        val deadline = initialTime.plusSeconds(180)
        clock.set(deadline.minusMillis(100))
        assertEquals(deadline, finish.finish(game.id))

        val reply = requireNotNull(TransactionTemplate(transactions).execute {
            requireNotNull(matches.findByIdForUpdate(game.id))
            val received = clock.observeNextRead()
            val pending = game.host.browser.sendWithCsrfAsync(answerRequest(game.id, answered, 1, "세종대왕"))
            assertTrue(received.await(5, TimeUnit.SECONDS))
            clock.set(deadline)
            assertEquals(deadline.plusMillis(100), finish.finish(game.id))
            assertEquals("RUNNING", matchStatus(game.id))
            pending
        })
        assertEquals("BEST", json(reply.get(15, TimeUnit.SECONDS)).get("resultType").asString())
        assertEquals(409, answer(guest, game.id, unanswered).statusCode())
        assertEquals(409, post(guest, "/api/matches/${game.id}/quizzes/$first/select").statusCode())
        guest.browser.close()

        clock.set(deadline.plusMillis(100))
        Executors.newFixedThreadPool(2).use { workers ->
            val calls = List(2) { workers.submit { finish.finish(game.id) } }
            calls.forEach { it.get(10, TimeUnit.SECONDS) }
        }

        val state = json(get(game.host, "/api/matches/${game.id}/state"))
        assertEquals("FINISHED", state.get("status").asString())
        assertEquals(deadline.toString(), state.get("endsAt").asString())
        assertEquals(deadline.plusMillis(100).toString(), state.get("endedAt").asString())
        assertEquals("TIMEOUT", jdbc.queryForObject("SELECT result_type FROM quiz_results WHERE id = ?", String::class.java, unanswered))
        val rankings = state.get("rankings").toList()
        assertEquals(listOf(game.host.id, guest.id), rankings.map { it.get("playerId").asLong() })
        assertTrue(rankings.first().get("score").asInt() > 0)
        assertEquals(0, rankings.last().get("score").asInt())
        assertFalse(state.toString().contains("세종대왕"))
        clock.set(deadline.plusSeconds(1))
        assertNull(finish.finish(game.id))
        assertEquals(state.get("endedAt"), json(get(game.host, "/api/matches/${game.id}/state")).get("endedAt"))
    }

    @Test
    fun `동점은 공동 순위로 표시하고 종료 롤백 시 순위를 공개하지 않는다`() {
        val game = startGame(capacity = 4)
        val players = listOf(game.host) + game.guests
        players.zip(listOf(10, 10, 8, 8)).forEach { (player, score) ->
            jdbc.update("UPDATE match_participants SET score = ? WHERE match_id = ? AND player_id = ?", score, game.id, player.id)
        }
        clock.set(initialTime.plusSeconds(180))
        TransactionTemplate(transactions).executeWithoutResult {
            finish.finish(game.id)
            it.setRollbackOnly()
        }
        val before = json(get(game.host, "/api/matches/${game.id}/state"))
        assertEquals("RUNNING", before.get("status").asString())
        assertTrue(before.get("rankings").isNull)

        finish.finish(game.id)
        val rankings = json(get(game.host, "/api/matches/${game.id}/state")).get("rankings").toList()
        assertEquals(listOf(1, 1, 3, 3), rankings.map { it.get("rank").asInt() })
        assertEquals(listOf(10, 10, 8, 8), rankings.map { it.get("score").asInt() })
    }
}
