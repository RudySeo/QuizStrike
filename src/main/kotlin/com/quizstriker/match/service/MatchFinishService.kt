package com.quizstriker.match.service

import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.repository.QuizResultRepository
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
) {
    /** 조기 실행 또는 처리 중인 답변이 있으면 다음 시도 시각을 반환한다. */
    @Transactional
    fun finish(matchId: Long): Instant? {
        val match = matches.findByIdForUpdate(matchId) ?: return null
        if (match.status != MatchStatus.RUNNING) return null
        val deadline = requireNotNull(match.submissionDeadline()).toInstant(ZoneOffset.UTC)
        val now = clock.instant()
        if (now.isBefore(deadline)) return deadline
        // 락을 아직 얻지 못한 마감 전 HTTP 요청도 채점을 마칠 기회를 보장한다.
        if (!pendingAnswers.canFinish(matchId, deadline)) return now.plusMillis(100)

        results.findAllByMatchParticipant_Match_IdAndResultType(matchId, QuizResultType.SOLVING)
            .forEach { it.recordTimeout() }
        match.finish(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS))
        return null
    }
}
