package com.quizstriker.match

import com.quizstriker.testing.testPlayer
import com.quizstriker.PersistenceTest
import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.player.repository.PlayerRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException

@PersistenceTest
class MatchPersistenceTest @Autowired constructor(
    private val players: PlayerRepository,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val entityManager: EntityManager,
) {
    @Test
    fun `saves a waiting match with its host and participant`() {
        val host = players.save(testPlayer("방장"))
        val match = matches.save(Match(host, MaxPlayers.FOUR_4, QuizCount.TWENTY_FIVE_25))
        val participant = participants.saveAndFlush(MatchParticipant(match, host))
        entityManager.clear()

        val reloaded = participants.findById(requireNotNull(participant.id)).orElseThrow()
        assertEquals(host.id, reloaded.player.id)
        assertEquals(match.id, reloaded.match.id)
        assertEquals(host.id, reloaded.match.hostPlayer.id)
        assertEquals(MaxPlayers.FOUR_4, reloaded.match.maxPlayers)
        assertEquals(QuizCount.TWENTY_FIVE_25, reloaded.match.quizCount)
        assertEquals(MatchStatus.WAITING, reloaded.match.status)
        assertEquals(0, reloaded.score)
        assertNull(reloaded.match.startedAt)
        assertNull(reloaded.match.endedAt)
        assertNotNull(reloaded.match.createdAt)
        assertNotNull(reloaded.createdAt)
    }

    @Test
    fun `database rejects duplicate participants in one match`() {
        val host = players.save(testPlayer("같은 참가자"))
        val match = matches.save(Match(host, MaxPlayers.TWO_2, QuizCount.NINE_9))
        participants.saveAndFlush(MatchParticipant(match, host))

        assertThrows<DataIntegrityViolationException> {
            participants.saveAndFlush(MatchParticipant(match, host))
        }
    }
}
