package com.quizstriker.player

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.TimeUnit

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=\${QUIZSTRIKER_TEST_JDBC_URL:jdbc:h2:mem:quizstriker_player_api}",
        "spring.datasource.username=\${QUIZSTRIKER_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=\${QUIZSTRIKER_TEST_DB_PASSWORD:}",
        "spring.datasource.driver-class-name=",
        "spring.jpa.hibernate.ddl-auto=update",
        "server.address=127.0.0.1",
        "server.servlet.session.cookie.secure=false",
    ],
)
@Import(PlayerApiPersistenceTest.TestClockConfig::class)
class PlayerApiPersistenceTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val clock: MutableClock,
) {
    @LocalServerPort
    private var port: Int = 0
    private val mapper = JsonMapper.builder().build()
    private val prefix = "p${UUID.randomUUID().toString().take(12)}-"
    private val registeredAt = Instant.parse("2026-12-20T12:00:00Z")

    @BeforeEach
    fun resetClock() = clock.set(registeredAt)

    @AfterEach
    fun deletePlayers() {
        jdbc.update("DELETE FROM players WHERE nickname LIKE ?", "$prefix%")
    }

    @Test
    fun `registration trims outer spaces and returns the same identity on lookup`() {
        val browser = browser()
        val nickname = prefix + "Quiz Player"
        val response = register(browser, "  $nickname  ")

        assertEquals(201, response.statusCode())
        assertEquals("/api/players/me", response.headers().firstValue("Location").orElseThrow())
        val cookie = response.headers().allValues("Set-Cookie").joinToString().lowercase()
        assertTrue(cookie.contains("httponly"))
        assertTrue(cookie.contains("samesite=lax"))
        assertTrue(cookie.contains("max-age=86400"))

        val registered = json(response)
        assertTrue(registered.get("id").asLong() > 0)
        assertEquals(nickname, registered.get("nickname").asString())
        val current = current(browser, "?playerId=-1")
        assertEquals(200, current.statusCode())
        assertEquals(registered, json(current))
        assertEquals(1, playerCount(nickname))
    }

    @Test
    fun `invalid or missing nicknames cannot register a player`() {
        val browser = browser()
        val invalidBodies = listOf(
            "{}", "{\"nickname\":null}", "{\"nickname\":\" \"}",
            "{\"nickname\":123}", "{\"nickname\":true}",
            mapper.writeValueAsString(mapOf("nickname" to prefix.padEnd(51, '가'))), "{",
        )
        invalidBodies.forEach { body -> assertEquals(400, send(browser, registrationRequest(body)).statusCode()) }
        assertEquals(401, current(browser).statusCode())
    }

    @Test
    fun `nickname length is checked after trimming`() {
        val nickname = prefix.padEnd(50, '가')
        val response = register(browser(), " $nickname ")

        assertEquals(201, response.statusCode())
        assertEquals(nickname, json(response).get("nickname").asString())
    }

    @Test
    fun `repeat registration keeps the current player and rejects an identity change`() {
        val browser = browser()
        val nickname = prefix + "기존"
        val first = register(browser, nickname)
        assertEquals(201, first.statusCode())

        val repeated = register(browser, " $nickname ")
        assertEquals(200, repeated.statusCode())
        assertEquals(json(first), json(repeated))
        assertEquals(409, register(browser, prefix + "다른 이름").statusCode())
        assertEquals(json(first), json(current(browser)))
        assertEquals(1, playerCount(nickname))
        assertEquals(0, playerCount(prefix + "다른 이름"))
    }

    @Test
    fun `another session cannot take an existing nickname`() {
        val nickname = prefix + "중복"
        assertEquals(201, register(browser(), nickname).statusCode())
        val otherBrowser = browser()

        assertEquals(409, register(otherBrowser, " $nickname ").statusCode())
        assertEquals(401, current(otherBrowser).statusCode())
        assertEquals(1, playerCount(nickname))
    }

    @Test
    fun `unregistered browser cannot identify itself using a supplied player ID`() {
        val response = current(browser(), "?playerId=1")

        assertEquals(401, response.statusCode())
        assertTrue(response.headers().allValues("Set-Cookie").isEmpty())
    }

    @Test
    fun `guest identity expires exactly 24 hours after registration`() {
        val browser = browser()
        val nickname = prefix + "만료"
        val first = register(browser, nickname)
        assertEquals(201, first.statusCode())

        clock.set(registeredAt.plus(Duration.ofHours(24)).minusSeconds(1))
        assertEquals(200, current(browser).statusCode())
        clock.set(registeredAt.plus(Duration.ofHours(24)))
        assertEquals(401, current(browser).statusCode())
        assertEquals(409, register(browser, nickname).statusCode())

        val replacement = register(browser, prefix + "재등록")
        assertEquals(201, replacement.statusCode())
        assertNotEquals(json(first).get("id").asLong(), json(replacement).get("id").asLong())
        assertEquals(json(replacement), json(current(browser)))
    }

    @Test
    fun `concurrent registration of the same nickname creates only one player`() {
        val nickname = prefix + "동시 요청"
        val body = mapper.writeValueAsString(mapOf("nickname" to nickname))
        val first = browser().sendAsync(registrationRequest(body), HttpResponse.BodyHandlers.ofString())
        val second = browser().sendAsync(registrationRequest(body), HttpResponse.BodyHandlers.ofString())

        val statuses = listOf(first.get(20, TimeUnit.SECONDS).statusCode(), second.get(20, TimeUnit.SECONDS).statusCode())
        assertEquals(listOf(201, 409), statuses.sorted())
        assertEquals(1, playerCount(nickname))
    }

    private fun browser(): HttpClient = HttpClient.newBuilder()
        .cookieHandler(CookieManager(null, CookiePolicy.ACCEPT_ALL))
        .connectTimeout(Duration.ofSeconds(5))
        .build()

    private fun register(browser: HttpClient, nickname: String) =
        send(browser, registrationRequest(mapper.writeValueAsString(mapOf("nickname" to nickname))))

    private fun registrationRequest(body: String): HttpRequest = HttpRequest.newBuilder(uri("/api/players"))
        .timeout(Duration.ofSeconds(15))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    private fun current(browser: HttpClient, query: String = ""): HttpResponse<String> =
        send(browser, HttpRequest.newBuilder(uri("/api/players/me$query")).timeout(Duration.ofSeconds(15)).GET().build())

    private fun send(browser: HttpClient, request: HttpRequest): HttpResponse<String> =
        browser.send(request, HttpResponse.BodyHandlers.ofString())

    private fun uri(path: String) = URI.create("http://127.0.0.1:$port$path")

    private fun json(response: HttpResponse<String>): JsonNode = mapper.readTree(response.body())

    private fun playerCount(nickname: String): Int? =
        jdbc.queryForObject("SELECT COUNT(*) FROM players WHERE nickname = ?", Int::class.java, nickname)

    @TestConfiguration(proxyBeanMethods = false)
    class TestClockConfig {
        @Bean
        @Primary
        fun testClock(): MutableClock = MutableClock()
    }

    class MutableClock : Clock() {
        @Volatile
        private var time: Instant = Instant.EPOCH

        fun set(instant: Instant) {
            time = instant
        }

        override fun instant(): Instant = time
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = fixed(instant(), zone)
    }
}
