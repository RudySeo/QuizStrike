package com.quizstriker.match.service

import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.dto.MatchBoardCell
import com.quizstriker.match.dto.MatchStateResponse
import com.quizstriker.match.dto.MatchRanking
import com.quizstriker.match.dto.toSelectionResponse
import com.quizstriker.match.exception.MatchNotFoundException
import com.quizstriker.match.exception.MatchParticipantAccessException
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchQuizRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.repository.QuizResultRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneOffset

@Service
class MatchStateService(
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val matchQuizzes: MatchQuizRepository,
    private val results: QuizResultRepository,
    private val clock: Clock,
) {
    /** 참가자에게 남은 시간, 참가자별 점수, 현재 보드와 본인의 풀이 상태를 제공한다. */
    @Transactional(readOnly = true)
    fun state(playerId: Long, matchId: Long): MatchStateResponse {
        val match = matches.findById(matchId).orElseThrow { MatchNotFoundException() }
        val participantStates = participants.findParticipantStates(matchId)
        val participant = participantStates.firstOrNull { it.playerId == playerId } ?: throw MatchParticipantAccessException()
        val now = clock.instant()
        val nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC)
        val submissionDeadline = match.submissionDeadline()
        val deadline = submissionDeadline?.toInstant(ZoneOffset.UTC)
        // 진행 중인 풀이의 출제는 교체 후 현재 보드에서 찾을 수 없을 수 있다.
        val activeQuiz = if (submissionDeadline != null && match.acceptsPlayAt(nowUtc)) {
            results.findByMatchParticipant_IdAndResultType(participant.id, QuizResultType.SOLVING)
                ?.takeIf { it.isSolvingAt(nowUtc) && it.matchQuiz.status != MatchQuizStatus.UNSOLVED }
                ?.toSelectionResponse(submissionDeadline)
        } else {
            null
        }
        val remainingMillis = when (match.status) {
            MatchStatus.WAITING -> Duration.ofSeconds(Match.DURATION_SECONDS).toMillis()
            MatchStatus.RUNNING -> Duration.between(now, requireNotNull(deadline)).toMillis().coerceAtLeast(0)
            MatchStatus.FINISHED -> 0L
        }
        val myResults = results.findResultSummaries(participant.id).associateBy { it.matchQuizId }
        // SOLVING 상태라도 개인 풀이 제한 시간이 경과한 기록은 풀이 인원 집계에서 제외한다.
        val activeSince = nowUtc.minusSeconds(QuizResult.DURATION_SECONDS)
        val board = matchQuizzes.findBoardRows(matchId, QuizResultType.SOLVING, activeSince).map {
            MatchBoardCell(
                matchQuizId = it.matchQuizId,
                boardPosition = it.boardPosition,
                difficulty = it.difficulty,
                status = it.status,
                solvingCount = if (match.status == MatchStatus.RUNNING && remainingMillis > 0) it.solvingCount else 0,
                myResultType = myResults[it.matchQuizId]?.resultType,
            )
        }
        val rankings = if (match.status == MatchStatus.FINISHED) {
            val ordered = participantStates.sortedByDescending { it.score }
            var rank = 0
            ordered.mapIndexed { index, entry ->
                if (index == 0 || entry.score != ordered[index - 1].score) rank = index + 1
                MatchRanking(rank, entry.playerId, entry.nickname, entry.score)
            }
        } else {
            null
        }
        return MatchStateResponse(
            id = matchId,
            hostPlayerId = requireNotNull(match.hostPlayer.id),
            maxPlayers = match.maxPlayers,
            quizCount = match.quizCount,
            status = match.status,
            startedAt = match.startedAt?.toInstant(ZoneOffset.UTC),
            endsAt = deadline,
            endedAt = match.endedAt?.toInstant(ZoneOffset.UTC),
            remainingMillis = remainingMillis,
            participants = participantStates,
            board = board,
            activeQuiz = activeQuiz,
            rankings = rankings,
        )
    }
}
