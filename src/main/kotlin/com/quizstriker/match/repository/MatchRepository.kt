package com.quizstriker.match.repository

import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.MatchListRow
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

private const val SELECT_MATCH_LIST = """
    select new com.quizstriker.match.dto.MatchListRow(
        m.id, m.hostPlayer.id, m.maxPlayers, m.quizCount, m.status, count(p.id)
    )
    from Match m
    left join MatchParticipant p on p.match = m
"""

private const val GROUP_AND_ORDER_MATCH_LIST = """
    group by m.id, m.hostPlayer.id, m.maxPlayers, m.quizCount, m.status, m.createdAt
    order by m.createdAt asc, m.id asc
"""

interface MatchRepository : JpaRepository<Match, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Match m where m.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): Match?

    // 게임 상태는 보호하면서 같은 게임의 서로 다른 풀이 요청은 동시에 진행할 수 있다.
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select m from Match m where m.id = :id")
    fun findByIdForShare(@Param("id") id: Long): Match?

    @Query(
        SELECT_MATCH_LIST +
            "where m.maxPlayers = :maxPlayers and m.quizCount = :quizCount and m.status = :status" +
            GROUP_AND_ORDER_MATCH_LIST,
    )
    fun findMatchList(
        @Param("maxPlayers") maxPlayers: MaxPlayers,
        @Param("quizCount") quizCount: QuizCount,
        @Param("status") status: MatchStatus,
    ): List<MatchListRow>

    @Query(SELECT_MATCH_LIST + "where m.status = :status" + GROUP_AND_ORDER_MATCH_LIST)
    fun findMatchListByStatus(@Param("status") status: MatchStatus): List<MatchListRow>
}
