package com.quizstriker.player.service

import com.quizstriker.player.domain.Player
import com.quizstriker.player.dto.PlayerResponse
import com.quizstriker.player.exception.InvalidCredentialsException
import com.quizstriker.player.exception.InvalidNicknameException
import com.quizstriker.player.exception.NicknameAlreadyExistsException
import com.quizstriker.player.exception.PlayerAuthenticationRequiredException
import com.quizstriker.player.repository.PlayerRepository
import org.hibernate.exception.ConstraintViolationException
import org.hibernate.exception.ConstraintViolationException.ConstraintKind
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class PlayerService(private val players: PlayerRepository, private val passwords: PasswordEncoder) {
    // 계정이 없는 로그인 요청도 비밀번호 검증 비용을 한 번 지불하게 한다.
    private val dummyHash = passwords.encode(UUID.randomUUID().toString())

    /** 닉네임을 정리하고 비밀번호 해시를 저장한 뒤 등록된 플레이어 정보를 반환한다. */
    @Transactional
    fun register(nickname: String, password: String): PlayerResponse {
        val trimmed = nickname.trim()
        if (trimmed.isEmpty() || trimmed.length > 50) {
            throw InvalidNicknameException()
        }
        val candidate = Player(trimmed, requireNotNull(passwords.encode(password)))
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
        return saved.toResponse()
    }

    /** 닉네임과 비밀번호를 검증하고 JWT 발급에 사용할 기존 플레이어 정보를 반환한다. */
    fun login(nickname: String, password: String): PlayerResponse {
        val player = players.findByNickname(nickname.trim())
        val passwordMatches = passwords.matches(password, player?.passwordHash ?: dummyHash)
        if (!passwordMatches || player == null) {
            throw InvalidCredentialsException()
        }
        return player.toResponse()
    }

    /** 인증된 플레이어 ID로 현재 계정의 공개 정보를 조회한다. */
    @Transactional(readOnly = true)
    fun findCurrentPlayer(playerId: Long): PlayerResponse = players.findById(playerId)
        .orElseThrow { PlayerAuthenticationRequiredException() }
        .toResponse()

    private fun Player.toResponse() = PlayerResponse(requireNotNull(id), nickname)
}
