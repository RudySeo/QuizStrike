package com.quizstriker.match

import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.repository.QuizResultRepository
import com.quizstriker.testing.sendWithCsrfAsync
import com.quizstriker.match.service.QuizPlayService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

class QuizTimeoutApiPersistenceTest : GameplayApiTestSupport() {
    @Autowired
    private lateinit var quizPlay: QuizPlayService

    @Autowired
    private lateinit var results: QuizResultRepository

    @Autowired
    private lateinit var matches: MatchRepository

    @Autowired
    private lateinit var participants: MatchParticipantRepository

    @Autowired
    private lateinit var transactions: PlatformTransactionManager

    @Test
    fun `다른 문제를 선택하면 만료된 이전 풀이를 확정한다`() {
        val game = startGame()
        val (first, second) = quizIds(game.id)
        val result = selectQuiz(game.host, game.id, first).get("quizResultId").asLong()

        clock.set(initialTime.plusSeconds(30).minusNanos(1_000))
        assertEquals(409, post(game.host, "/api/matches/${game.id}/quizzes/$second/select").statusCode())

        clock.set(initialTime.plusSeconds(30))
        selectQuiz(game.host, game.id, second)
        assertEquals("TIMEOUT", resultType(result))
        assertEquals(409, post(game.host, "/api/matches/${game.id}/quizzes/$first/select").statusCode())
    }

    @Test
    fun `마감 전 접수한 세 번째 답변의 처리가 끝날 때까지 만료를 보류한다`() {
        val game = startGame()
        val result = selectQuiz(game.host, game.id, quizIds(game.id).first()).get("quizResultId").asLong()
        assertEquals(200, answer(game.host, game.id, result, 1, "오답").statusCode())
        assertEquals(200, answer(game.host, game.id, result, 2, "오답").statusCode())
        clock.set(initialTime.plusSeconds(29))
        val reply = requireNotNull(TransactionTemplate(transactions).execute {
            requireNotNull(matches.findByIdForShare(game.id))
            requireNotNull(participants.findByMatchAndPlayerForUpdate(game.id, game.host.id))
            val received = clock.observeNextRead()
            val pending = game.host.browser.sendWithCsrfAsync(answerRequest(game.id, result, 3, "세종대왕"))
            assertTrue(received.await(5, TimeUnit.SECONDS))

            clock.set(initialTime.plusSeconds(30))
            val candidate = results.findTimeoutCandidates(LocalDateTime.ofInstant(initialTime, ZoneOffset.UTC))
                .single { it.resultId == result }
            quizPlay.expire(candidate)
            assertEquals("SOLVING", results.findById(result).orElseThrow().resultType.name)
            pending
        })
        val response = reply.get(15, TimeUnit.SECONDS)
        assertEquals(200, response.statusCode(), response.body())
        assertEquals("BEST", resultType(result))
    }

    @Test
    fun `만료 후보를 반복 처리해도 타임아웃을 유지한다`() {
        val game = startGame()
        val result = selectQuiz(game.host, game.id, quizIds(game.id).first()).get("quizResultId").asLong()
        clock.set(initialTime.plusSeconds(30))
        val candidate = results.findTimeoutCandidates(LocalDateTime.ofInstant(initialTime, ZoneOffset.UTC))
            .single { it.resultId == result }
        TransactionTemplate(transactions).executeWithoutResult { transaction ->
            quizPlay.expire(candidate)
            assertEquals("TIMEOUT", results.findById(result).orElseThrow().resultType.name)
            transaction.setRollbackOnly()
        }
        assertEquals("SOLVING", resultType(result))
        quizPlay.expire(candidate)
        quizPlay.expire(candidate)
        assertEquals("TIMEOUT", resultType(result))
    }

    @Test
    fun `본인만 포기할 수 있고 같은 요청을 재전송해도 포기 상태를 유지한다`() {
        val game = startGame()
        val (first, second) = quizIds(game.id)
        val result = selectQuiz(game.host, game.id, first).get("quizResultId").asLong()
        val path = "/api/matches/${game.id}/quiz-results/$result/give-up"

        assertEquals(403, post(game.guests.single(), path).statusCode())
        repeat(2) {
            val response = post(game.host, path)
            assertEquals(200, response.statusCode())
            assertEquals("GIVE_UP", json(response).get("resultType").asString())
        }
        assertEquals("GIVE_UP", resultType(result))
        assertEquals(409, post(game.host, "/api/matches/${game.id}/quizzes/$first/select").statusCode())
        selectQuiz(game.host, game.id, second)
    }

    private fun resultType(resultId: Long): String? =
        jdbc.queryForObject("SELECT result_type FROM quiz_results WHERE id = ?", String::class.java, resultId)
}
