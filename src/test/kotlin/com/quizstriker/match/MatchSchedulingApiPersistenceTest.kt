package com.quizstriker.match

import com.quizstriker.quiz.domain.QuizDifficulty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.test.context.TestPropertySource
import java.time.Instant
import java.util.concurrent.TimeUnit

@TestPropertySource(properties = [
    "quizstriker.finish.events-enabled=true",
    "quizstriker.replacement.events-enabled=true",
])
class MatchSchedulingApiPersistenceTest : GameplayApiTestSupport() {
    @Test
    fun `커밋된 BEST와 게임 시작은 실제 교체 및 종료 작업을 예약한다`() {
        seedQuizzes()
        val game = fullMatch()
        val base = Instant.now()
        clock.set(base.minusSeconds(168))
        val started = post(game.host, "/api/matches/${game.id}/start")
        assertEquals(200, started.statusCode())
        val deadline = Instant.parse(json(started).get("endsAt").asString())
        val original = quizIds(game.id).first()
        val solvedAt = Instant.now().minusSeconds(8)
        clock.set(solvedAt)
        val selected = selectQuiz(game.host, game.id, original)
        seedQuiz(QuizDifficulty.valueOf(selected.get("difficulty").asString()))
        assertEquals(200, answer(game.host, game.id, selected.get("quizResultId").asLong()).statusCode())
        assertEquals(9, boardCount(game.id))
        clock.set(solvedAt.plusSeconds(10))
        await { boardCount(game.id) == 10 }
        assertEquals("RUNNING", matchStatus(game.id))

        clock.set(deadline)
        await { matchStatus(game.id) == "FINISHED" }
        val finalState = json(get(game.host, "/api/matches/${game.id}/state"))
        assertEquals(game.host.id, finalState.get("rankings").get(0).get("playerId").asLong())
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (System.nanoTime() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        assertTrue(condition(), "Scheduled database change did not occur")
    }
}
