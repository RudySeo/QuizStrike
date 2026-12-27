package com.quizstriker.match

import com.quizstriker.match.service.QuizReplacementRequested
import com.quizstriker.match.service.QuizReplacementService
import com.quizstriker.quiz.domain.QuizDifficulty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.event.TransactionalEventListener
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Import(QuizReplacementApiPersistenceTest.EventConfig::class)
class QuizReplacementApiPersistenceTest : GameplayApiTestSupport() {
    @Autowired
    private lateinit var replacement: QuizReplacementService

    @Autowired
    private lateinit var events: CommittedEvents

    @Autowired
    private lateinit var transactions: PlatformTransactionManager

    @TestConfiguration(proxyBeanMethods = false)
    class EventConfig {
        @Bean
        fun committedEvents() = CommittedEvents()
    }

    class CommittedEvents {
        val requests = ConcurrentLinkedQueue<QuizReplacementRequested>()

        @TransactionalEventListener
        fun record(request: QuizReplacementRequested) {
            requests.add(request)
        }
    }

    @Test
    fun `BEST 이후 10초에 교체하고 기존 도전자의 정답은 기존 출제에 반영한다`() {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizIds(game.id).first()
        val unused = seedQuiz(difficulty(quiz))
        val first = selectQuiz(game.host, game.id, quiz).get("quizResultId").asLong()
        val second = selectQuiz(guest, game.id, quiz).get("quizResultId").asLong()
        assertEquals(200, answer(game.host, game.id, first).statusCode())
        val request = events.requests.single { it.matchQuizId == quiz }
        assertEquals(quiz, request.matchQuizId)
        assertEquals(initialTime.plusSeconds(10), request.runAt)

        clock.set(requireNotNull(request.runAt).minusNanos(1_000))
        replacement.replace(game.id, quiz)
        assertEquals(9, boardCount(game.id))

        clock.set(requireNotNull(request.runAt))
        Executors.newFixedThreadPool(2).use { workers ->
            val calls = List(2) { workers.submit { replacement.replace(game.id, quiz) } }
            calls.forEach { it.get(10, TimeUnit.SECONDS) }
        }
        assertEquals(10, boardCount(game.id))
        val current = quizIds(game.id)[1]
        assertNotEquals(quiz, current)
        assertEquals(unused, originalQuiz(current))
        assertEquals("GOOD", json(answer(guest, game.id, second)).get("resultType").asString())
        val board = json(get(game.host, "/api/matches/${game.id}/state")).get("board")
        assertEquals(9, board.size())
        assertEquals(current, board[0].get("matchQuizId").asLong())
    }

    @Test
    fun `실패한 사람만 집계해 마지막 참가자가 실패하면 교체할 수 있다`() {
        val game = startGame()
        val guest = game.guests.single()
        val quiz = quizIds(game.id).first()
        val unused = seedQuiz(difficulty(quiz))
        val first = selectQuiz(game.host, game.id, quiz).get("quizResultId").asLong()
        assertEquals(200, post(game.host, "/api/matches/${game.id}/quiz-results/$first/give-up").statusCode())
        replacement.replace(game.id, quiz)
        assertEquals(9, boardCount(game.id))

        val second = selectQuiz(guest, game.id, quiz).get("quizResultId").asLong()
        repeat(3) { attempt ->
            assertEquals(200, answer(guest, game.id, second, attempt + 1, "오답").statusCode())
        }
        assertEquals(2, events.requests.count { it.matchQuizId == quiz })
        TransactionTemplate(transactions).executeWithoutResult {
            replacement.replace(game.id, quiz)
            assertEquals(10, boardCount(game.id))
            it.setRollbackOnly()
        }
        assertEquals(9, boardCount(game.id))
        assertEquals("OPEN", status(quiz))
        replacement.replace(game.id, quiz)
        assertEquals(10, boardCount(game.id))
        assertEquals(unused, originalQuiz(quizIds(game.id)[1]))
        assertEquals("UNSOLVED", status(quiz))
        assertEquals(2, resultCount(game.id))
    }

    @Test
    fun `미출제 후보가 없으면 기존 칸을 유지하고 새 풀이를 차단한다`() {
        val game = startGame()
        val quiz = quizIds(game.id).first()
        listOf(game.host, game.guests.single()).forEach { player ->
            val result = selectQuiz(player, game.id, quiz).get("quizResultId").asLong()
            assertEquals(200, post(player, "/api/matches/${game.id}/quiz-results/$result/give-up").statusCode())
        }
        replacement.replace(game.id, quiz)
        assertEquals(9, boardCount(game.id))
        assertEquals(quiz, quizIds(game.id).first())
        assertEquals("UNSOLVED", status(quiz))
        assertEquals(409, post(game.host, "/api/matches/${game.id}/quizzes/$quiz/select").statusCode())
    }

    private fun difficulty(matchQuizId: Long): QuizDifficulty =
        QuizDifficulty.valueOf(requireNotNull(jdbc.queryForObject(
            "SELECT q.difficulty FROM match_quizzes mq JOIN quizzes q ON q.id = mq.quiz_id WHERE mq.id = ?",
            String::class.java,
            matchQuizId,
        )))

    private fun originalQuiz(matchQuizId: Long): Long? =
        jdbc.queryForObject("SELECT quiz_id FROM match_quizzes WHERE id = ?", Long::class.javaObjectType, matchQuizId)

    private fun status(matchQuizId: Long): String? =
        jdbc.queryForObject("SELECT status FROM match_quizzes WHERE id = ?", String::class.java, matchQuizId)
}
