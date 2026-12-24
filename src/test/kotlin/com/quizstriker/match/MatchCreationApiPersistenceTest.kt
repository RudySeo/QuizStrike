package com.quizstriker.match

import com.quizstriker.testing.TEST_PASSWORD
import com.quizstriker.testing.sendWithCsrf
import com.quizstriker.testing.sendWithCsrfAsync
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.CreateMatchRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=\${QUIZSTRIKER_TEST_JDBC_URL:jdbc:h2:mem:quizstriker_match_api}",
        "spring.datasource.username=\${QUIZSTRIKER_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=\${QUIZSTRIKER_TEST_DB_PASSWORD:}",
        "spring.datasource.driver-class-name=",
        "spring.jpa.hibernate.ddl-auto=update",
        "server.address=127.0.0.1",
    ],
)
class MatchCreationApiPersistenceTest @Autowired constructor(private val jdbc: JdbcTemplate) {
    @LocalServerPort
    private var port: Int = 0
    private val mapper = JsonMapper.builder().build()
    private val prefix = "m${UUID.randomUUID().toString().take(12)}-"
    private val startedAt = LocalDateTime.of(2026, 12, 20, 12, 0)

    @AfterEach
    fun deleteFixtures() {
        val matchIds = jdbc.queryForList(
            "SELECT m.id FROM matches m JOIN players p ON m.host_player_id = p.id WHERE p.nickname LIKE ?",
            Long::class.javaObjectType, "$prefix%",
        )
        matchIds.forEach { matchId ->
            jdbc.update("DELETE FROM match_participants WHERE match_id = ?", matchId)
            jdbc.update("DELETE FROM matches WHERE id = ?", matchId)
        }
        jdbc.update("DELETE FROM players WHERE nickname LIKE ?", "$prefix%")
    }

    @Test
    fun `all twelve match configurations create a waiting match with one host participant`() {
        for (maxPlayers in MaxPlayers.entries) {
            for (quizCount in QuizCount.entries) {
                browser().use { browser ->
                    val playerId = register(browser, "$maxPlayers-$quizCount")
                    val response = create(browser, maxPlayers, quizCount)
                    assertEquals(201, response.statusCode())

                    val match = json(response)
                    val matchId = match.get("id").asLong()
                    assertEquals(playerId, match.get("hostPlayerId").asLong())
                    assertEquals(maxPlayers.name, match.get("maxPlayers").asString())
                    assertEquals(quizCount.name, match.get("quizCount").asString())
                    assertEquals("WAITING", match.get("status").asString())
                    assertEquals(1, match.get("participantCount").asInt())
                    assertEquals(playerId, jdbc.queryForObject("SELECT host_player_id FROM matches WHERE id = ?", Long::class.java, matchId))
                    assertEquals(1, participantCountForMatch(matchId))
                    assertEquals(0, jdbc.queryForObject("SELECT score FROM match_participants WHERE match_id = ? AND player_id = ?", Int::class.java, matchId, playerId))
                }
            }
        }
    }

    @Test
    fun `invalid or missing match settings do not create a match`() {
        browser().use { browser ->
            val playerId = register(browser, "invalid")
            val invalidBodies = listOf(
                "{\"maxPlayers\":\"THREE_3\",\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":\"TWO_2\",\"quizCount\":\"TEN_10\"}",
                "{\"maxPlayers\":0,\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":2,\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":\"TWO_2\",\"quizCount\":0}",
                "{\"maxPlayers\":\"TWO_2\",\"quizCount\":9}",
                "{\"maxPlayers\":2.5,\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":\"TWO_2\",\"quizCount\":9.5}",
                "{\"maxPlayers\":2.0,\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":\"2\",\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":\"TWO_2\",\"quizCount\":\"0\"}",
                "{\"maxPlayers\":4294967298,\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":\"TWO_2\",\"quizCount\":4294967305}",
                "{\"maxPlayers\":true,\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":null,\"quizCount\":\"NINE_9\"}",
                "{\"maxPlayers\":\"TWO_2\",\"quizCount\":null}",
                "{\"maxPlayers\":\"TWO_2\"}",
                "{\"quizCount\":\"NINE_9\"}",
            )
            invalidBodies.forEach { body -> assertEquals(400, send(browser, creationRequest(body)).statusCode(), body) }
            assertEquals(0, matchCount(playerId))
        }
    }

    @Test
    fun `creation requires player authentication`() {
        browser().use { browser ->
            assertEquals(401, create(browser, MaxPlayers.TWO_2, QuizCount.NINE_9).statusCode())
        }
    }

    @Test
    fun `a non-host participant cannot create a match while waiting or running`() {
        browser().use { hostBrowser ->
            browser().use { guestBrowser ->
                register(hostBrowser, "host")
                val guestId = register(guestBrowser, "guest")
                val created = create(hostBrowser, MaxPlayers.TWO_2, QuizCount.NINE_9)
                assertEquals(201, created.statusCode())
                val matchId = json(created).get("id").asLong()
                jdbc.update(
                    "INSERT INTO match_participants (match_id, player_id, score, created_at) VALUES (?, ?, ?, ?)",
                    matchId, guestId, 0, startedAt,
                )

                assertEquals(409, create(guestBrowser, MaxPlayers.FOUR_4, QuizCount.TWENTY_FIVE_25).statusCode())
                jdbc.update("UPDATE matches SET status = 'RUNNING', started_at = ? WHERE id = ?", startedAt, matchId)
                assertEquals(409, create(guestBrowser, MaxPlayers.FOUR_4, QuizCount.TWENTY_FIVE_25).statusCode())
                assertEquals(0, matchCount(guestId))
            }
        }
    }

    @Test
    fun `a player can create another match after the previous match finishes`() {
        browser().use { browser ->
            val playerId = register(browser, "finished")
            val first = create(browser, MaxPlayers.TWO_2, QuizCount.NINE_9)
            assertEquals(201, first.statusCode())
            val previousId = json(first).get("id").asLong()
            jdbc.update("UPDATE matches SET status = 'FINISHED', started_at = ?, ended_at = ? WHERE id = ?", startedAt, startedAt.plusMinutes(3), previousId)

            val second = create(browser, MaxPlayers.FOUR_4, QuizCount.TWENTY_FIVE_25)
            assertEquals(201, second.statusCode())
            assertNotEquals(previousId, json(second).get("id").asLong())
            assertEquals(2, matchCount(playerId))
        }
    }

    @Test
    fun `concurrent creation by the same guest creates only one match and participant`() {
        browser().use { browser ->
            val playerId = register(browser, "concurrent")
            val first = browser.sendWithCsrfAsync(creationRequest("{\"maxPlayers\":\"TWO_2\",\"quizCount\":\"NINE_9\"}"))
            val second = browser.sendWithCsrfAsync(creationRequest("{\"maxPlayers\":\"FOUR_4\",\"quizCount\":\"TWENTY_FIVE_25\"}"))

            val statuses = listOf(first.get(20, TimeUnit.SECONDS).statusCode(), second.get(20, TimeUnit.SECONDS).statusCode())
            assertEquals(listOf(201, 409), statuses.sorted())
            assertEquals(1, matchCount(playerId))
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE player_id = ?", Int::class.java, playerId))
        }
    }

    private fun browser(): HttpClient = HttpClient.newBuilder()
        .cookieHandler(CookieManager(null, CookiePolicy.ACCEPT_ALL))
        .connectTimeout(Duration.ofSeconds(5))
        .build()

    private fun register(browser: HttpClient, suffix: String): Long {
        val body = mapper.writeValueAsString(mapOf("nickname" to prefix + suffix, "password" to TEST_PASSWORD))
        val response = send(browser, post("/api/players", body))
        assertEquals(201, response.statusCode())
        return json(response).get("id").asLong()
    }

    private fun create(browser: HttpClient, maxPlayers: MaxPlayers, quizCount: QuizCount): HttpResponse<String> =
        send(browser, creationRequest(mapper.writeValueAsString(CreateMatchRequest(maxPlayers, quizCount))))

    private fun creationRequest(body: String): HttpRequest = post("/api/matches?hostPlayerId=-1", body)

    private fun post(path: String, body: String): HttpRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path"))
        .timeout(Duration.ofSeconds(15))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    private fun send(browser: HttpClient, request: HttpRequest): HttpResponse<String> =
        browser.sendWithCsrf(request)

    private fun json(response: HttpResponse<String>): JsonNode = mapper.readTree(response.body())

    private fun matchCount(playerId: Long): Int? =
        jdbc.queryForObject("SELECT COUNT(*) FROM matches WHERE host_player_id = ?", Int::class.java, playerId)

    private fun participantCountForMatch(matchId: Long): Int? =
        jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE match_id = ?", Int::class.java, matchId)
}
