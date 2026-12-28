package com.quizstriker.match.repository

import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.dto.QuizResultSummary
import com.quizstriker.statistics.PlayerDifficultyOutcomeCounts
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

    @Query(
        """
        select new com.quizstriker.statistics.PlayerDifficultyOutcomeCounts(
            r.matchQuiz.quiz.difficulty,
            count(case when r.resultType in (
                com.quizstriker.match.domain.QuizResultType.BEST,
                com.quizstriker.match.domain.QuizResultType.GOOD
            ) then r.id else null end),
            count(case when r.resultType in (
                com.quizstriker.match.domain.QuizResultType.WRONG_LIMIT,
                com.quizstriker.match.domain.QuizResultType.TIMEOUT,
                com.quizstriker.match.domain.QuizResultType.GIVE_UP
            ) then r.id else null end)
        )
        from QuizResult r
        where r.matchParticipant.player.id = :playerId
          and r.resultType <> com.quizstriker.match.domain.QuizResultType.SOLVING
        group by r.matchQuiz.quiz.difficulty
        """,
    )
    fun findPlayerDifficultyOutcomeCounts(@Param("playerId") playerId: Long): List<PlayerDifficultyOutcomeCounts>
}
