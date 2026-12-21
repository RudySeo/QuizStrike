package com.quizstriker.match

import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.CreateMatchRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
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
import java.util.concurrent.TimeoutException
import javax.sql.DataSource

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=\${QUIZSTRIKER_TEST_JDBC_URL:jdbc:h2:mem:quizstriker_match_api}",
        "spring.datasource.username=\${QUIZSTRIKER_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=\${QUIZSTRIKER_TEST_DB_PASSWORD:}",
        "spring.datasource.driver-class-name=",
        "spring.jpa.hibernate.ddl-auto=update",
        "server.address=127.0.0.1",
        "server.servlet.session.cookie.secure=false",
    ],
)
class MatchJoinApiPersistenceTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val dataSource: DataSource,
) {
    @LocalServerPort
    private var port: Int = 0
    private val mapper = JsonMapper.builder().build()
    private val prefix = "join-${UUID.randomUUID().toString().take(12)}-"
    private val startedAt = LocalDateTime.of(2026, 12, 20, 12, 0)
    private val browsers = mutableListOf<HttpClient>()

    @AfterEach
    fun deleteFixtures() {
        browsers.forEach(HttpClient::close)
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
    fun `joins a waiting match and repeated joins return the existing participation even when full`() {
        val host = register("host")
        val guest = register("guest")
        val matchId = create(host)

        val response = join(guest, matchId)
        assertEquals(200, response.statusCode())
        val result = json(response)
        assertEquals(matchId, result.get("id").asLong())
        assertEquals(host.id, result.get("hostPlayerId").asLong())
        assertEquals("TWO_2", result.get("maxPlayers").asString())
        assertEquals("NINE_9", result.get("quizCount").asString())
        assertEquals("WAITING", result.get("status").asString())
        assertEquals(2, result.get("participantCount").asInt())
        assertEquals(0, jdbc.queryForObject(
            "SELECT score FROM match_participants WHERE match_id = ? AND player_id = ?",
            Int::class.java, matchId, guest.id,
        ))

        val nonMember = register("full")
        assertEquals(409, join(nonMember, matchId).statusCode())
        for (member in listOf(host, guest)) {
            val repeated = join(member, matchId)
            assertEquals(200, repeated.statusCode())
            assertEquals(result, json(repeated))
        }
        assertEquals(2, participantCount(matchId))
        assertEquals(0, participationCount(nonMember.id))
        assertEquals("WAITING", jdbc.queryForObject("SELECT status FROM matches WHERE id = ?", String::class.java, matchId))
    }

    @Test
    fun `join requires a guest session and an existing match`() {
        val matchId = create(register("host"))
        val unauthenticated = send(browser(), joinRequest(matchId))
        assertEquals(401, unauthenticated.statusCode())
        assertEquals(404, join(register("guest"), -1).statusCode())
        assertEquals(1, participantCount(matchId))
    }

    @Test
    fun `running and finished matches cannot be joined`() {
        val host = register("host")
        val guest = register("guest")
        val matchId = create(host)
        jdbc.update("UPDATE matches SET status = 'RUNNING', started_at = ? WHERE id = ?", startedAt, matchId)
        assertEquals(409, join(guest, matchId).statusCode())
        assertEquals(409, join(host, matchId).statusCode())
        jdbc.update("UPDATE matches SET status = 'FINISHED', ended_at = ? WHERE id = ?", startedAt.plusMinutes(3), matchId)
        assertEquals(409, join(guest, matchId).statusCode())
        assertEquals(1, participantCount(matchId))
        assertEquals(0, participationCount(guest.id))
    }

    @Test
    fun `active participation in another match prevents joining until that match finishes`() {
        val firstMatch = create(register("first"), maxPlayers = 4)
        val secondMatch = create(register("second"))
        val guest = register("guest")
        assertEquals(200, join(guest, firstMatch).statusCode())
        assertEquals(409, join(guest, secondMatch).statusCode())
        jdbc.update("UPDATE matches SET status = 'RUNNING', started_at = ? WHERE id = ?", startedAt, firstMatch)
        assertEquals(409, join(guest, secondMatch).statusCode())
        jdbc.update("UPDATE matches SET status = 'FINISHED', ended_at = ? WHERE id = ?", startedAt.plusMinutes(3), firstMatch)

        assertEquals(200, join(guest, secondMatch).statusCode())
        assertEquals(2, participationCount(guest.id))
        assertEquals(2, participantCount(secondMatch))
    }

    @Test
    fun `a player can rejoin a waiting match after the previous participation is removed`() {
        val matchId = create(register("host"))
        val guest = register("guest")
        assertEquals(200, join(guest, matchId).statusCode())
        jdbc.update("DELETE FROM match_participants WHERE match_id = ? AND player_id = ?", matchId, guest.id)

        assertEquals(200, join(guest, matchId).statusCode())
        assertEquals(1, participationCount(guest.id))
        assertEquals(2, participantCount(matchId))
    }

    @Test
    fun `concurrent joins for the last seat never exceed capacity`() {
        for (capacity in listOf(2, 4, 8)) {
            val matchId = create(register("host-$capacity"), maxPlayers = capacity)
            repeat(capacity - 2) { index ->
                assertEquals(200, join(register("member-$capacity-$index"), matchId).statusCode())
            }
            val contenders = List(3) { register("contender-$capacity-$it") }
            val requests = contenders.map { it.browser.sendAsync(joinRequest(matchId), HttpResponse.BodyHandlers.ofString()) }
            val statuses = requests.map { it.get(20, TimeUnit.SECONDS).statusCode() }

            assertEquals(listOf(200, 409, 409), statuses.sorted(), "Capacity $capacity")
            assertEquals(capacity, participantCount(matchId))
            assertEquals(1, contenders.sumOf { participationCount(it.id) })
        }
    }

    @Test
    fun `concurrent joins by the same player in different rooms create only one participation`() {
        val firstMatch = create(register("first"))
        val secondMatch = create(register("second"))
        val guest = register("guest")
        val first = guest.browser.sendAsync(joinRequest(firstMatch), HttpResponse.BodyHandlers.ofString())
        val second = guest.browser.sendAsync(joinRequest(secondMatch), HttpResponse.BodyHandlers.ofString())

        assertEquals(listOf(200, 409), listOf(first, second).map { it.get(20, TimeUnit.SECONDS).statusCode() }.sorted())
        assertEquals(1, participationCount(guest.id))
        assertEquals(3, participantCount(firstMatch) + participantCount(secondMatch))
    }

    @Test
    fun `concurrent repeated joins by the same player return one participation`() {
        val matchId = create(register("host"))
        val guest = register("guest")
        val first = guest.browser.sendAsync(joinRequest(matchId), HttpResponse.BodyHandlers.ofString())
        val second = guest.browser.sendAsync(joinRequest(matchId), HttpResponse.BodyHandlers.ofString())
        val responses = listOf(first, second).map { it.get(20, TimeUnit.SECONDS) }

        assertEquals(listOf(200, 200), responses.map { it.statusCode() })
        assertEquals(json(responses[0]), json(responses[1]))
        assertEquals(1, participationCount(guest.id))
        assertEquals(2, participantCount(matchId))
    }

    @Test
    fun `concurrent creation and join by the same player allow only one active match`() {
        val matchId = create(register("host"))
        val guest = register("guest")
        val creating = guest.browser.sendAsync(creationRequest(4), HttpResponse.BodyHandlers.ofString())
        val joining = guest.browser.sendAsync(joinRequest(matchId), HttpResponse.BodyHandlers.ofString())
        val creationStatus = creating.get(20, TimeUnit.SECONDS).statusCode()
        val joinStatus = joining.get(20, TimeUnit.SECONDS).statusCode()

        assertEquals(1, participationCount(guest.id))
        if (creationStatus == 201) {
            assertEquals(409, joinStatus)
            assertEquals(1, participantCount(matchId))
        } else {
            assertEquals(409, creationStatus)
            assertEquals(200, joinStatus)
            assertEquals(2, participantCount(matchId))
        }
    }

    @Test
    fun `a join waiting for the match lock observes the participant committed by its holder`() {
        val matchId = create(register("host"))
        val first = register("first")
        val second = register("second")

        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                connection.prepareStatement("SELECT id FROM matches WHERE id = ? FOR UPDATE").use { lock ->
                    lock.setLong(1, matchId)
                    lock.executeQuery().use { result -> assertEquals(true, result.next()) }
                }
                connection.prepareStatement(
                    "INSERT INTO match_participants (match_id, player_id, score, created_at) VALUES (?, ?, 0, ?)",
                ).use { insert ->
                    insert.setLong(1, matchId)
                    insert.setLong(2, first.id)
                    insert.setObject(3, startedAt)
                    assertEquals(1, insert.executeUpdate())
                }
                val waiting = second.browser.sendAsync(joinRequest(matchId), HttpResponse.BodyHandlers.ofString())
                assertThrows<TimeoutException> { waiting.get(350, TimeUnit.MILLISECONDS) }
                connection.commit()
                assertEquals(409, waiting.get(20, TimeUnit.SECONDS).statusCode())
            } finally {
                connection.rollback()
            }
        }
        assertEquals(2, participantCount(matchId))
        assertEquals(0, participationCount(second.id))
    }

    private data class Guest(val browser: HttpClient, val id: Long)

    private fun browser(): HttpClient = HttpClient.newBuilder()
        .cookieHandler(CookieManager(null, CookiePolicy.ACCEPT_ALL))
        .connectTimeout(Duration.ofSeconds(5))
        .build()
        .also { browsers.add(it) }

    private fun register(suffix: String): Guest {
        val browser = browser()
        val request = post("/api/players", mapper.writeValueAsString(mapOf("nickname" to prefix + suffix)))
        val response = send(browser, request)
        assertEquals(201, response.statusCode())
        return Guest(browser, json(response).get("id").asLong())
    }

    private fun create(guest: Guest, maxPlayers: Int = 2): Long {
        val response = send(guest.browser, creationRequest(maxPlayers))
        assertEquals(201, response.statusCode())
        return json(response).get("id").asLong()
    }

    private fun creationRequest(maxPlayers: Int): HttpRequest =
        post("/api/matches", mapper.writeValueAsString(CreateMatchRequest(MaxPlayers.entries.single { it.count == maxPlayers }, QuizCount.NINE_9)))

    private fun join(guest: Guest, matchId: Long): HttpResponse<String> = send(guest.browser, joinRequest(matchId))

    private fun joinRequest(matchId: Long): HttpRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/matches/$matchId/join"))
        .timeout(Duration.ofSeconds(15))
        .POST(HttpRequest.BodyPublishers.noBody())
        .build()

    private fun post(path: String, body: String): HttpRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path"))
        .timeout(Duration.ofSeconds(15))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    private fun send(browser: HttpClient, request: HttpRequest): HttpResponse<String> =
        browser.send(request, HttpResponse.BodyHandlers.ofString())

    private fun json(response: HttpResponse<String>): JsonNode = mapper.readTree(response.body())

    private fun participantCount(matchId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE match_id = ?", Int::class.java, matchId))

    private fun participationCount(playerId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE player_id = ?", Int::class.java, playerId))
}
