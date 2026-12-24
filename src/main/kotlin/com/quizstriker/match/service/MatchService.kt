package com.quizstriker.match.service

import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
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
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class MatchService(
    private val players: PlayerRepository,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
) {
    @Transactional(readOnly = true)
    fun list(maxPlayers: MaxPlayers, quizCount: QuizCount): List<MatchResponse> =
        matches.findMatchList(maxPlayers, quizCount, MatchStatus.WAITING)
            .map { match ->
                MatchResponse(
                    id = match.id,
                    hostPlayerId = match.hostPlayerId,
                    maxPlayers = match.maxPlayers,
                    quizCount = match.quizCount,
                    status = match.status,
                    participantCount = Math.toIntExact(match.participantCount),
                )
            }

    @Transactional
    fun create(playerId: Long, maxPlayers: MaxPlayers, quizCount: QuizCount): MatchResponse {
        val host = players.findByIdForUpdate(playerId) ?: throw PlayerAuthenticationRequiredException()
        requireNoActiveParticipation(playerId)

        val match = matches.save(Match(host, maxPlayers, quizCount))
        participants.save(MatchParticipant(match, host))

        return match.toResponse(1)
    }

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
        return match.toResponse(participantCount + 1)
    }

    @Transactional
    fun leave(playerId: Long, matchId: Long) {
        val match = matches.findByIdForUpdate(matchId) ?: throw MatchNotFoundException()
        players.findByIdForUpdate(playerId) ?: throw PlayerAuthenticationRequiredException()
        if (match.status != MatchStatus.WAITING) {
            throw MatchNotWaitingException("Only a waiting match can be left.")
        }

        val participant = participants.findByMatch_IdAndPlayer_Id(matchId, playerId)
            ?: throw MatchParticipationRequiredException()
        if (match.hostPlayer.id != playerId) {
            participants.delete(participant)
            return
        }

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
}
