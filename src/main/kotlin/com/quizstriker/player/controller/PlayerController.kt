package com.quizstriker.player.controller

import com.quizstriker.player.dto.PlayerResponse
import com.quizstriker.player.dto.RegisterPlayerRequest
import com.quizstriker.player.service.PlayerService
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.util.WebUtils
import java.net.URI

@RestController
@RequestMapping("/api/players")
class PlayerController(private val players: PlayerService, private val guestSession: GuestSession) {
    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun register(@Valid @RequestBody body: RegisterPlayerRequest, request: HttpServletRequest): ResponseEntity<PlayerResponse> {
        val session = request.session
        return synchronized(WebUtils.getSessionMutex(session)) {
            val result = players.register(body.nickname, guestSession.playerId(session))
            if (result.created) {
                request.changeSessionId()
                guestSession.bind(session, result.player.id)
                ResponseEntity.created(URI.create("/api/players/me")).body(result.player)
            } else {
                ResponseEntity.ok(result.player)
            }
        }
    }

    @GetMapping("/me")
    fun currentPlayer(request: HttpServletRequest): PlayerResponse =
        players.findCurrentPlayer(guestSession.requirePlayerId(request.getSession(false)))
}
