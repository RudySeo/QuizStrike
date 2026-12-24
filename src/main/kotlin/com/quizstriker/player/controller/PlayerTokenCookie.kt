package com.quizstriker.player.controller

import com.quizstriker.global.config.SecurityConfig
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.ResponseCookie
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

@Component
class PlayerTokenCookie(
    private val encoder: JwtEncoder,
    @param:Value("\${quizstriker.auth.cookie-secure}") private val secureCookie: Boolean,
) {
    fun issue(playerId: Long): ResponseCookie {
        val issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val claims = JwtClaimsSet.builder()
            .issuer(SecurityConfig.AUTH_ISSUER)
            .subject(playerId.toString())
            .issuedAt(issuedAt)
            .expiresAt(issuedAt.plus(TOKEN_LIFETIME))
            .build()
        val jwt = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        return ResponseCookie.from(SecurityConfig.AUTH_COOKIE, jwt.tokenValue)
            .httpOnly(true)
            .secure(secureCookie)
            .sameSite("Lax")
            .path("/")
            .maxAge(TOKEN_LIFETIME)
            .build()
    }

    companion object {
        private val TOKEN_LIFETIME = Duration.ofHours(24)
    }
}
