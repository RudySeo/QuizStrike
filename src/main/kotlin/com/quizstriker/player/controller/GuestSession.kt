package com.quizstriker.player.controller

import com.quizstriker.player.exception.GuestSessionRequiredException
import jakarta.servlet.http.HttpSession
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.time.Instant

@Component
class GuestSession(private val clock: Clock) {
    fun playerId(session: HttpSession?): Long? {
        val identity = session?.getAttribute(IDENTITY_ATTRIBUTE) as? Identity ?: return null
        return identity.playerId.takeIf { clock.instant().isBefore(identity.expiresAt) }
    }

    fun requirePlayerId(session: HttpSession?): Long = playerId(session) ?: throw GuestSessionRequiredException()

    fun bind(session: HttpSession, playerId: Long) {
        session.setAttribute(IDENTITY_ATTRIBUTE, Identity(playerId, clock.instant().plus(Duration.ofHours(24))))
    }

    private data class Identity(val playerId: Long, val expiresAt: Instant)

    companion object {
        private const val IDENTITY_ATTRIBUTE = "quizstriker.guestIdentity"
    }
}
