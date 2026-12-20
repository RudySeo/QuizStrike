package com.quizstriker.player.service

import com.quizstriker.player.domain.Player
import com.quizstriker.player.dto.PlayerResponse
import com.quizstriker.player.exception.GuestSessionRequiredException
import com.quizstriker.player.exception.InvalidNicknameException
import com.quizstriker.player.exception.NicknameAlreadyExistsException
import com.quizstriker.player.exception.PlayerIdentityConflictException
import com.quizstriker.player.repository.PlayerRepository
import org.hibernate.exception.ConstraintViolationException
import org.hibernate.exception.ConstraintViolationException.ConstraintKind
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PlayerService(private val players: PlayerRepository) {
    @Transactional
    fun register(nickname: String?, existingPlayerId: Long?): RegistrationResult {
        val candidate = try {
            Player(nickname?.trim().orEmpty())
        } catch (_: IllegalArgumentException) {
            throw InvalidNicknameException()
        }

        val existing = existingPlayerId?.let { players.findById(it).orElse(null) }
        if (existing != null) {
            if (existing.nickname != candidate.nickname) {
                throw PlayerIdentityConflictException()
            }
            return RegistrationResult(existing.toResponse(), created = false)
        }

        val saved = try {
            players.saveAndFlush(candidate)
        } catch (exception: DataIntegrityViolationException) {
            val constraint = generateSequence<Throwable>(exception) { it.cause }
                .filterIsInstance<ConstraintViolationException>()
                .firstOrNull()
            if (constraint?.kind == ConstraintKind.UNIQUE) {
                throw NicknameAlreadyExistsException()
            }
            throw exception
        }

        return RegistrationResult(saved.toResponse(), created = true)
    }

    @Transactional(readOnly = true)
    fun findCurrentPlayer(playerId: Long): PlayerResponse = players.findById(playerId)
        .orElseThrow { GuestSessionRequiredException() }
        .toResponse()

    private fun Player.toResponse() = PlayerResponse(requireNotNull(id), nickname)
}

data class RegistrationResult(val player: PlayerResponse, val created: Boolean)
