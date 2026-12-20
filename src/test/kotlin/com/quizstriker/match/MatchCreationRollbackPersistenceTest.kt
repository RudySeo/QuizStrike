package com.quizstriker.match

import com.quizstriker.PersistenceTest
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.service.MatchService
import com.quizstriker.player.domain.Player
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
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@PersistenceTest
@Import(MatchService::class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MatchCreationRollbackPersistenceTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val players: PlayerRepository,
    private val matches: MatchService,
) {
    @MockitoSpyBean
    private lateinit var participants: MatchParticipantRepository

    @Test
    fun `a failure when saving the host participant rolls back the match insert`() {
        val player = players.saveAndFlush(Player("rollback-${UUID.randomUUID()}"))
        val playerId = requireNotNull(player.id)
        val matcherFallback = mock(MatchParticipant::class.java)

        try {
            doAnswer { invocation ->
                val participant = invocation.getArgument<MatchParticipant>(0)
                assertEquals(playerId, participant.player.id)
                assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM matches WHERE id = ?", Int::class.java, participant.match.id))
                throw DataIntegrityViolationException("Injected participant save failure")
            }.`when`(participants).save(any(MatchParticipant::class.java) ?: matcherFallback)

            val failure = assertThrows<DataIntegrityViolationException> { matches.create(playerId, 2, 9) }
            assertEquals("Injected participant save failure", failure.message)
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM matches WHERE host_player_id = ?", Int::class.java, playerId))
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM match_participants WHERE player_id = ?", Int::class.java, playerId))
        } finally {
            jdbc.update("DELETE FROM match_participants WHERE player_id = ?", playerId)
            jdbc.update("DELETE FROM matches WHERE host_player_id = ?", playerId)
            jdbc.update("DELETE FROM players WHERE id = ?", playerId)
        }
    }
}
