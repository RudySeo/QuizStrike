package com.quizstriker.match.repository

import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.dto.QuizResultSummary
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface QuizResultRepository : JpaRepository<QuizResult, Long> {
    fun findByIdAndMatchQuiz_Match_Id(id: Long, matchId: Long): QuizResult?
    fun findByMatchQuiz_IdAndMatchParticipant_Id(matchQuizId: Long, participantId: Long): QuizResult?
    fun findByMatchParticipant_IdAndResultType(participantId: Long, resultType: QuizResultType): QuizResult?

    fun findAllByMatchParticipant_Match_IdAndResultType(matchId: Long, resultType: QuizResultType): List<QuizResult>

    fun countByMatchQuiz_IdAndResultTypeIn(matchQuizId: Long, resultTypes: Collection<QuizResultType>): Long

    interface TimeoutCandidate {
        val resultId: Long
        val matchId: Long
        val playerId: Long
    }

    @Query(
        """
        select r.id as resultId, p.match.id as matchId, p.player.id as playerId
        from QuizResult r join r.matchParticipant p
        where r.resultType = com.quizstriker.match.domain.QuizResultType.SOLVING
          and p.match.status = com.quizstriker.match.domain.MatchStatus.RUNNING
          and r.startedAt <= :startedBefore
        """,
    )
    fun findTimeoutCandidates(startedBefore: LocalDateTime): List<TimeoutCandidate>

    @Query(
        """
        select new com.quizstriker.match.dto.QuizResultSummary(r.matchQuiz.id, r.resultType)
        from QuizResult r where r.matchParticipant.id = :participantId
        """,
    )
    fun findResultSummaries(@Param("participantId") participantId: Long): List<QuizResultSummary>
}
