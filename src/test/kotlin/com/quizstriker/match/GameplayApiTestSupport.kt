package com.quizstriker.match

import com.quizstriker.testing.TEST_PASSWORD
import com.quizstriker.testing.sendWithCsrf
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import com.quizstriker.quiz.repository.QuizRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=\${QUIZSTRIKER_TEST_JDBC_URL:jdbc:h2:mem:quizstriker_gameplay_api}",
        "spring.datasource.username=\${QUIZSTRIKER_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=\${QUIZSTRIKER_TEST_DB_PASSWORD:}",
        "spring.datasource.driver-class-name=",
        "spring.jpa.hibernate.ddl-auto=update",
        "server.address=127.0.0.1",
        "quizstriker.timeout.scheduling-enabled=false",
        "quizstriker.finish.events-enabled=false",
        "quizstriker.replacement.events-enabled=false",
    ],
)
@Import(GameplayTestClockConfig::class)
abstract class GameplayApiTestSupport {
    @Autowired
    protected lateinit var jdbc: JdbcTemplate

    @Autowired
    protected lateinit var clock: GameplayTestClock

    @Autowired
    private lateinit var quizzes: QuizRepository

    @LocalServerPort
    private var port: Int = 0
    private val mapper = JsonMapper.builder().build()
    private val prefix = "play-${UUID.randomUUID().toString().take(12)}-"
    private val browsers = mutableListOf<HttpClient>()
    private var playerSequence = 0
    private var quizSequence = 0
    protected val initialTime: Instant = Instant.parse("2026-12-20T12:00:00Z")

    @BeforeEach
    fun resetClock() {
        clock.set(initialTime)
    }

    @AfterEach
    fun deleteFixtures() {
        browsers.forEach(HttpClient::close)
        val matchIds = jdbc.queryForList(
            "SELECT m.id FROM matches m JOIN players p ON m.host_player_id = p.id WHERE p.nickname LIKE ?",
            Long::class.javaObjectType, "$prefix%",
        )
        matchIds.forEach { matchId ->
            jdbc.update("DELETE FROM quiz_results WHERE match_quiz_id IN (SELECT id FROM match_quizzes WHERE match_id = ?)", matchId)
            jdbc.update("DELETE FROM match_quizzes WHERE match_id = ?", matchId)
            jdbc.update("DELETE FROM match_participants WHERE match_id = ?", matchId)
            jdbc.update("DELETE FROM matches WHERE id = ?", matchId)
        }
        jdbc.update("DELETE FROM quizzes WHERE question LIKE ?", "$prefix%")
        jdbc.update("DELETE FROM players WHERE nickname LIKE ?", "$prefix%")
    }

    protected data class Guest(val browser: HttpClient, val id: Long, val nickname: String)

    protected data class Game(val id: Long, val host: Guest, val guests: List<Guest>)

    protected fun browser(): HttpClient = HttpClient.newBuilder()
        .cookieHandler(CookieManager(null, CookiePolicy.ACCEPT_ALL))
        .connectTimeout(Duration.ofSeconds(5))
        .build()
        .also { browsers.add(it) }

    protected fun register(): Guest {
        val browser = browser()
        val response = send(browser, postRequest("/api/players", mapOf("nickname" to prefix + playerSequence++, "password" to TEST_PASSWORD)))
        assertEquals(201, response.statusCode())
        val identity = json(response)
        return Guest(browser, identity.get("id").asLong(), identity.get("nickname").asString())
    }

    protected fun reconnect(guest: Guest): Guest {
        val browser = browser()
        val credentials = mapOf("nickname" to guest.nickname, "password" to TEST_PASSWORD)
        val response = send(browser, postRequest("/api/players/login", credentials))
        assertEquals(200, response.statusCode())
        assertEquals(guest.id, json(response).get("id").asLong())
        return guest.copy(browser = browser)
    }

    protected fun createMatch(host: Guest, capacity: Int = 2, quizCount: Int = 9): Long {
        val maxPlayers = MaxPlayers.entries.single { it.count == capacity }
        val count = QuizCount.entries.single { it.count == quizCount }
        val response = post(host, "/api/matches", mapOf("maxPlayers" to maxPlayers, "quizCount" to count))
        assertEquals(201, response.statusCode())
        return json(response).get("id").asLong()
    }

    protected fun fullMatch(capacity: Int = 2, quizCount: Int = 9): Game {
        val host = register()
        val matchId = createMatch(host, capacity, quizCount)
        val guests = List(capacity - 1) {
            register().also { assertEquals(200, post(it, "/api/matches/$matchId/join").statusCode()) }
        }
        return Game(matchId, host, guests)
    }

    protected fun seedQuizzes(count: QuizCount = QuizCount.NINE_9, answer: String = "세종대왕") {
        val rows = count.difficultyCounts.flatMap { (difficulty, size) ->
            List(size) { Quiz(prefix + "quiz-" + quizSequence++, answer, difficulty) }
        }
        quizzes.saveAll(rows)
    }

    protected fun seedQuiz(difficulty: QuizDifficulty, answer: String = "세종대왕"): Long =
        requireNotNull(quizzes.save(Quiz(prefix + "quiz-" + quizSequence++, answer, difficulty)).id)

    protected fun startGame(capacity: Int = 2, quizCount: QuizCount = QuizCount.NINE_9, answer: String = "세종대왕"): Game {
        seedQuizzes(quizCount, answer)
        val game = fullMatch(capacity, quizCount.count)
        assertEquals(200, post(game.host, "/api/matches/${game.id}/start").statusCode())
        return game
    }

    protected fun get(guest: Guest, path: String): HttpResponse<String> = send(
        guest.browser,
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path")).timeout(Duration.ofSeconds(15)).GET().build(),
    )

    protected fun selectionRequest(matchId: Long, matchQuizId: Long): HttpRequest =
        postRequest("/api/matches/$matchId/quizzes/$matchQuizId/select")

    protected fun selectQuiz(guest: Guest, matchId: Long, matchQuizId: Long): JsonNode {
        val response = send(guest.browser, selectionRequest(matchId, matchQuizId))
        assertEquals(200, response.statusCode(), response.body())
        return json(response)
    }

    protected fun answerRequest(matchId: Long, resultId: Long, attemptNo: Int, answer: String): HttpRequest =
        postRequest("/api/matches/$matchId/quiz-results/$resultId/answers", mapOf("attemptNo" to attemptNo, "answer" to answer))

    protected fun answer(guest: Guest, matchId: Long, resultId: Long, attemptNo: Int = 1, answer: String = "세종대왕"): HttpResponse<String> =
        send(guest.browser, answerRequest(matchId, resultId, attemptNo, answer))

    protected fun postRequest(path: String, body: Map<String, Any?>? = null): HttpRequest {
        val builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path"))
            .timeout(Duration.ofSeconds(15))
        return if (body == null) {
            builder.POST(HttpRequest.BodyPublishers.noBody()).build()
        } else {
            builder.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build()
        }
    }

    protected fun post(guest: Guest, path: String, body: Map<String, Any?>? = null): HttpResponse<String> =
        send(guest.browser, postRequest(path, body))

    protected fun send(browser: HttpClient, request: HttpRequest): HttpResponse<String> =
        browser.sendWithCsrf(request)

    protected fun json(response: HttpResponse<String>): JsonNode = mapper.readTree(response.body())

    protected fun matchStatus(matchId: Long): String? =
        jdbc.queryForObject("SELECT status FROM matches WHERE id = ?", String::class.java, matchId)

    protected fun boardCount(matchId: Long): Int =
        requireNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM match_quizzes WHERE match_id = ?", Int::class.java, matchId))

    protected fun quizIds(matchId: Long): List<Long> =
        jdbc.queryForList("SELECT id FROM match_quizzes WHERE match_id = ? ORDER BY board_position, id", Long::class.javaObjectType, matchId)
            .map { requireNotNull(it) }

    protected fun participantId(matchId: Long, playerId: Long): Long =
        requireNotNull(jdbc.queryForObject("SELECT id FROM match_participants WHERE match_id = ? AND player_id = ?", Long::class.java, matchId, playerId))

    protected fun resultCount(matchId: Long): Int =
        requireNotNull(jdbc.queryForObject(
            "SELECT COUNT(*) FROM quiz_results r JOIN match_quizzes mq ON mq.id = r.match_quiz_id WHERE mq.match_id = ?",
            Int::class.java, matchId,
        ))
}

@TestConfiguration(proxyBeanMethods = false)
class GameplayTestClockConfig {
    @Bean
    @Primary
    fun gameplayTestClock(): GameplayTestClock = GameplayTestClock()
}

class GameplayTestClock : Clock() {
    @Volatile
    private var current: Instant = Instant.parse("2026-12-20T12:00:00Z")
    private val nextRead = AtomicReference<CountDownLatch?>()

    fun set(value: Instant) {
        current = value
    }

    fun observeNextRead(): CountDownLatch = CountDownLatch(1).also { nextRead.set(it) }

    override fun instant(): Instant {
        val value = current
        nextRead.getAndSet(null)?.countDown()
        return value
    }

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = fixed(instant(), zone)
}
