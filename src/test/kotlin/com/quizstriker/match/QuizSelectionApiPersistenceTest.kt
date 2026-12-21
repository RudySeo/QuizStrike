package com.quizstriker.match

import com.quizstriker.match.repository.MatchQuizRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.quiz.domain.QuizDifficulty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.net.http.HttpResponse
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class QuizSelectionApiPersistenceTest @Autowired constructor(
    private val matches: MatchRepository,
    private val matchQuizzes: MatchQuizRepository,
    private val transactionManager: PlatformTransactionManager,
) : GameplayApiTestSupport() {
    @Test
    fun `selection returns a question without its answer and retry keeps the original deadline`() {
        val game = startGame()
        val quiz = quizIds(game.id).first()
        val selected = selectQuiz(game.host, game.id, quiz)
        assertEquals(quiz, selected.get("matchQuizId").asLong())
        assertEquals("SOLVING", selected.get("resultType").asString())
        assertEquals(initialTime, Instant.parse(selected.get("startedAt").asString()))
        assertEquals(initialTime.plusSeconds(30), Instant.parse(selected.get("expiresAt").asString()))
        assertEquals(1, selected.get("nextAttemptNo").asInt())
        assertFalse(selected.toString().contains("세종대왕"))
        clock.set(initialTime.plusSeconds(10))
        assertEquals(selected, selectQuiz(game.host, game.id, quiz))
        assertEquals(1, resultCount(game.id))
    }

    @Test
    fun `different players can concurrently select the same problem`() {
        val game = startGame(4)
        val quiz = quizIds(game.id).first()
        val all = listOf(game.host) + game.guests
        val pending = all.map { it.browser.sendAsync(selectionRequest(game.id, quiz), HttpResponse.BodyHandlers.ofString()) }
        val responses = pending.map { it.get(20, TimeUnit.SECONDS) }
        assertEquals(List(4) { 200 }, responses.map { it.statusCode() })
        assertEquals(4, responses.map { json(it).get("quizResultId").asLong() }.toSet().size)
        assertEquals(4, resultCount(game.id))
    }

    @Test
    fun `one player selecting two different problems simultaneously creates only one result`() {
        val game = startGame()
        val pending = quizIds(game.id).take(2).map {
            game.host.browser.sendAsync(selectionRequest(game.id, it), HttpResponse.BodyHandlers.ofString())
        }
        assertEquals(listOf(200, 409), pending.map { it.get(20, TimeUnit.SECONDS).statusCode() }.sorted())
        assertEquals(1, resultCount(game.id))
    }

    @Test
    fun `only running participants can select a problem belonging to that match`() {
        val game = startGame()
        val quiz = quizIds(game.id).first()
        val waiting = fullMatch()
        assertEquals(401, send(browser(), selectionRequest(game.id, quiz)).statusCode())
        assertEquals(403, send(register().browser, selectionRequest(game.id, quiz)).statusCode())
        assertEquals(404, send(waiting.host.browser, selectionRequest(waiting.id, quiz)).statusCode())
        assertEquals(404, send(game.host.browser, selectionRequest(game.id, -1)).statusCode())
        jdbc.update("UPDATE matches SET status = 'FINISHED', ended_at = ? WHERE id = ?", LocalDateTime.ofInstant(initialTime.plusSeconds(180), ZoneOffset.UTC), game.id)
        assertEquals(409, send(game.host.browser, selectionRequest(game.id, quiz)).statusCode())
        assertEquals(0, resultCount(game.id))
    }

    @Test
    fun `a failed problem cannot be selected again but the player can select a different problem`() {
        val game = startGame()
        val (first, second) = quizIds(game.id)
        val result = selectQuiz(game.host, game.id, first)
        jdbc.update("UPDATE quiz_results SET wrong_count = 3, result_type = 'WRONG_LIMIT' WHERE id = ?", result.get("quizResultId").asLong())
        assertEquals(409, send(game.host.browser, selectionRequest(game.id, first)).statusCode())
        selectQuiz(game.host, game.id, second)
        assertEquals(2, resultCount(game.id))
    }

    @Test
    fun `new selections after a solved problem are rejected while previous solvers keep their selection`() {
        val game = startGame()
        val quiz = quizIds(game.id).first()
        val selected = selectQuiz(game.host, game.id, quiz)
        jdbc.update("UPDATE match_quizzes SET status = 'SOLVED', solved_at = ? WHERE id = ?", LocalDateTime.ofInstant(initialTime, ZoneOffset.UTC), quiz)
        assertEquals(409, send(game.guests.single().browser, selectionRequest(game.id, quiz)).statusCode())
        assertEquals(selected, selectQuiz(game.host, game.id, quiz))
        assertEquals(1, resultCount(game.id))
    }

    @Test
    fun `selection waiting for the first solve observes the solved status`() {
        val game = startGame()
        val quiz = quizIds(game.id).first()
        val guest = game.guests.single()
        val pending = requireNotNull(TransactionTemplate(transactionManager).execute {
            requireNotNull(matches.findByIdForUpdate(game.id))
            val matchQuiz = matchQuizzes.findById(quiz).orElseThrow()
            matchQuiz.markSolved(LocalDateTime.ofInstant(initialTime, ZoneOffset.UTC))
            val selecting = guest.browser.sendAsync(selectionRequest(game.id, quiz), HttpResponse.BodyHandlers.ofString())
            assertThrows<TimeoutException> { selecting.get(350, TimeUnit.MILLISECONDS) }
            selecting
        })
        assertEquals(409, pending.get(20, TimeUnit.SECONDS).statusCode())
        assertEquals(0, resultCount(game.id))
    }

    @Test
    fun `old issues at the same board position are unavailable for new selections`() {
        val game = startGame()
        val quiz = quizIds(game.id).first()
        val replacement = seedQuiz(QuizDifficulty.EASY)
        jdbc.update("INSERT INTO match_quizzes (match_id, quiz_id, board_position, status) VALUES (?, ?, 1, 'OPEN')", game.id, replacement)
        assertEquals(409, send(game.host.browser, selectionRequest(game.id, quiz)).statusCode())
        assertEquals(0, resultCount(game.id))
    }

    @Test
    fun `game deadline bounds selection expiry and closes new selections at exactly 180 seconds`() {
        val game = startGame()
        val quiz = quizIds(game.id).first()
        clock.set(initialTime.plusMillis(179900))
        val selected = selectQuiz(game.host, game.id, quiz)
        assertEquals(initialTime.plusSeconds(180), Instant.parse(selected.get("expiresAt").asString()))
        clock.set(initialTime.plusSeconds(180))
        assertEquals(409, send(game.guests.single().browser, selectionRequest(game.id, quiz)).statusCode())
        assertEquals(409, send(game.host.browser, selectionRequest(game.id, quiz)).statusCode())
        assertEquals(1, resultCount(game.id))
    }
}
