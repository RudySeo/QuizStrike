package com.quizstriker.match.repository

import com.quizstriker.match.domain.MatchQuiz
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.dto.MatchBoardRow
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface MatchQuizRepository : JpaRepository<MatchQuiz, Long> {
    // 선택 대상 출제 문제를 공유 락으로 조회해 상태 검증과 QuizResult 생성 사이의 BEST 확정을 방지한다.
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select mq from MatchQuiz mq where mq.id = :id and mq.match.id = :matchId")
    fun findByIdAndMatchIdForShare(@Param("id") id: Long, @Param("matchId") matchId: Long): MatchQuiz?

    // id는 출제 문제의 PK다. OPEN에서 SOLVED로 실제 변경된 행이 한 건이면 최초 정답 처리 권한을 얻는다.
    @Modifying
    @Query(
        """
        update MatchQuiz mq
        set mq.status = com.quizstriker.match.domain.MatchQuizStatus.SOLVED
        where mq.id = :id and mq.status = com.quizstriker.match.domain.MatchQuizStatus.OPEN
        """,
    )
    fun markSolvedIfOpen(@Param("id") id: Long): Int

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
