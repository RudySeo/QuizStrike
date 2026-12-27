package com.quizstriker.match

import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.quiz.domain.QuizDifficulty
import com.quizstriker.match.service.QuizReplacementService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.JsonNode
import java.time.LocalDateTime
import java.time.ZoneOffset

class MatchStateApiPersistenceTest : GameplayApiTestSupport() {
    @Autowired
    private lateinit var replacement: QuizReplacementService

    @Test
    fun `a participant sees the current board scores and remaining game time without answers`() {
        val game = startGame()
        jdbc.update("UPDATE match_participants SET score = 6 WHERE match_id = ? AND player_id = ?", game.id, game.host.id)
        clock.set(initialTime.plusMillis(10500))

        val state = state(game.host, game.id)
        assertEquals("RUNNING", state.get("status").asString())
        assertEquals("TWO_2", state.get("maxPlayers").asString())
        assertEquals("NINE_9", state.get("quizCount").asString())
        assertEquals(169500L, state.get("remainingMillis").asLong())
        assertEquals(game.host.id, state.get("hostPlayerId").asLong())
        val roster = state.get("participants").toList()
        assertEquals(listOf(game.host.id, game.guests.single().id), roster.map { it.get("playerId").asLong() })
        assertEquals(listOf(6, 0), roster.map { it.get("score").asInt() })
        assertTrue(roster.all { it.get("nickname").asString().isNotBlank() })
        val board = state.get("board").toList()
        assertEquals((1..9).toList(), board.map { it.get("boardPosition").asInt() })
        assertEquals(mapOf("HARDEST" to 1, "HARD" to 3, "MEDIUM" to 3, "EASY" to 2), board.groupingBy { it.get("difficulty").asString() }.eachCount())
        assertTrue(board.all { it.get("status").asString() == "OPEN" && it.get("solvingCount").asInt() == 0 })
        assertTrue(board.all { !it.has("answer") && !it.has("question") })
        assertFalse(state.toString().contains("세종대왕"))
        assertEquals(403, get(register(), "/api/matches/${game.id}/state").statusCode())
        assertEquals(404, get(game.host, "/api/matches/-1/state").statusCode())
    }

    @Test
    fun `board counts only active solvers and includes the requesting player's own result`() {
        val game = startGame(4)
        val (firstQuiz, secondQuiz) = quizIds(game.id)
        recordResult(game.host, game.id, firstQuiz, QuizResultType.SOLVING, 10)
        recordResult(game.guests[0], game.id, firstQuiz, QuizResultType.SOLVING, 20)
        recordResult(game.guests[1], game.id, firstQuiz, QuizResultType.SOLVING, 0)
        recordResult(game.host, game.id, secondQuiz, QuizResultType.WRONG_LIMIT, 5)
        clock.set(initialTime.plusSeconds(40))

        val hostBoard = state(game.host, game.id).get("board")
        val first = hostBoard.first { it.get("matchQuizId").asLong() == firstQuiz }
        val second = hostBoard.first { it.get("matchQuizId").asLong() == secondQuiz }
        assertEquals(1, first.get("solvingCount").asInt())
        assertEquals("SOLVING", first.get("myResultType").asString())
        assertEquals("WRONG_LIMIT", second.get("myResultType").asString())
        val otherBoard = state(game.guests[2], game.id).get("board")
        assertTrue(otherBoard.all { it.get("myResultType").isNull })
    }

    @Test
    fun `logging in again restores the same score and ongoing attempt`() {
        val game = startGame()
        val quizId = quizIds(game.id).first()
        jdbc.update("UPDATE match_participants SET score = 6 WHERE match_id = ? AND player_id = ?", game.id, game.host.id)
        val selected = selectQuiz(game.host, game.id, quizId)
        val resultId = selected.get("quizResultId").asLong()
        assertEquals(200, answer(game.host, game.id, resultId, 1, "오답").statusCode())
        game.host.browser.close()
        clock.set(initialTime.plusSeconds(10))

        val reconnected = reconnect(game.host)
        val gameState = state(reconnected, game.id)
        val participant = gameState.get("participants").first { it.get("playerId").asLong() == game.host.id }
        assertEquals(6, participant.get("score").asInt())
        assertEquals(2, gameState.get("participants").size())
        assertEquals(170000L, gameState.get("remainingMillis").asLong())
        val resumed = gameState.get("activeQuiz")
        assertEquals(selected.get("quizResultId"), resumed.get("quizResultId"))
        assertEquals(selected.get("startedAt"), resumed.get("startedAt"))
        assertEquals(selected.get("expiresAt"), resumed.get("expiresAt"))
        assertEquals(1, resumed.get("wrongCount").asInt())
        assertEquals(2, resumed.get("nextAttemptNo").asInt())
        assertEquals(1, resultCount(game.id))
        assertFalse(resumed.toString().contains("세종대왕"))
        assertTrue(state(game.guests.single(), game.id).get("activeQuiz").isNull)
        assertEquals("BEST", json(answer(reconnected, game.id, resultId, 2)).get("resultType").asString())
        assertTrue(state(reconnected, game.id).get("activeQuiz").isNull)
    }

    @Test
    fun `reconnecting can resume a replaced quiz until its original deadline`() {
        val game = startGame()
        val guest = game.guests.single()
        val original = quizIds(game.id).first()
        val selected = selectQuiz(guest, game.id, original)
        val hostSelection = selectQuiz(game.host, game.id, original)
        seedQuiz(QuizDifficulty.valueOf(selected.get("difficulty").asString()))
        assertEquals(200, answer(game.host, game.id, hostSelection.get("quizResultId").asLong()).statusCode())
        guest.browser.close()
        clock.set(initialTime.plusSeconds(10))
        replacement.replace(game.id, original)

        val reconnected = reconnect(guest)
        val afterReplacement = state(reconnected, game.id)
        assertFalse(afterReplacement.get("board").any { it.get("matchQuizId").asLong() == original })
        assertEquals(selected, afterReplacement.get("activeQuiz"))

        clock.set(initialTime.plusSeconds(30))
        assertTrue(state(reconnected, game.id).get("activeQuiz").isNull)
        assertEquals(409, answer(reconnected, game.id, selected.get("quizResultId").asLong()).statusCode())
    }

    @Test
    fun `game submission deadline limits active quiz recovery`() {
        val game = startGame()
        clock.set(initialTime.plusSeconds(170))
        val selected = selectQuiz(game.host, game.id, quizIds(game.id).first())
        assertEquals(initialTime.plusSeconds(180).toString(), selected.get("expiresAt").asString())

        clock.set(initialTime.plusSeconds(180).minusMillis(1))
        assertEquals(selected, state(game.host, game.id).get("activeQuiz"))
        clock.set(initialTime.plusSeconds(180))
        assertTrue(state(game.host, game.id).get("activeQuiz").isNull)
    }

    @Test
    fun `the latest issuance occupies each board position`() {
        val game = startGame()
        val original = quizIds(game.id).first()
        val difficulty = requireNotNull(jdbc.queryForObject(
            "SELECT q.difficulty FROM match_quizzes mq JOIN quizzes q ON q.id = mq.quiz_id WHERE mq.id = ?",
            String::class.java, original,
        ))
        val replacementQuiz = seedQuiz(QuizDifficulty.valueOf(difficulty))
        jdbc.update("UPDATE match_quizzes SET status = 'SOLVED', solved_at = ? WHERE id = ?", LocalDateTime.ofInstant(initialTime, ZoneOffset.UTC), original)
        recordResult(game.host, game.id, original, QuizResultType.BEST, 0)
        jdbc.update(
            "INSERT INTO match_quizzes (match_id, quiz_id, board_position, status) VALUES (?, ?, 1, 'OPEN')",
            game.id, replacementQuiz,
        )

        val latest = requireNotNull(jdbc.queryForObject(
            "SELECT MAX(id) FROM match_quizzes WHERE match_id = ? AND board_position = 1", Long::class.java, game.id,
        ))
        val board = state(game.host, game.id).get("board")
        assertEquals(9, board.size())
        assertEquals(latest, board.get(0).get("matchQuizId").asLong())
        assertTrue(board.get(0).get("myResultType").isNull)
        assertFalse(board.any { it.get("matchQuizId").asLong() == original })
    }

    @Test
    fun `waiting and finished games report their appropriate remaining time`() {
        seedQuizzes()
        val game = fullMatch()
        val waiting = state(game.host, game.id)
        assertEquals("WAITING", waiting.get("status").asString())
        assertEquals(180000L, waiting.get("remainingMillis").asLong())
        assertEquals(0, waiting.get("board").size())
        assertEquals(200, post(game.host, "/api/matches/${game.id}/start").statusCode())
        clock.set(initialTime.plusSeconds(181))
        assertEquals(0L, state(game.host, game.id).get("remainingMillis").asLong())
        jdbc.update("UPDATE matches SET status = 'FINISHED', ended_at = ? WHERE id = ?", LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC), game.id)
        val finished = state(game.host, game.id)
        assertEquals("FINISHED", finished.get("status").asString())
        assertEquals(0L, finished.get("remainingMillis").asLong())
        assertFalse(finished.toString().contains("세종대왕"))
    }

    private fun state(guest: Guest, matchId: Long): JsonNode {
        val response = get(guest, "/api/matches/$matchId/state")
        assertEquals(200, response.statusCode())
        return json(response)
    }

    private fun recordResult(guest: Guest, matchId: Long, matchQuizId: Long, type: QuizResultType, seconds: Long) {
        jdbc.update(
            "INSERT INTO quiz_results (match_quiz_id, match_participant_id, wrong_count, result_type, earned_score, started_at) VALUES (?, ?, ?, ?, 0, ?)",
            matchQuizId, participantId(matchId, guest.id), if (type == QuizResultType.WRONG_LIMIT) 3 else 0,
            type.name, LocalDateTime.ofInstant(initialTime.plusSeconds(seconds), ZoneOffset.UTC),
        )
    }
}
