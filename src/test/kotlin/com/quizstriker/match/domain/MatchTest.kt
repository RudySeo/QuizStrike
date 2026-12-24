package com.quizstriker.match.domain

import com.quizstriker.testing.testPlayer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime

class MatchTest {
    private val host = testPlayer("방장")
    private val match = Match(host, MaxPlayers.TWO_2, QuizCount.NINE_9)
    private val startTime = LocalDateTime.of(2026, 12, 15, 12, 0)

    @Test
    fun `starts waiting and records its start and end times`() {
        assertEquals(MatchStatus.WAITING, match.status)
        assertNull(match.startedAt)
        assertNull(match.endedAt)

        match.start(startTime)
        assertEquals(MatchStatus.RUNNING, match.status)
        assertEquals(startTime, match.startedAt)

        val endTime = startTime.plusMinutes(3)
        match.finish(endTime)
        assertEquals(MatchStatus.FINISHED, match.status)
        assertEquals(endTime, match.endedAt)
    }

    @Test
    fun `rejects invalid transitions and a finish before the start`() {
        assertThrows<IllegalStateException> { match.finish(startTime) }

        match.start(startTime)
        assertThrows<IllegalStateException> { match.start(startTime) }
        assertThrows<IllegalArgumentException> { match.finish(startTime.minusSeconds(1)) }
        assertEquals(MatchStatus.RUNNING, match.status)
        assertNull(match.endedAt)
    }

    @Test
    fun `initializes the participant score to zero and rejects a negative increment`() {
        val participant = MatchParticipant(match, host)
        assertEquals(0, participant.score)

        participant.addScore(6)
        assertThrows<IllegalArgumentException> { participant.addScore(-1) }
        assertEquals(6, participant.score)
    }
}
