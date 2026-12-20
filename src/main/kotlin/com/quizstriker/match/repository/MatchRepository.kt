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

interface MatchRepository : JpaRepository<Match, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Match m where m.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): Match?

    @Query(
        """
        select new com.quizstriker.match.dto.MatchListRow(
            m.id, m.hostPlayer.id, m.maxPlayers, m.quizCount, m.status, count(p.id)
        )
        from Match m
        left join MatchParticipant p on p.match = m
        where m.maxPlayers = :maxPlayers and m.quizCount = :quizCount and m.status = :status
        group by m.id, m.hostPlayer.id, m.maxPlayers, m.quizCount, m.status, m.createdAt
        order by m.createdAt asc, m.id asc
        """,
    )
    fun findMatchList(
        @Param("maxPlayers") maxPlayers: MaxPlayers,
        @Param("quizCount") quizCount: QuizCount,
        @Param("status") status: MatchStatus,
    ): List<MatchListRow>
}
