package com.quizstriker.statistics

import com.quizstriker.match.GameplayApiTestSupport
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.quiz.domain.QuizDifficulty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import java.time.LocalDateTime
import java.time.ZoneOffset

class QuizStatisticsApiPersistenceTest : GameplayApiTestSupport() {
    @Test
    fun `출제 횟수를 중복 집계하지 않고 최종 결과만으로 비율을 계산한다`() {
        val game = startGame(capacity = 4)
        val matchQuiz = quizIds(game.id).first()
        val original = requireNotNull(jdbc.queryForObject(
            "SELECT quiz_id FROM match_quizzes WHERE id = ?", Long::class.javaObjectType, matchQuiz,
        ))
        val players = listOf(game.host) + game.guests
        val types = listOf(QuizResultType.BEST, QuizResultType.WRONG_LIMIT, QuizResultType.TIMEOUT, QuizResultType.SOLVING)
        players.zip(types).forEach { (player, type) -> recordResult(game, player, matchQuiz, type) }

        val analyst = register()
        val first = statistics(analyst, original)
        assertEquals(1, first.get("issuedCount").asInt())
        assertResultCounts(first, listOf(1, 0, 1, 1, 0))
        assertEquals(33.3, first.get("successRate").asDouble())
        assertEquals(66.7, first.get("failureRate").asDouble())
        assertFalse(first.has("answer"))
        assertFalse(first.has("question"))

        val other = fullMatch()
        jdbc.update(
            "INSERT INTO match_quizzes (match_id, quiz_id, board_position, status) VALUES (?, ?, 1, 'SOLVED')",
            other.id, original,
        )
        val secondIssuance = quizIds(other.id).single()
        recordResult(other, other.host, secondIssuance, QuizResultType.GOOD)
        recordResult(other, other.guests.single(), secondIssuance, QuizResultType.GIVE_UP)
        val totals = statistics(analyst, original)
        assertEquals(2, totals.get("issuedCount").asInt())
        assertResultCounts(totals, listOf(1, 1, 1, 1, 1))
        assertEquals(40.0, totals.get("successRate").asDouble())
        assertEquals(60.0, totals.get("failureRate").asDouble())
    }

    @Test
    fun `로그인이 필요하고 최종 풀이가 없는 퀴즈도 목록에 포함한다`() {
        val unused = seedQuiz(QuizDifficulty.EASY)
        assertEquals(401, get(Guest(browser(), -1, ""), "/api/quizzes/statistics").statusCode())
        val row = statistics(register(), unused)
        assertEquals(0, row.get("issuedCount").asInt())
        assertResultCounts(row, listOf(0, 0, 0, 0, 0))
        assertTrue(row.get("successRate").isNull)
        assertTrue(row.get("failureRate").isNull)
    }

    private fun statistics(player: Guest, quizId: Long): JsonNode {
        val response = get(player, "/api/quizzes/statistics")
        assertEquals(200, response.statusCode(), response.body())
        return json(response).single { it.get("quizId").asLong() == quizId }
    }

    private fun assertResultCounts(row: JsonNode, expected: List<Int>) {
        val fields = listOf("bestCount", "goodCount", "wrongLimitCount", "timeoutCount", "giveUpCount")
        assertEquals(expected, fields.map { row.get(it).asInt() })
    }

    private fun recordResult(game: Game, player: Guest, matchQuiz: Long, type: QuizResultType) {
        jdbc.update(
            "INSERT INTO quiz_results (match_quiz_id, match_participant_id, wrong_count, result_type, earned_score, started_at) VALUES (?, ?, ?, ?, 0, ?)",
            matchQuiz, participantId(game.id, player.id), if (type == QuizResultType.WRONG_LIMIT) 3 else 0,
            type.name, LocalDateTime.ofInstant(initialTime, ZoneOffset.UTC),
        )
    }
}
