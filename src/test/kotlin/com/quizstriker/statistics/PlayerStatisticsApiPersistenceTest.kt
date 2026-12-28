package com.quizstriker.statistics

import com.quizstriker.match.GameplayApiTestSupport
import com.quizstriker.match.domain.QuizResultType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import java.time.LocalDateTime
import java.time.ZoneOffset

class PlayerStatisticsApiPersistenceTest : GameplayApiTestSupport() {
    @Test
    fun `시작한 매치만 세고 퇴장과 재접속으로 참여를 중복 집계하지 않는다`() {
        seedQuizzes()
        val game = fullMatch()
        val left = game.guests.single()
        assertEquals(0L, statistics(left).get("totalMatches").asLong())
        assertEquals(204, post(left, "/api/matches/${game.id}/leave").statusCode())
        val joined = register()
        assertEquals(200, post(joined, "/api/matches/${game.id}/join").statusCode())
        assertEquals(200, post(game.host, "/api/matches/${game.id}/start").statusCode())

        assertEquals(0L, statistics(left).get("totalMatches").asLong())
        assertEquals(1L, statistics(joined).get("totalMatches").asLong())
        joined.browser.close()
        val reconnected = reconnect(joined)
        assertEquals(1L, statistics(reconnected).get("totalMatches").asLong())

        jdbc.update("UPDATE matches SET status = 'FINISHED', ended_at = ? WHERE id = ?",
            LocalDateTime.ofInstant(initialTime.plusSeconds(180), ZoneOffset.UTC), game.id)
        assertEquals(1L, statistics(reconnected).get("totalMatches").asLong())
    }

    @Test
    fun `인증된 본인의 최종 결과만 난이도별로 집계한다`() {
        val game = startGame()
        val guest = game.guests.single()
        val hardQuizzes = jdbc.queryForList(
            "SELECT mq.id FROM match_quizzes mq JOIN quizzes q ON mq.quiz_id = q.id WHERE mq.match_id = ? AND q.difficulty = 'HARD' ORDER BY mq.id",
            Long::class.javaObjectType,
            game.id,
        ).map { requireNotNull(it) }
        val (first, second, third) = hardQuizzes
        recordResult(game, game.host, first, QuizResultType.BEST)
        recordResult(game, game.host, second, QuizResultType.TIMEOUT)
        recordResult(game, game.host, third, QuizResultType.GIVE_UP)
        recordResult(game, guest, first, QuizResultType.GOOD)
        recordResult(game, guest, second, QuizResultType.SOLVING)

        val hostStats = statistics(game.host)
        assertEquals(4, hostStats.get("difficulties").size())
        val hostHard = difficulty(hostStats, "HARD")
        assertEquals(3, hostHard.get("completedCount").asInt())
        assertEquals(33.3, hostHard.get("successRate").asDouble())
        assertEquals(66.7, hostHard.get("failureRate").asDouble())

        val response = get(guest, "/api/players/me/statistics?playerId=${game.host.id}")
        assertEquals(200, response.statusCode())
        val guestHard = difficulty(json(response), "HARD")
        assertEquals(1, guestHard.get("completedCount").asInt())
        assertEquals(100.0, guestHard.get("successRate").asDouble())
        assertEquals(0.0, guestHard.get("failureRate").asDouble())
        val empty = difficulty(hostStats, "HARDEST")
        assertEquals(0, empty.get("completedCount").asInt())
        assertTrue(empty.get("successRate").isNull)
        assertTrue(empty.get("failureRate").isNull)
        assertEquals(401, get(Guest(browser(), -1, ""), "/api/players/me/statistics").statusCode())
    }

    private fun statistics(player: Guest): JsonNode {
        val response = get(player, "/api/players/me/statistics")
        assertEquals(200, response.statusCode(), response.body())
        return json(response)
    }

    private fun difficulty(stats: JsonNode, name: String): JsonNode =
        stats.get("difficulties").single { it.get("difficulty").asString() == name }

    private fun recordResult(game: Game, player: Guest, quiz: Long, type: QuizResultType) {
        jdbc.update(
            "INSERT INTO quiz_results (match_quiz_id, match_participant_id, wrong_count, result_type, earned_score, started_at) VALUES (?, ?, 0, ?, 0, ?)",
            quiz, participantId(game.id, player.id), type.name, LocalDateTime.ofInstant(initialTime, ZoneOffset.UTC),
        )
    }
}
