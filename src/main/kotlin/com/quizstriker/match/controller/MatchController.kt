package com.quizstriker.match.controller

import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.CreateMatchRequest
import com.quizstriker.match.dto.MatchResponse
import com.quizstriker.match.dto.MatchStartResponse
import com.quizstriker.match.dto.MatchStateResponse
import com.quizstriker.match.service.MatchService
import com.quizstriker.match.service.MatchUpdates
import com.quizstriker.match.service.MatchStartService
import com.quizstriker.match.service.MatchStateService
import com.quizstriker.player.controller.CurrentPlayerId
import io.swagger.v3.oas.annotations.Parameter
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/matches")
class MatchController(
    private val matches: MatchService,
    private val starting: MatchStartService,
    private val states: MatchStateService,
    private val updates: MatchUpdates,
) {
    @GetMapping
    fun list(
        @RequestParam("maxPlayers") maxPlayers: MaxPlayers,
        @RequestParam("quizCount") quizCount: QuizCount,
    ): List<MatchResponse> = matches.list(maxPlayers, quizCount)

    @GetMapping("/waiting")
    fun listAllWaiting(): List<MatchResponse> = matches.listAllWaiting()

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@RequestBody body: CreateMatchRequest, @CurrentPlayerId playerId: Long): MatchResponse =
        matches.create(
            playerId,
            body.maxPlayers,
            body.quizCount,
        )

    @PostMapping("/{matchId}/join")
    fun join(@PathVariable("matchId") matchId: Long, @CurrentPlayerId playerId: Long): MatchResponse =
        matches.join(playerId, matchId)

    @PostMapping("/{matchId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun leave(@PathVariable("matchId") matchId: Long, @CurrentPlayerId playerId: Long) {
        matches.leave(playerId, matchId)
    }

    @PostMapping("/{matchId}/start")
    fun start(@PathVariable("matchId") matchId: Long, @CurrentPlayerId playerId: Long): MatchStartResponse =
        starting.start(playerId, matchId)

    @GetMapping("/{matchId}/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun events(
        @PathVariable("matchId") matchId: Long,
        @CurrentPlayerId playerId: Long,
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
    ): SseEmitter = updates.subscribe(matchId, playerId, requireNotNull(jwt.expiresAt))

    @GetMapping("/{matchId}/state")
    fun state(@PathVariable("matchId") matchId: Long, @CurrentPlayerId playerId: Long): MatchStateResponse =
        states.state(playerId, matchId)
}
