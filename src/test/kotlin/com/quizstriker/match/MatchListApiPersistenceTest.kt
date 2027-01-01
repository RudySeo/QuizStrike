package com.quizstriker.match

import com.quizstriker.testing.testPlayer
import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.MatchResponse
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.player.domain.Player
import com.quizstriker.player.repository.PlayerRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDateTime
import java.util.UUID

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
class MatchListApiPersistenceTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val players: PlayerRepository,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
) {
    @LocalServerPort
    private var port: Int = 0
    private val mapper = JsonMapper.builder().build()
    private val browser = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
    private val prefix = "list-${UUID.randomUUID().toString().take(12)}-"
    private val createdAt = LocalDateTime.of(2026, 12, 20, 12, 0)
    private var playerSequence = 0

    @AfterEach
    fun deleteFixtures() {
        browser.close()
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
    fun `each of the twelve configurations returns only its waiting matches without authentication`() {
        val waiting = MaxPlayers.entries.flatMap { capacity ->
            QuizCount.entries.map { count -> createMatch(capacity, count) }
        }
        waiting.forEach { match ->
            assertList(match.maxPlayers, match.quizCount, listOf(match))
        }
    }

    @Test
    fun `only waiting matches are returned including full rooms with actual participant counts`() {
        val capacity = MaxPlayers.FOUR_4
        val count = QuizCount.TWENTY_FIVE_25
        val partial = createMatch(capacity, count, participantCount = 3)
        val full = createMatch(capacity, count, participantCount = 4)
        createMatch(capacity, count, status = MatchStatus.RUNNING, participantCount = 4)
        createMatch(capacity, count, status = MatchStatus.FINISHED, participantCount = 4)

        assertList(capacity, count, listOf(partial, full))
    }

    @Test
    fun `matches are ordered by creation time and then id`() {
        val capacity = MaxPlayers.TWO_2
        val count = QuizCount.NINE_9
        val latest = createMatch(capacity, count, time = createdAt.plusMinutes(1))
        val first = createMatch(capacity, count)
        val second = createMatch(capacity, count)

        assertList(capacity, count, listOf(first, second, latest))
    }

    @Test
    fun `invalid or missing filters return bad request`() {
        val invalidQueries = listOf(
            "",
            "maxPlayers=TWO_2",
            "quizCount=NINE_9",
            "maxPlayers=&quizCount=NINE_9",
            "maxPlayers=THREE_3&quizCount=NINE_9",
            "maxPlayers=TWO_2&quizCount=TEN_10",
            "maxPlayers=2&quizCount=NINE_9",
            "maxPlayers=2.0&quizCount=NINE_9",
            "maxPlayers=TWO_2&quizCount=9",
            "maxPlayers=TWO_2&quizCount=9.5",
            "maxPlayers=two_2&quizCount=NINE_9",
            "maxPlayers=TWO_2&quizCount=4294967305",
        )
        invalidQueries.forEach { query ->
            assertEquals(400, get(query).statusCode(), query)
        }
    }

    @Test
    fun `an unmatched configuration returns an empty array`() {
        createMatch(MaxPlayers.TWO_2, QuizCount.NINE_9)

        assertList(MaxPlayers.EIGHT_8, QuizCount.EIGHTY_ONE_81, emptyList())
    }

    @Test
    fun `the public waiting list includes all configurations with participant counts in creation order`() {
        val latest = createMatch(MaxPlayers.EIGHT_8, QuizCount.EIGHTY_ONE_81, time = createdAt.plusMinutes(1))
        val first = createMatch(MaxPlayers.TWO_2, QuizCount.NINE_9, participantCount = 2)
        val second = createMatch(MaxPlayers.FOUR_4, QuizCount.TWENTY_FIVE_25)
        createMatch(MaxPlayers.TWO_2, QuizCount.NINE_9, status = MatchStatus.RUNNING, participantCount = 2)
        createMatch(MaxPlayers.EIGHT_8, QuizCount.EIGHTY_ONE_81, status = MatchStatus.FINISHED, participantCount = 8)

        assertResponse(getPath("/api/matches/waiting"), listOf(first, second, latest))
    }

    @Test
    fun `the public waiting list returns an empty array when no match is waiting`() {
        createMatch(MaxPlayers.TWO_2, QuizCount.NINE_9, status = MatchStatus.RUNNING, participantCount = 2)

        assertResponse(getPath("/api/matches/waiting"), emptyList())
    }

    private fun createMatch(
        capacity: MaxPlayers,
        count: QuizCount,
        status: MatchStatus = MatchStatus.WAITING,
        participantCount: Int = 1,
        time: LocalDateTime = createdAt,
    ): MatchResponse {
        val host = createPlayer()
        val match = Match(host, capacity, count)
        if (status != MatchStatus.WAITING) {
            match.start(time.plusSeconds(1))
        }
        if (status == MatchStatus.FINISHED) {
            match.finish(time.plusMinutes(3))
        }
        val saved = matches.save(match)
        val matchId = requireNotNull(saved.id)
        jdbc.update("UPDATE matches SET created_at = ? WHERE id = ?", time, matchId)
        participants.save(MatchParticipant(saved, host))
        repeat(participantCount - 1) {
            participants.save(MatchParticipant(saved, createPlayer()))
        }

        return MatchResponse(matchId, requireNotNull(host.id), capacity, count, status, participantCount)
    }

    private fun createPlayer(): Player = players.save(testPlayer(prefix + playerSequence++))

    private fun assertList(maxPlayers: MaxPlayers, quizCount: QuizCount, expected: List<MatchResponse>) =
        assertResponse(get("maxPlayers=$maxPlayers&quizCount=$quizCount"), expected)

    private fun assertResponse(response: HttpResponse<String>, expected: List<MatchResponse>) {
        assertEquals(200, response.statusCode())
        assertEquals(mapper.readTree(mapper.writeValueAsString(expected)), mapper.readTree(response.body()))
    }

    private fun get(query: String): HttpResponse<String> = getPath("/api/matches?$query")

    private fun getPath(path: String): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path"))
            .timeout(Duration.ofSeconds(15))
            .GET()
            .build()
        return browser.send(request, HttpResponse.BodyHandlers.ofString())
    }
}
