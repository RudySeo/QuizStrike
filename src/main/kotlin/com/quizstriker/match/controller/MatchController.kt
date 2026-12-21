package com.quizstriker.match.controller

import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.dto.CreateMatchRequest
import com.quizstriker.match.dto.MatchResponse
import com.quizstriker.match.dto.MatchStartResponse
import com.quizstriker.match.dto.MatchStateResponse
import com.quizstriker.match.service.MatchService
import com.quizstriker.match.service.MatchStartService
import com.quizstriker.match.service.MatchStateService
import com.quizstriker.player.controller.GuestSession
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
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
    private val guestSession: GuestSession,
) {
    @GetMapping
    fun list(
        @RequestParam("maxPlayers") maxPlayers: MaxPlayers,
        @RequestParam("quizCount") quizCount: QuizCount,
    ): List<MatchResponse> = matches.list(maxPlayers, quizCount)

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@RequestBody body: CreateMatchRequest, request: HttpServletRequest): MatchResponse =
        matches.create(
            guestSession.requirePlayerId(request.getSession(false)),
            body.maxPlayers,
            body.quizCount,
        )

    @PostMapping("/{matchId}/join")
    fun join(@PathVariable("matchId") matchId: Long, request: HttpServletRequest): MatchResponse =
        matches.join(guestSession.requirePlayerId(request.getSession(false)), matchId)

    @PostMapping("/{matchId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun leave(@PathVariable("matchId") matchId: Long, request: HttpServletRequest) {
        matches.leave(guestSession.requirePlayerId(request.getSession(false)), matchId)
    }

    @PostMapping("/{matchId}/start")
    fun start(@PathVariable("matchId") matchId: Long, request: HttpServletRequest): MatchStartResponse =
        starting.start(guestSession.requirePlayerId(request.getSession(false)), matchId)

    @GetMapping("/{matchId}/state")
    fun state(@PathVariable("matchId") matchId: Long, request: HttpServletRequest): MatchStateResponse =
        states.state(guestSession.requirePlayerId(request.getSession(false)), matchId)
}
