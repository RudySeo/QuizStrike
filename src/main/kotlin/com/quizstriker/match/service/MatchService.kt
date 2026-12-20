package com.quizstriker.match.service

import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.MatchResponse
import com.quizstriker.match.exception.ActiveMatchParticipationException
import com.quizstriker.match.exception.InvalidMatchSettingsException
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.player.exception.GuestSessionRequiredException
import com.quizstriker.player.repository.PlayerRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

@Service
class MatchService(
    private val players: PlayerRepository,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
) {
    @Transactional(readOnly = true)
    fun list(maxPlayers: Int?, quizCount: Int?): List<MatchResponse> =
        matches.findMatchList(requireMaxPlayers(maxPlayers), requireQuizCount(quizCount), MatchStatus.WAITING)
            .map { match ->
                MatchResponse(
                    id = match.id,
                    hostPlayerId = match.hostPlayerId,
                    maxPlayers = match.maxPlayers.count,
                    quizCount = match.quizCount.count,
                    status = match.status,
                    participantCount = Math.toIntExact(match.participantCount),
                )
            }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun create(playerId: Long, maxPlayers: Int?, quizCount: Int?): MatchResponse {
        val capacity = requireMaxPlayers(maxPlayers)
        val count = requireQuizCount(quizCount)

        val host = players.findByIdForUpdate(playerId) ?: throw GuestSessionRequiredException()
        if (participants.existsByPlayer_IdAndMatch_StatusIn(playerId, listOf(MatchStatus.WAITING, MatchStatus.RUNNING))) {
            throw ActiveMatchParticipationException()
        }

        val match = matches.save(Match(host, capacity, count))
        participants.save(MatchParticipant(match, host))

        return MatchResponse(
            id = requireNotNull(match.id),
            hostPlayerId = playerId,
            maxPlayers = match.maxPlayers.count,
            quizCount = match.quizCount.count,
            status = match.status,
            participantCount = 1,
        )
    }

    private fun requireMaxPlayers(maxPlayers: Int?): MaxPlayers =
        MaxPlayers.entries.firstOrNull { it.count == maxPlayers }
            ?: throw InvalidMatchSettingsException("Maximum players must be 2, 4, or 8.")

    private fun requireQuizCount(quizCount: Int?): QuizCount =
        QuizCount.entries.firstOrNull { it.count == quizCount }
            ?: throw InvalidMatchSettingsException("Quiz count must be 9, 25, 49, or 81.")
}
