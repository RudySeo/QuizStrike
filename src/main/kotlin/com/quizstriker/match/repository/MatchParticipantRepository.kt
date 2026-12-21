package com.quizstriker.match.repository

import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.dto.MatchParticipantState
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface MatchParticipantRepository : JpaRepository<MatchParticipant, Long> {
    fun existsByPlayer_IdAndMatch_StatusIn(playerId: Long, statuses: Collection<MatchStatus>): Boolean
    fun existsByMatch_IdAndPlayer_Id(matchId: Long, playerId: Long): Boolean
    fun countByMatch_Id(matchId: Long): Long
    fun findByMatch_IdAndPlayer_Id(matchId: Long, playerId: Long): MatchParticipant?
    fun findFirstByMatch_IdAndPlayer_IdNotOrderByCreatedAtAscIdAsc(matchId: Long, playerId: Long): MatchParticipant?

    @Query(
        """
        select new com.quizstriker.match.dto.MatchParticipantState(p.id, p.player.id, p.player.nickname, p.score)
        from MatchParticipant p
        where p.match.id = :matchId
        order by p.createdAt, p.id
        """,
    )
    fun findParticipantStates(@Param("matchId") matchId: Long): List<MatchParticipantState>
}
