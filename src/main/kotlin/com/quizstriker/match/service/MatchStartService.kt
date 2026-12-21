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
) {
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
        val startedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
        match.start(startedAt)
        return MatchStartResponse(
            id = matchId,
            status = match.status,
            startedAt = startedAt.toInstant(ZoneOffset.UTC),
            endsAt = requireNotNull(match.submissionDeadline()).toInstant(ZoneOffset.UTC),
        )
    }
}
