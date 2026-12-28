package com.quizstriker.match.service

import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.dto.MatchStartResponse
import com.quizstriker.match.exception.MatchHostRequiredException
import com.quizstriker.match.exception.MatchNotFoundException
import com.quizstriker.match.exception.MatchNotFullException
import com.quizstriker.match.exception.MatchNotWaitingException
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchQuizRepository
import com.quizstriker.match.repository.MatchRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@Service
class MatchStartService(
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val matchQuizzes: MatchQuizRepository,
    private val matchQuizService: MatchQuizService,
    private val clock: Clock,
    private val events: ApplicationEventPublisher,
) {
    /** 정원이 찬 대기방에서 방장의 시작 요청을 받아 초기 보드와 게임 시작 상태를 함께 저장한다. */
    @Transactional
    fun start(playerId: Long, matchId: Long): MatchStartResponse {
        val match = matches.findByIdForUpdate(matchId) ?: throw MatchNotFoundException()
        if (match.hostPlayer.id != playerId) {
            throw MatchHostRequiredException()
        }
        if (match.status != MatchStatus.WAITING) {
            throw MatchNotWaitingException("Only a waiting match can be started.")
        }
        if (participants.countByMatch_Id(matchId) != match.maxPlayers.count.toLong()) {
            throw MatchNotFullException()
        }

        matchQuizzes.saveAll(matchQuizService.prepareInitialBoard(match))
        // 초기 보드를 준비한 후의 서버 시각을 게임 제한 시간의 기준으로 삼는다.
        val startedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
        match.start(startedAt)
        val endsAt = requireNotNull(match.submissionDeadline()).toInstant(ZoneOffset.UTC)
        events.publishEvent(MatchFinishRequested(matchId, endsAt))
        events.publishEvent(MatchChanged(matchId))
        return MatchStartResponse(
            id = matchId,
            status = match.status,
            startedAt = startedAt.toInstant(ZoneOffset.UTC),
            endsAt = endsAt,
        )
    }
}
