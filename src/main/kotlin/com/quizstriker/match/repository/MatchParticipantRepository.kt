package com.quizstriker.match.repository

import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchStatus
import org.springframework.data.jpa.repository.JpaRepository

interface MatchParticipantRepository : JpaRepository<MatchParticipant, Long> {
    fun existsByPlayer_IdAndMatch_StatusIn(playerId: Long, statuses: Collection<MatchStatus>): Boolean
    fun existsByMatch_IdAndPlayer_Id(matchId: Long, playerId: Long): Boolean
    fun countByMatch_Id(matchId: Long): Long
    fun findByMatch_IdAndPlayer_Id(matchId: Long, playerId: Long): MatchParticipant?
    fun findFirstByMatch_IdAndPlayer_IdNotOrderByCreatedAtAscIdAsc(matchId: Long, playerId: Long): MatchParticipant?
}
