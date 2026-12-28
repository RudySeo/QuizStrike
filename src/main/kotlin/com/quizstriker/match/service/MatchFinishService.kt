package com.quizstriker.match.service

import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.repository.QuizResultRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@Service
class MatchFinishService(
    private val matches: MatchRepository,
    private val results: QuizResultRepository,
    private val pendingAnswers: PendingQuizAnswers,
    private val clock: Clock,
    private val events: ApplicationEventPublisher,
) {
    /** 조기 실행 또는 처리 중인 답변이 있으면 다음 시도 시각을 반환한다. */
    @Transactional
    fun finish(matchId: Long): Instant? {
        val match = matches.findByIdForUpdate(matchId) ?: return null
        if (match.status != MatchStatus.RUNNING) return null
        val deadline = requireNotNull(match.submissionDeadline()).toInstant(ZoneOffset.UTC)
        val now = clock.instant()
        if (now.isBefore(deadline)) return deadline
        val solving = results.findAllByMatchParticipant_Match_IdAndResultType(matchId, QuizResultType.SOLVING)
        val solvingIds = solving.mapTo(mutableSetOf()) { requireNotNull(it.id) }
        // 이 매치의 진행 중 풀이를 바꿀 수 있는 마감 전 요청을 기다린다.
        if (!pendingAnswers.canFinish(matchId, solvingIds, deadline)) return now.plusMillis(100)

        solving.forEach { it.recordTimeout() }
        match.finish(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS))
        events.publishEvent(MatchChanged(matchId))
        return null
    }
}
