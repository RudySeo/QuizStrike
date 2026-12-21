package com.quizstriker.match

import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.CreateMatchRequest
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.service.MatchService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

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
class MatchLeaveApiPersistenceTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val matchService: MatchService,
    transactionManager: PlatformTransactionManager,
) {
    @LocalServerPort
    private var port: Int = 0
    private val mapper = JsonMapper.builder().build()
    private val transactions = TransactionTemplate(transactionManager)
    private val prefix = "leave-${UUID.randomUUID().toString().take(12)}-"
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
    fun `a guest can leave a full waiting match and join it again`() {
        val host = register("host")
        val guest = register("guest")
        val matchId = create(host)
        join(guest, matchId)

        assertEquals(204, leave(guest, matchId).statusCode())
        assertEquals(1, participantCount(matchId))
        assertEquals(host.id, hostId(matchId))
        assertEquals(1, listedMatch(matchId).get("participantCount").asInt())
        assertEquals(409, leave(guest, matchId).statusCode())

        join(guest, matchId)
        assertEquals(2, participantCount(matchId))
        assertEquals("WAITING", status(matchId))
    }

    @Test
    fun `host succession follows earliest entry time and then participant id`() {
        val host = register("host")
        val late = register("late")
        val first = register("first")
        val second = register("second")
        val matchId = create(host, 4)
        listOf(late, first, second).forEach { join(it, matchId) }
        jdbc.update("UPDATE match_participants SET created_at = ? WHERE match_id = ? AND player_id = ?", startedAt.plusMinutes(1), matchId, late.id)
        for (guest in listOf(first, second)) {
            jdbc.update("UPDATE match_participants SET created_at = ? WHERE match_id = ? AND player_id = ?", startedAt, matchId, guest.id)
        }

        assertEquals(204, leave(host, matchId).statusCode())
        assertEquals(first.id, hostId(matchId))
        assertEquals(3, participantCount(matchId))
        assertEquals(first.id, listedMatch(matchId, 4).get("hostPlayerId").asLong())
        assertEquals(204, leave(first, matchId).statusCode())
        assertEquals(second.id, hostId(matchId))
        assertEquals(2, participantCount(matchId))
    }

    @Test
    fun `the last host leaving deletes the waiting match and frees the player for another match`() {
        val host = register("host")
        val matchId = create(host)

        assertEquals(204, leave(host, matchId).statusCode())
        assertEquals(0, participantCount(matchId))
        assertEquals(0, matchCount(matchId))
        assertFalse(listedMatches().any { it.get("id").asLong() == matchId })
        assertEquals(404, leave(host, matchId).statusCode())
        assertEquals(404, send(host.browser, joinRequest(matchId)).statusCode())
        create(host)
    }

    @Test
    fun `only a registered member of an existing waiting match can leave`() {
        val host = register("host")
        val guest = register("guest")
        val stranger = register("stranger")
        val matchId = create(host)
        join(guest, matchId)
        assertEquals(401, send(browser(), leaveRequest(matchId)).statusCode())
        assertEquals(404, leave(stranger, -1).statusCode())
        assertEquals(409, leave(stranger, matchId).statusCode())
        jdbc.update("UPDATE matches SET status = 'RUNNING', started_at = ? WHERE id = ?", startedAt, matchId)
        assertEquals(409, leave(guest, matchId).statusCode())
        assertEquals(409, leave(host, matchId).statusCode())
        jdbc.update("UPDATE matches SET status = 'FINISHED', ended_at = ? WHERE id = ?", startedAt.plusMinutes(3), matchId)
        assertEquals(409, leave(guest, matchId).statusCode())
        assertEquals(2, participantCount(matchId))
        assertEquals(host.id, hostId(matchId))
    }

    @Test
    fun `host and successor can leave concurrently without a foreign key deadlock`() {
        val host = register("host")
        val successor = register("successor")
        val matchId = create(host)
        join(successor, matchId)

        val pending = requireNotNull(transactions.execute {
            requireNotNull(matches.findByIdForUpdate(matchId))
            val competing = successor.browser.sendAsync(leaveRequest(matchId), HttpResponse.BodyHandlers.ofString())
            assertThrows<TimeoutException> { competing.get(350, TimeUnit.MILLISECONDS) }
            matchService.leave(host.id, matchId)
            competing
        })

        assertEquals(204, pending.get(20, TimeUnit.SECONDS).statusCode())
        assertEquals(0, matchCount(matchId))
        assertEquals(0, participantCount(matchId))
    }

    @Test
    fun `a successor rejoining during host transfer waits before locking its player`() {
        val host = register("host")
        val successor = register("successor")
        val matchId = create(host)
        join(successor, matchId)

        val pending = requireNotNull(transactions.execute {
            requireNotNull(matches.findByIdForUpdate(matchId))
            val competing = successor.browser.sendAsync(joinRequest(matchId), HttpResponse.BodyHandlers.ofString())
            assertThrows<TimeoutException> { competing.get(350, TimeUnit.MILLISECONDS) }
            matchService.leave(host.id, matchId)
            competing
        })

        val response = pending.get(20, TimeUnit.SECONDS)
        assertEquals(200, response.statusCode())
        assertEquals(successor.id, json(response).get("hostPlayerId").asLong())
        assertEquals(1, json(response).get("participantCount").asInt())
        assertEquals(1, participantCount(matchId))
    }

    @Test
    fun `concurrent final host departure and joining cannot leave an orphan room`() {
        val host = register("host")
        val guest = register("guest")
        val matchId = create(host)
        val leaving = host.browser.sendAsync(leaveRequest(matchId), HttpResponse.BodyHandlers.ofString())
        val joining = guest.browser.sendAsync(joinRequest(matchId), HttpResponse.BodyHandlers.ofString())

        assertEquals(204, leaving.get(20, TimeUnit.SECONDS).statusCode())
        val joinStatus = joining.get(20, TimeUnit.SECONDS).statusCode()
        if (joinStatus == 200) {
            assertEquals(1, matchCount(matchId))
            assertEquals(1, participantCount(matchId))
            assertEquals(guest.id, hostId(matchId))
        } else {
            assertEquals(404, joinStatus)
            assertEquals(0, matchCount(matchId))
            assertEquals(0, participantCount(matchId))
        }
        assertEquals(0, playerParticipationCount(host.id))
    }

    @Test
    fun `concurrent joining and leaving a full waiting match preserves its capacity`() {
        val host = register("host")
        val departing = register("departing")
        val joining = register("joining")
        val matchId = create(host)
        join(departing, matchId)
        val leave = departing.browser.sendAsync(leaveRequest(matchId), HttpResponse.BodyHandlers.ofString())
        val join = joining.browser.sendAsync(joinRequest(matchId), HttpResponse.BodyHandlers.ofString())

        assertEquals(204, leave.get(20, TimeUnit.SECONDS).statusCode())
        val joinStatus = join.get(20, TimeUnit.SECONDS).statusCode()
        if (joinStatus == 200) {
            assertEquals(2, participantCount(matchId))
            assertEquals(1, playerParticipationCount(joining.id))
        } else {
            assertEquals(409, joinStatus)
            assertEquals(1, participantCount(matchId))
            assertEquals(0, playerParticipationCount(joining.id))
        }
        assertEquals(0, playerParticipationCount(departing.id))
        assertEquals(host.id, hostId(matchId))
    }

    @Test
    fun `a leave waiting for game start observes the running status`() {
        val host = register("host")
        val guest = register("guest")
        val matchId = create(host)
        join(guest, matchId)

        val pending = requireNotNull(transactions.execute {
            val match = requireNotNull(matches.findByIdForUpdate(matchId))
            assertEquals(match.maxPlayers.count.toLong(), participants.countByMatch_Id(matchId))
            match.start(startedAt)
            val leaving = guest.browser.sendAsync(leaveRequest(matchId), HttpResponse.BodyHandlers.ofString())
            assertThrows<TimeoutException> { leaving.get(350, TimeUnit.MILLISECONDS) }
            leaving
        })

        assertEquals(409, pending.get(20, TimeUnit.SECONDS).statusCode())
        assertEquals("RUNNING", status(matchId))
        assertEquals(2, participantCount(matchId))
    }

    @Test
    fun `a game start waiting for departure observes the vacant seat`() {
        val host = register("host")
        val guest = register("guest")
        val matchId = create(host)
        join(guest, matchId)

        Executors.newSingleThreadExecutor().use { executor ->
            val pending = requireNotNull(transactions.execute {
                matchService.leave(guest.id, matchId)
                val starting = executor.submit<Boolean> {
                    requireNotNull(transactions.execute {
                        val match = requireNotNull(matches.findByIdForUpdate(matchId))
                        if (participants.countByMatch_Id(matchId) != match.maxPlayers.count.toLong()) {
                            false
                        } else {
                            match.start(startedAt)
                            true
                        }
                    })
                }
                assertThrows<TimeoutException> { starting.get(350, TimeUnit.MILLISECONDS) }
                starting
            })

            assertFalse(pending.get(20, TimeUnit.SECONDS))
        }
        assertEquals("WAITING", status(matchId))
        assertEquals(1, participantCount(matchId))
    }

    @Test
    fun `host transfer and participation removal roll back together`() {
        val host = register("host")
        val guest = register("guest")
        val matchId = create(host)
        join(guest, matchId)

        assertThrows<DataIntegrityViolationException> {
            transactions.executeWithoutResult {
                matchService.leave(host.id, matchId)
                matches.flush()
                assertEquals(guest.id, hostId(matchId))
                assertEquals(1, participantCount(matchId))
                throw DataIntegrityViolationException("Injected failure after host transfer")
            }
        }

        assertEquals(host.id, hostId(matchId))
        assertEquals(2, participantCount(matchId))
        assertEquals(1, playerParticipationCount(host.id))
    }

    @Test
    fun `last player removal and match deletion roll back together`() {
        val host = register("host")
        val matchId = create(host)

        assertThrows<DataIntegrityViolationException> {
            transactions.executeWithoutResult {
                matchService.leave(host.id, matchId)
                matches.flush()
                assertEquals(0, matchCount(matchId))
                assertEquals(0, participantCount(matchId))
                throw DataIntegrityViolationException("Injected failure after match deletion")
            }
        }

        assertEquals(host.id, hostId(matchId))
        assertEquals(1, participantCount(matchId))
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

    private fun create(guest: Guest, capacity: Int = 2): Long {
        val settings = CreateMatchRequest(MaxPlayers.entries.single { it.count == capacity }, QuizCount.NINE_9)
        val request = post("/api/matches", mapper.writeValueAsString(settings))
        val response = send(guest.browser, request)
        assertEquals(201, response.statusCode())
        return json(response).get("id").asLong()
    }

    private fun join(guest: Guest, matchId: Long) {
        assertEquals(200, send(guest.browser, joinRequest(matchId)).statusCode())
    }

    private fun leave(guest: Guest, matchId: Long): HttpResponse<String> = send(guest.browser, leaveRequest(matchId))

    private fun joinRequest(matchId: Long): HttpRequest = actionRequest(matchId, "join")

    private fun leaveRequest(matchId: Long): HttpRequest = actionRequest(matchId, "leave")

    private fun actionRequest(matchId: Long, action: String): HttpRequest =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/matches/$matchId/$action"))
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

    private fun listedMatches(capacity: Int = 2): JsonNode {
        val maxPlayers = MaxPlayers.entries.single { it.count == capacity }
        val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/matches?maxPlayers=$maxPlayers&quizCount=${QuizCount.NINE_9}"))
            .timeout(Duration.ofSeconds(15))
            .GET()
            .build()
        val response = send(browser(), request)
        assertEquals(200, response.statusCode())
        return json(response)
    }

    private fun listedMatch(matchId: Long, capacity: Int = 2): JsonNode =
        listedMatches(capacity).single { it.get("id").asLong() == matchId }

    private fun participantCount(matchId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE match_id = ?", Int::class.java, matchId))

    private fun playerParticipationCount(playerId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE player_id = ?", Int::class.java, playerId))

    private fun matchCount(matchId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Int::class.java, matchId))

    private fun hostId(matchId: Long): Long =
        requireNotNull(jdbc.queryForObject("SELECT host_player_id FROM matches WHERE id = ?", Long::class.java, matchId))

    private fun status(matchId: Long): String? =
        jdbc.queryForObject("SELECT status FROM matches WHERE id = ?", String::class.java, matchId)
}
