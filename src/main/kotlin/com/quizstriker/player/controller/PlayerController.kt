package com.quizstriker.player.controller

import com.quizstriker.player.dto.PlayerCredentialsRequest
import com.quizstriker.player.dto.PlayerResponse
import com.quizstriker.player.service.PlayerService
import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI

@RestController
@RequestMapping("/api/players")
class PlayerController(private val players: PlayerService, private val tokenCookie: PlayerTokenCookie) {
    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun register(@Valid @RequestBody body: PlayerCredentialsRequest): ResponseEntity<PlayerResponse> {
        val player = players.register(body.nickname, body.password)
        return ResponseEntity.created(URI.create("/api/players/me"))
            .header(HttpHeaders.SET_COOKIE, tokenCookie.issue(player.id).toString())
            .body(player)
    }

    @PostMapping("/login", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun login(@Valid @RequestBody body: PlayerCredentialsRequest): ResponseEntity<PlayerResponse> {
        val player = players.login(body.nickname, body.password)
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, tokenCookie.issue(player.id).toString())
            .body(player)
    }

    @GetMapping("/me")
    fun currentPlayer(@CurrentPlayerId playerId: Long): PlayerResponse = players.findCurrentPlayer(playerId)

    @PostMapping("/logout")
    fun logout(): ResponseEntity<Void> = ResponseEntity.noContent()
        .header(HttpHeaders.SET_COOKIE, tokenCookie.expire().toString())
        .build()
}
