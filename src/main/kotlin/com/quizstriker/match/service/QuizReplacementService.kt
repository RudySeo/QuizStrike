package com.quizstriker.match.service

import com.quizstriker.match.domain.MatchQuiz
import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchQuizRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.repository.QuizResultRepository
import com.quizstriker.quiz.repository.QuizRepository
import org.springframework.data.domain.PageRequest
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneOffset

@Service
class QuizReplacementService(
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val matchQuizzes: MatchQuizRepository,
    private val results: QuizResultRepository,
    private val quizzes: QuizRepository,
    private val clock: Clock,
    private val events: ApplicationEventPublisher,
) {
    @Transactional
    fun replace(matchId: Long, matchQuizId: Long) {
        // 최신 출제 확인과 신규 원본 선정은 같은 매치의 다른 교체와 직렬화한다.
        val match = matches.findByIdForUpdate(matchId) ?: return
        val now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
        if (!match.acceptsPlayAt(now)) return

        val previous = matchQuizzes.findById(matchQuizId).orElse(null) ?: return
        if (previous.match.id != matchId) return
        val latest = matchQuizzes.findFirstByMatch_IdAndBoardPositionOrderByIdDesc(matchId, previous.boardPosition)
        if (latest?.id != matchQuizId) return

        when (previous.status) {
            MatchQuizStatus.OPEN -> {
                val failures = results.countByMatchQuiz_IdAndResultTypeIn(matchQuizId, failureTypes)
                val participantCount = participants.countByMatch_Id(matchId)
                if (participantCount == 0L || failures != participantCount) return
                previous.markUnsolved()
                events.publishEvent(MatchChanged(matchId))
            }
            MatchQuizStatus.SOLVED -> {
                val solvedAt = requireNotNull(previous.solvedAt)
                if (now.isBefore(replacementTime(solvedAt))) return
            }
            MatchQuizStatus.UNSOLVED -> return
        }

        val next = quizzes.findUnusedByDifficulty(matchId, previous.quiz.difficulty, PageRequest.of(0, 1)).firstOrNull()
            ?: return
        matchQuizzes.save(MatchQuiz(match, next, previous.boardPosition))
        if (previous.status == MatchQuizStatus.SOLVED) events.publishEvent(MatchChanged(matchId))
    }

    companion object {
        private val failureTypes = setOf(QuizResultType.WRONG_LIMIT, QuizResultType.TIMEOUT, QuizResultType.GIVE_UP)

        fun replacementTime(solvedAt: LocalDateTime): LocalDateTime = solvedAt.plusSeconds(10)
    }
}
