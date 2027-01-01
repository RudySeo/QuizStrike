package com.quizstriker.match.service

import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.MatchListRow
import com.quizstriker.match.dto.MatchResponse
import com.quizstriker.match.exception.ActiveMatchParticipationException
import com.quizstriker.match.exception.MatchFullException
import com.quizstriker.match.exception.MatchNotFoundException
import com.quizstriker.match.exception.MatchNotWaitingException
import com.quizstriker.match.exception.MatchParticipationRequiredException
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.player.exception.PlayerAuthenticationRequiredException
import com.quizstriker.player.repository.PlayerRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class MatchService(
    private val players: PlayerRepository,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val events: ApplicationEventPublisher,
) {
    /** 정원과 문제 수가 일치하는 대기방을 현재 참가 인원과 함께 조회한다. */
    @Transactional(readOnly = true)
    fun list(maxPlayers: MaxPlayers, quizCount: QuizCount): List<MatchResponse> =
        matches.findMatchList(maxPlayers, quizCount, MatchStatus.WAITING)
            .map { it.toResponse() }

    @Transactional(readOnly = true)
    fun listAllWaiting(): List<MatchResponse> =
        matches.findMatchListByStatus(MatchStatus.WAITING).map { it.toResponse() }

    /** 활성 게임방에 참가 중이지 않은 플레이어의 방을 만들고 방장 참가 기록을 함께 저장한다. */
    @Transactional
    fun create(playerId: Long, maxPlayers: MaxPlayers, quizCount: QuizCount): MatchResponse {
        val host = players.findByIdForUpdate(playerId) ?: throw PlayerAuthenticationRequiredException()
        requireNoActiveParticipation(playerId)

        val match = matches.save(Match(host, maxPlayers, quizCount))
        participants.save(MatchParticipant(match, host))

        return match.toResponse(1)
    }

    /** 대기방의 정원과 다른 방 참가 여부를 확인한 뒤 입장시킨다. 같은 방의 재요청은 현재 상태를 반환한다. */
    @Transactional
    fun join(playerId: Long, matchId: Long): MatchResponse {
        // Lock the match before the player because host transfers also lock the new host through the FK.
        val match = matches.findByIdForUpdate(matchId) ?: throw MatchNotFoundException()
        val player = players.findByIdForUpdate(playerId) ?: throw PlayerAuthenticationRequiredException()
        if (match.status != MatchStatus.WAITING) {
            throw MatchNotWaitingException()
        }

        // Establish the consistent-read snapshot after both locking reads.
        val participantCount = Math.toIntExact(participants.countByMatch_Id(matchId))
        if (participants.existsByMatch_IdAndPlayer_Id(matchId, playerId)) {
            return match.toResponse(participantCount)
        }
        requireNoActiveParticipation(playerId)
        if (participantCount >= match.maxPlayers.count) {
            throw MatchFullException()
        }

        participants.save(MatchParticipant(match, player))
        events.publishEvent(MatchChanged(matchId))
        return match.toResponse(participantCount + 1)
    }

    /** 대기방에서 퇴장시킨다. 방장이 나가면 권한을 승계하고, 마지막 참가자가 나가면 방을 닫는다. */
    @Transactional
    fun leave(playerId: Long, matchId: Long) {
        val match = matches.findByIdForUpdate(matchId) ?: throw MatchNotFoundException()
        players.findByIdForUpdate(playerId) ?: throw PlayerAuthenticationRequiredException()
        if (match.status != MatchStatus.WAITING) {
            throw MatchNotWaitingException("Only a waiting match can be left.")
        }

        val participant = participants.findByMatch_IdAndPlayer_Id(matchId, playerId)
            ?: throw MatchParticipationRequiredException()
        events.publishEvent(MatchChanged(matchId))
        if (match.hostPlayer.id != playerId) {
            participants.delete(participant)
            return
        }

        // 남은 참가자 중 입장 시각이 가장 빠른 사람을 선택하고, 시각이 같으면 참가 기록 ID로 순서를 정한다.
        val successor = participants.findFirstByMatch_IdAndPlayer_IdNotOrderByCreatedAtAscIdAsc(matchId, playerId)
        participants.delete(participant)
        if (successor != null) {
            match.changeHost(successor.player)
        } else {
            // Delete the last child before deleting its parent to satisfy the foreign key.
            participants.flush()
            matches.delete(match)
        }
    }

    /** 대기 중이거나 진행 중인 방에 이미 참가한 플레이어의 다른 방 참여를 막는다. */
    private fun requireNoActiveParticipation(playerId: Long) {
        if (participants.existsByPlayer_IdAndMatch_StatusIn(playerId, listOf(MatchStatus.WAITING, MatchStatus.RUNNING))) {
            throw ActiveMatchParticipationException()
        }
    }

    private fun Match.toResponse(participantCount: Int): MatchResponse =
        MatchResponse(
            id = requireNotNull(id),
            hostPlayerId = requireNotNull(hostPlayer.id),
            maxPlayers = maxPlayers,
            quizCount = quizCount,
            status = status,
            participantCount = participantCount,
        )

    private fun MatchListRow.toResponse(): MatchResponse =
        MatchResponse(
            id = id,
            hostPlayerId = hostPlayerId,
            maxPlayers = maxPlayers,
            quizCount = quizCount,
            status = status,
            participantCount = Math.toIntExact(participantCount),
        )
}
