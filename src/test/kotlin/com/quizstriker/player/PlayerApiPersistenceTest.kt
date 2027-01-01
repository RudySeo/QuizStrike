package com.quizstriker.player

import com.quizstriker.global.config.SecurityConfig
import com.quizstriker.testing.TEST_PASSWORD
import com.quizstriker.testing.sendWithCsrf
import com.quizstriker.testing.sendWithCsrfAsync
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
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
    ],
)
class PlayerApiPersistenceTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val passwords: PasswordEncoder,
    private val encoder: JwtEncoder,
) {
    @LocalServerPort
    private var port: Int = 0
    private val mapper = JsonMapper.builder().build()
    private val prefix = "p${UUID.randomUUID().toString().take(12)}-"

    @AfterEach
    fun deletePlayers() {
        jdbc.update("DELETE FROM players WHERE nickname LIKE ?", "$prefix%")
    }

    @Test
    fun `registration trims outer spaces hashes the password and logs in immediately`() {
        val browser = browser()
        val nickname = prefix + "Quiz Player"
        val response = register(browser, "  $nickname  ")
        assertEquals(201, response.statusCode())
        assertEquals("/api/players/me", response.headers().firstValue("Location").orElseThrow())

        val cookies = response.headers().allValues("Set-Cookie")
        val accessCookie = cookies.single { it.startsWith("${SecurityConfig.AUTH_COOKIE}=") }.lowercase()
        assertTrue(accessCookie.contains("httponly"))
        assertTrue(accessCookie.contains("samesite=lax"))
        assertTrue(accessCookie.contains("max-age=86400"))
        assertFalse(cookies.any { it.startsWith("JSESSIONID=") })

        val registered = json(response)
        assertTrue(registered.get("id").asLong() > 0)
        assertEquals(nickname, registered.get("nickname").asString())
        assertEquals(setOf("id", "nickname"), registered.propertyNames().toSet())
        val hash = jdbc.queryForObject("SELECT password_hash FROM players WHERE nickname = ?", String::class.java, nickname)
        assertNotEquals(TEST_PASSWORD, hash)
        assertTrue(passwords.matches(TEST_PASSWORD, hash))
        val current = current(browser, "?playerId=-1")
        assertEquals(200, current.statusCode())
        assertEquals(registered, json(current))
    }

    @Test
    fun `logout requires CSRF expires the access cookie and allows signing in again`() {
        browser().use { browser ->
            val nickname = prefix + "logout"
            val registered = json(register(browser, nickname))
            val logout = HttpRequest.newBuilder(uri("/api/players/logout"))
                .timeout(Duration.ofSeconds(15))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build()

            assertEquals(403, browser.send(logout, HttpResponse.BodyHandlers.ofString()).statusCode())
            assertEquals(200, current(browser).statusCode())

            val response = browser.sendWithCsrf(logout)
            assertEquals(204, response.statusCode())
            val cookie = response.headers().allValues("Set-Cookie")
                .single { it.startsWith("${SecurityConfig.AUTH_COOKIE}=") }
                .lowercase()
            assertTrue(cookie.startsWith("${SecurityConfig.AUTH_COOKIE.lowercase()}=;"))
            assertTrue(cookie.contains("path=/"))
            assertTrue(cookie.contains("max-age=0"))
            assertTrue(cookie.contains("httponly"))
            assertTrue(cookie.contains("samesite=lax"))
            assertEquals(401, current(browser).statusCode())
            assertEquals(204, browser.sendWithCsrf(logout).statusCode())

            val signedIn = browser.sendWithCsrf(post("/api/players/login", credentials(nickname)))
            assertEquals(200, signedIn.statusCode())
            assertEquals(registered, json(current(browser)))
        }
    }

    @Test
    fun `invalid or missing credentials cannot register a player`() {
        val browser = browser()
        val invalidBodies = listOf(
            "{}", """{"nickname":null}""", "{",
            credentials(" "), credentials(123), credentials(true), credentials(prefix.padEnd(51, '가')),
            credentials(prefix + "short", "too short"),
            credentials(prefix + "long", "x".repeat(129)),
            mapper.writeValueAsString(mapOf("nickname" to prefix + "missing")),
        )
        invalidBodies.forEach { body ->
            assertEquals(400, browser.sendWithCsrf(post("/api/players", body)).statusCode())
        }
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
    fun `existing nickname is rejected both with and without authentication`() {
        val browser = browser()
        val nickname = prefix + "중복"
        val first = register(browser, nickname)
        assertEquals(201, first.statusCode())
        assertEquals(409, register(browser, " $nickname ").statusCode())

        val otherBrowser = browser()
        assertEquals(409, register(otherBrowser, nickname).statusCode())
        assertEquals(401, current(otherBrowser).statusCode())
        assertEquals(json(first), json(current(browser)))
        assertEquals(1, playerCount(nickname))
    }

    @Test
    fun `anonymous browser cannot identify itself using a supplied player ID`() {
        val response = current(browser(), "?playerId=1")
        assertEquals(401, response.statusCode())
        assertTrue(response.headers().allValues("Set-Cookie").isEmpty())
    }

    @Test
    fun `expired JWT is rejected and login restores the same player ID`() {
        val nickname = prefix + "만료"
        val first = register(browser(), nickname)
        val player = json(first)
        val expiresAt = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val expired = signedToken(player.get("id").asLong(), expiresAt)
        assertEquals(401, currentWithToken(expired).statusCode())

        val browser = browser()
        val login = browser.sendWithCsrf(post("/api/players/login", credentials(nickname)))
        assertEquals(200, login.statusCode())
        assertEquals(player, json(login))
        assertEquals(player, json(current(browser)))
        assertEquals(1, playerCount(nickname))
    }

    @Test
    fun `tampered JWT is rejected`() {
        val playerId = json(register(browser(), prefix + "변조")).get("id").asLong()
        val token = signedToken(playerId, Instant.now().plusSeconds(30))
        assertEquals(200, currentWithToken(token).statusCode())
        val signature = token.lastIndexOf('.') + 1
        val change = if (token[signature] == 'A') 'B' else 'A'
        val tampered = token.replaceRange(signature, signature + 1, change.toString())
        assertEquals(401, currentWithToken(tampered).statusCode())
    }

    @Test
    fun `wrong password and missing account return the same authentication failure`() {
        val nickname = prefix + "로그인"
        assertEquals(201, register(browser(), nickname).statusCode())
        val browser = browser()
        val wrongPassword = browser.sendWithCsrf(post("/api/players/login", credentials(nickname, "incorrect-password")))
        val unknownNickname = browser.sendWithCsrf(post("/api/players/login", credentials(prefix + "unknown")))
        assertEquals(401, wrongPassword.statusCode())
        assertEquals(401, unknownNickname.statusCode())
        assertEquals(json(wrongPassword), json(unknownNickname))
        assertTrue(wrongPassword.headers().allValues("Set-Cookie").isEmpty())
    }

    @Test
    fun `mutating requests require the CSRF header even with a valid JWT cookie`() {
        val browser = browser()
        assertEquals(201, register(browser, prefix + "csrf").statusCode())
        val request = post("/api/matches", """{"maxPlayers":"TWO_2","quizCount":"NINE_9"}""")
        val response = browser.send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(403, response.statusCode())
    }

    @Test
    fun `concurrent registration of the same nickname creates only one player`() {
        val nickname = prefix + "동시 요청"
        val body = credentials(nickname)
        val first = browser().sendWithCsrfAsync(post("/api/players", body))
        val second = browser().sendWithCsrfAsync(post("/api/players", body))
        val statuses = listOf(first.get(20, TimeUnit.SECONDS).statusCode(), second.get(20, TimeUnit.SECONDS).statusCode())
        assertEquals(listOf(201, 409), statuses.sorted())
        assertEquals(1, playerCount(nickname))
    }

    private fun browser(): HttpClient = HttpClient.newBuilder()
        .cookieHandler(CookieManager(null, CookiePolicy.ACCEPT_ALL))
        .connectTimeout(Duration.ofSeconds(5))
        .build()

    private fun credentials(nickname: Any, password: String = TEST_PASSWORD) =
        mapper.writeValueAsString(mapOf("nickname" to nickname, "password" to password))

    private fun register(browser: HttpClient, nickname: String) =
        browser.sendWithCsrf(post("/api/players", credentials(nickname)))

    private fun post(path: String, body: String): HttpRequest = HttpRequest.newBuilder(uri(path))
        .timeout(Duration.ofSeconds(15))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    private fun current(browser: HttpClient, query: String = ""): HttpResponse<String> =
        browser.send(HttpRequest.newBuilder(uri("/api/players/me$query")).GET().build(), HttpResponse.BodyHandlers.ofString())

    private fun currentWithToken(token: String): HttpResponse<String> {
        val request = HttpRequest.newBuilder(uri("/api/players/me"))
            .header("Cookie", "${SecurityConfig.AUTH_COOKIE}=$token")
            .GET()
            .build()
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
    }

    private fun signedToken(playerId: Long, expiresAt: Instant): String {
        val claims = JwtClaimsSet.builder()
            .issuer(SecurityConfig.AUTH_ISSUER)
            .subject(playerId.toString())
            .issuedAt(expiresAt.minus(Duration.ofHours(24)))
            .expiresAt(expiresAt)
            .build()
        val header = JwsHeader.with(MacAlgorithm.HS256).build()
        return encoder.encode(JwtEncoderParameters.from(header, claims)).tokenValue
    }

    private fun uri(path: String) = URI.create("http://127.0.0.1:$port$path")

    private fun json(response: HttpResponse<String>): JsonNode = mapper.readTree(response.body())

    private fun playerCount(nickname: String): Int? =
        jdbc.queryForObject("SELECT COUNT(*) FROM players WHERE nickname = ?", Int::class.java, nickname)
}
