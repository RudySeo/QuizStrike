package com.quizstriker.match

import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.service.MatchChanged
import com.quizstriker.match.service.MatchFinishService
import com.quizstriker.match.service.QuizReplacementService
import com.quizstriker.quiz.domain.QuizDifficulty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.json.JsonMapper
import java.io.BufferedReader
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MatchEventsApiPersistenceTest : GameplayApiTestSupport() {
    @Autowired
    private lateinit var replacement: QuizReplacementService

    @Autowired
    private lateinit var finish: MatchFinishService

    private val mapper = JsonMapper.builder().build()

    @Autowired
    private lateinit var participants: MatchParticipantRepository

    @Autowired
    private lateinit var transactions: PlatformTransactionManager

    @Autowired
    private lateinit var events: ApplicationEventPublisher

    @Test
    fun `교체된 같은 칸을 해당 매치 참가자에게만 알리고 이전 풀이를 유지한다`() {
        val game = startGame()
        val guest = game.guests.single()
        val other = register()
        val otherMatch = createMatch(other)
        assertEquals(403, open(other, game.id).also { it.body().close() }.statusCode())

        val original = quizIds(game.id).first()
        val selected = selectQuiz(guest, game.id, original)
        val hostSelection = selectQuiz(game.host, game.id, original)
        seedQuiz(QuizDifficulty.valueOf(selected.get("difficulty").asString()))

        open(game.host, game.id).body().bufferedReader().use { hostStream ->
            open(guest, game.id).body().bufferedReader().use { guestStream ->
                open(other, otherMatch).body().bufferedReader().use { otherStream ->
                    assertEquals("ready", next(hostStream).first)
                    assertEquals("ready", next(guestStream).first)
                    assertEquals("ready", next(otherStream).first)
                    assertEquals(200, answer(game.host, game.id, hostSelection.get("quizResultId").asLong()).statusCode())
                    clock.set(initialTime.plusSeconds(10))
                    replacement.replace(game.id, original)

                    val hostEvent = until(hostStream, "quiz-replaced")
                    val guestEvent = until(guestStream, "quiz-replaced")
                    assertEquals(hostEvent, guestEvent)
                    assertFalse(hostEvent.contains("세종대왕"))
                    assertFalse(hostEvent.contains("myResultType"))
                    val changed = mapper.readTree(hostEvent)
                    assertEquals(1, changed.get("boardPosition").asInt())
                    assertNotEquals(original, changed.get("matchQuizId").asLong())
                    assertEquals(quizIds(game.id)[1], changed.get("matchQuizId").asLong())
                    assertFalse(otherStream.ready())
                    assertEquals("GOOD", json(answer(guest, game.id, selected.get("quizResultId").asLong())).get("resultType").asString())
                }
            }
        }
    }

    @Test
    fun `롤백된 점수를 전송하지 않고 재연결 후 최신 상태를 읽는다`() {
        val game = startGame()
        val original = quizIds(game.id).first()
        val selected = selectQuiz(game.host, game.id, original)
        open(game.host, game.id).body().bufferedReader().use { stream ->
            assertEquals("ready", next(stream).first)
            TransactionTemplate(transactions).executeWithoutResult {
                participants.findByMatchAndPlayerForUpdate(game.id, game.host.id)!!.addScore(100)
                events.publishEvent(MatchChanged(game.id))
                it.setRollbackOnly()
            }
            assertEquals(200, answer(game.host, game.id, selected.get("quizResultId").asLong()).statusCode())
            val score = until(stream, "score-changed")
            assertFalse(score.contains("100"))
        }
        val reconnected = reconnect(game.host)
        open(reconnected, game.id).body().bufferedReader().use { stream ->
            assertEquals("ready", next(stream).first)
            val state = json(get(reconnected, "/api/matches/${game.id}/state"))
            assertEquals("SOLVED", state.get("board")[0].get("status").asString())
        }
    }

    @Test
    fun `참가자 변경과 시작 및 종료 데이터를 전달한다`() {
        seedQuizzes()
        val host = register()
        val guest = register()
        val match = createMatch(host)
        open(host, match).body().bufferedReader().use { stream ->
            assertEquals("ready", next(stream).first)
            assertEquals(200, post(guest, "/api/matches/$match/join").statusCode())
            val joined = mapper.readTree(until(stream, "participants-changed"))
            assertEquals(2, joined.get("participants").size())
            assertEquals(204, post(guest, "/api/matches/$match/leave").statusCode())
            val left = mapper.readTree(until(stream, "participants-changed"))
            assertEquals(1, left.get("participants").size())

            assertEquals(200, post(guest, "/api/matches/$match/join").statusCode())
            assertEquals(200, post(host, "/api/matches/$match/start").statusCode())
            val started = mapper.readTree(until(stream, "match-started"))
            assertEquals("RUNNING", started.get("status").asString())
            assertEquals(9, started.get("board").size())

            clock.set(initialTime.plusSeconds(180))
            finish.finish(match)
            val finished = mapper.readTree(until(stream, "match-finished"))
            assertEquals("FINISHED", finished.get("status").asString())
            assertEquals(2, finished.get("rankings").size())
        }
    }

    private fun open(player: Guest, matchId: Long): HttpResponse<java.io.InputStream> {
        val uri = postRequest("/api/matches/$matchId/events").uri()
        val request = HttpRequest.newBuilder(uri).header("Accept", "text/event-stream").GET().build()
        return player.browser.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).get(10, TimeUnit.SECONDS)
    }

    private fun until(stream: BufferedReader, name: String): String {
        while (true) {
            val (event, data) = next(stream)
            if (event == name) return data
        }
    }

    private fun next(stream: BufferedReader): Pair<String, String> =
        Executors.newVirtualThreadPerTaskExecutor().let { workers ->
            val pending = workers.submit<Pair<String, String>> {
                var event = ""
                var data = ""
                while (true) {
                    val line = checkNotNull(stream.readLine()) { "SSE connection closed before the expected event" }
                    if (line.startsWith("event:")) event = line.substringAfter(':').trim()
                    if (line.startsWith("data:")) data = line.substringAfter(':').trim()
                    if (line.isEmpty() && event.isNotEmpty()) break
                }
                event to data
            }
            try {
                pending.get(10, TimeUnit.SECONDS)
            } finally {
                workers.shutdownNow()
            }
        }
}
