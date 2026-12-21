package com.quizstriker.match

import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.service.MatchStartService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

class MatchStartApiPersistenceTest @Autowired constructor(
    private val starting: MatchStartService,
    private val matches: MatchRepository,
    private val transactionManager: PlatformTransactionManager,
) : GameplayApiTestSupport() {
    @Test
    fun `a full match starts with a complete board for every quiz count`() {
        seedQuizzes(QuizCount.EIGHTY_ONE_81)
        for (count in QuizCount.entries) {
            val game = fullMatch(2, count.count)
            val response = post(game.host, "/api/matches/${game.id}/start")
            assertEquals(200, response.statusCode())
            val body = json(response)
            assertEquals(game.id, body.get("id").asLong())
            assertEquals("RUNNING", body.get("status").asString())
            assertEquals(initialTime, Instant.parse(body.get("startedAt").asString()))
            assertEquals(initialTime.plusSeconds(180), Instant.parse(body.get("endsAt").asString()))
            assertEquals(count.count, boardCount(game.id))
            val distribution = jdbc.query(
                "SELECT q.difficulty, COUNT(*) FROM match_quizzes mq JOIN quizzes q ON q.id = mq.quiz_id WHERE mq.match_id = ? GROUP BY q.difficulty",
                { row, _ -> row.getString(1) to row.getInt(2) }, game.id,
            ).toMap()
            assertEquals(count.difficultyCounts.mapKeys { it.key.name }, distribution)
            assertEquals((1..count.count).toList(), jdbc.queryForList(
                "SELECT board_position FROM match_quizzes WHERE match_id = ? ORDER BY board_position", Int::class.javaObjectType, game.id,
            ))
            assertEquals("RUNNING", matchStatus(game.id))
            assertEquals(LocalDateTime.ofInstant(initialTime, ZoneOffset.UTC), startedAt(game.id))
        }
    }

    @Test
    fun `only the host of a full waiting match can start it`() {
        seedQuizzes()
        val host = register()
        val guest = register()
        val id = createMatch(host)
        assertEquals(409, post(host, "/api/matches/$id/start").statusCode())
        assertEquals(200, post(guest, "/api/matches/$id/join").statusCode())
        assertEquals(403, post(guest, "/api/matches/$id/start").statusCode())
        assertEquals(403, post(register(), "/api/matches/$id/start").statusCode())
        assertEquals("WAITING", matchStatus(id))
        assertEquals(0, boardCount(id))
        assertEquals(200, post(host, "/api/matches/$id/start").statusCode())
        assertEquals(409, post(host, "/api/matches/$id/start").statusCode())
    }

    @Test
    fun `start requires a registered session and an existing match`() {
        val game = fullMatch()
        assertEquals(401, send(browser(), postRequest("/api/matches/${game.id}/start")).statusCode())
        assertEquals(404, post(game.host, "/api/matches/-1/start").statusCode())
        assertEquals("WAITING", matchStatus(game.id))
    }

    @Test
    fun `a shortage leaves an otherwise eligible game waiting without a board`() {
        seedQuizzes()
        val game = fullMatch(2, 25)
        val response = post(game.host, "/api/matches/${game.id}/start")
        assertEquals(409, response.statusCode())
        assertEquals(true, json(response).get("detail").asString().contains("Not enough"))
        assertEquals("WAITING", matchStatus(game.id))
        assertNull(startedAt(game.id))
        assertEquals(0, boardCount(game.id))
    }

    @Test
    fun `concurrent start requests create only one board`() {
        seedQuizzes()
        val game = fullMatch()
        val request = postRequest("/api/matches/${game.id}/start")
        val first = game.host.browser.sendAsync(request, java.net.http.HttpResponse.BodyHandlers.ofString())
        val second = game.host.browser.sendAsync(request, java.net.http.HttpResponse.BodyHandlers.ofString())
        assertEquals(listOf(200, 409), listOf(first, second).map { it.get(20, TimeUnit.SECONDS).statusCode() }.sorted())
        assertEquals(9, boardCount(game.id))
    }

    @Test
    fun `concurrent start and departure either start a full match or leave it waiting`() {
        seedQuizzes()
        val game = fullMatch()
        val starting = game.host.browser.sendAsync(postRequest("/api/matches/${game.id}/start"), java.net.http.HttpResponse.BodyHandlers.ofString())
        val leaving = game.guests.single().browser.sendAsync(postRequest("/api/matches/${game.id}/leave"), java.net.http.HttpResponse.BodyHandlers.ofString())
        val startStatus = starting.get(20, TimeUnit.SECONDS).statusCode()
        val leaveStatus = leaving.get(20, TimeUnit.SECONDS).statusCode()
        if (startStatus == 200) {
            assertEquals(409, leaveStatus)
            assertEquals("RUNNING", matchStatus(game.id))
            assertEquals(9, boardCount(game.id))
        } else {
            assertEquals(409, startStatus)
            assertEquals(204, leaveStatus)
            assertEquals("WAITING", matchStatus(game.id))
            assertEquals(0, boardCount(game.id))
        }
    }

    @Test
    fun `a rolled back start removes the board and restores waiting status`() {
        seedQuizzes()
        val game = fullMatch()
        assertThrows<DataIntegrityViolationException> {
            TransactionTemplate(transactionManager).executeWithoutResult {
                starting.start(game.host.id, game.id)
                matches.flush()
                assertEquals("RUNNING", matchStatus(game.id))
                assertEquals(9, boardCount(game.id))
                throw DataIntegrityViolationException("Injected start failure")
            }
        }
        assertEquals("WAITING", matchStatus(game.id))
        assertNull(startedAt(game.id))
        assertEquals(0, boardCount(game.id))
    }

    private fun startedAt(matchId: Long): LocalDateTime? =
        jdbc.queryForObject("SELECT started_at FROM matches WHERE id = ?", LocalDateTime::class.java, matchId)
}
