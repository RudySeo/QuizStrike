package com.quizstriker.match.repository

import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.dto.QuizResultSummary
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface QuizResultRepository : JpaRepository<QuizResult, Long> {
    fun findByIdAndMatchQuiz_Match_Id(id: Long, matchId: Long): QuizResult?
    fun findByMatchQuiz_IdAndMatchParticipant_Id(matchQuizId: Long, participantId: Long): QuizResult?
    fun existsByMatchParticipant_IdAndResultType(participantId: Long, resultType: QuizResultType): Boolean

    @Query(
        """
        select new com.quizstriker.match.dto.QuizResultSummary(r.matchQuiz.id, r.resultType)
        from QuizResult r where r.matchParticipant.id = :participantId
        """,
    )
    fun findResultSummaries(@Param("participantId") participantId: Long): List<QuizResultSummary>
}
