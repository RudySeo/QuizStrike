package com.quizstriker.match.repository

import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.dto.MatchParticipantState
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface MatchParticipantRepository : JpaRepository<MatchParticipant, Long> {
    fun existsByPlayer_IdAndMatch_StatusIn(playerId: Long, statuses: Collection<MatchStatus>): Boolean
    fun existsByMatch_IdAndPlayer_Id(matchId: Long, playerId: Long): Boolean
    fun countByMatch_Id(matchId: Long): Long

    @Query("select count(p.id) from MatchParticipant p where p.player.id = :playerId and p.match.startedAt is not null")
    fun countStartedMatches(@Param("playerId") playerId: Long): Long
    fun findByMatch_IdAndPlayer_Id(matchId: Long, playerId: Long): MatchParticipant?
    fun findFirstByMatch_IdAndPlayer_IdNotOrderByCreatedAtAscIdAsc(matchId: Long, playerId: Long): MatchParticipant?

    // matchId와 playerId로 요청자의 참가 기록 한 건을 잠가 중복 선택, 오답 및 점수 변경을 직렬화한다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from MatchParticipant p where p.match.id = :matchId and p.player.id = :playerId")
    fun findByMatchAndPlayerForUpdate(@Param("matchId") matchId: Long, @Param("playerId") playerId: Long): MatchParticipant?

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
