package com.quizstriker.match.repository

import com.quizstriker.match.domain.MatchQuiz
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.dto.MatchBoardRow
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface MatchQuizRepository : JpaRepository<MatchQuiz, Long> {
    fun findByIdAndMatch_Id(id: Long, matchId: Long): MatchQuiz?
    fun findFirstByMatch_IdAndBoardPositionOrderByIdDesc(matchId: Long, boardPosition: Int): MatchQuiz?

    @Query(
        """
        select new com.quizstriker.match.dto.MatchBoardRow(mq.id, mq.boardPosition, mq.quiz.difficulty, mq.status, count(r.id))
        from MatchQuiz mq
        left join QuizResult r on r.matchQuiz = mq and r.resultType = :solving and r.startedAt > :activeSince
        where mq.match.id = :matchId
          and not exists (
              select newer.id from MatchQuiz newer
              where newer.match = mq.match and newer.boardPosition = mq.boardPosition and newer.id > mq.id
          )
        group by mq.id, mq.boardPosition, mq.quiz.difficulty, mq.status
        order by mq.boardPosition
        """,
    )
    fun findBoardRows(
        @Param("matchId") matchId: Long,
        @Param("solving") solving: QuizResultType,
        @Param("activeSince") activeSince: LocalDateTime,
    ): List<MatchBoardRow>
}
