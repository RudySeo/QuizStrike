package com.quizstriker.match

import com.quizstriker.testing.testPlayer
import com.quizstriker.PersistenceTest
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.service.MatchService
import com.quizstriker.player.repository.PlayerRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.sql.Connection
import java.time.LocalDateTime
import java.util.UUID

@PersistenceTest
@Import(MatchService::class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MatchParticipationRollbackPersistenceTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val players: PlayerRepository,
    private val matches: MatchService,
) {
    @MockitoSpyBean
    private lateinit var participants: MatchParticipantRepository

    @Test
    fun `a failure when saving the host participant rolls back the match insert`() {
        val player = players.saveAndFlush(testPlayer("rollback-${UUID.randomUUID()}"))
        val playerId = requireNotNull(player.id)
        val matcherFallback = mock(MatchParticipant::class.java)

        try {
            doAnswer { invocation ->
                assertMySqlDefaultIsolation()
                val participant = invocation.getArgument<MatchParticipant>(0)
                assertEquals(playerId, participant.player.id)
                assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Int::class.java, participant.match.id))
                throw DataIntegrityViolationException("Injected participant save failure")
            }.`when`(participants).save(any(MatchParticipant::class.java) ?: matcherFallback)

            val failure = assertThrows<DataIntegrityViolationException> { matches.create(playerId, MaxPlayers.TWO_2, QuizCount.NINE_9) }
            assertEquals("Injected participant save failure", failure.message)
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM matches WHERE host_player_id = ?", Int::class.java, playerId))
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE player_id = ?", Int::class.java, playerId))
        } finally {
            jdbc.update("DELETE FROM match_participants WHERE player_id = ?", playerId)
            jdbc.update("DELETE FROM matches WHERE host_player_id = ?", playerId)
            jdbc.update("DELETE FROM players WHERE id = ?", playerId)
        }
    }

    @Test
    fun `a failure after inserting a joining participant rolls back the new participation`() {
        val hostId = requireNotNull(players.saveAndFlush(testPlayer("join-host-${UUID.randomUUID()}")).id)
        val guestId = requireNotNull(players.saveAndFlush(testPlayer("join-guest-${UUID.randomUUID()}")).id)
        val matcherFallback = mock(MatchParticipant::class.java)

        try {
            val matchId = matches.create(hostId, MaxPlayers.TWO_2, QuizCount.NINE_9).id
            doAnswer { invocation ->
                assertMySqlDefaultIsolation()
                val participant = invocation.getArgument<MatchParticipant>(0)
                assertEquals(matchId, participant.match.id)
                assertEquals(guestId, participant.player.id)
                jdbc.update(
                    "INSERT INTO match_participants (match_id, player_id, score, created_at) VALUES (?, ?, 0, ?)",
                    matchId, guestId, LocalDateTime.of(2026, 12, 20, 12, 0),
                )
                assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE match_id = ?", Int::class.java, matchId))
                throw DataIntegrityViolationException("Injected failure after participant insert")
            }.`when`(participants).save(any(MatchParticipant::class.java) ?: matcherFallback)

            val failure = assertThrows<DataIntegrityViolationException> { matches.join(guestId, matchId) }
            assertEquals("Injected failure after participant insert", failure.message)
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE match_id = ?", Int::class.java, matchId))
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE player_id = ?", Int::class.java, guestId))
        } finally {
            jdbc.update("DELETE FROM match_participants WHERE player_id IN (?, ?)", hostId, guestId)
            jdbc.update("DELETE FROM matches WHERE host_player_id = ?", hostId)
            jdbc.update("DELETE FROM players WHERE id IN (?, ?)", hostId, guestId)
        }
    }

    private fun assertMySqlDefaultIsolation() {
        jdbc.execute(ConnectionCallback { connection ->
            if (connection.metaData.databaseProductName == "MySQL") {
                assertEquals(Connection.TRANSACTION_REPEATABLE_READ, connection.transactionIsolation)
            }
        })
    }
}
