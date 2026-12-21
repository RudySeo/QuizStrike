package com.quizstriker.match.controller

import com.quizstriker.match.dto.QuizSelectionResponse
import com.quizstriker.match.service.QuizPlayService
import com.quizstriker.player.controller.GuestSession
import jakarta.servlet.http.HttpServletRequest
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/matches/{matchId}")
class QuizPlayController(private val quizPlay: QuizPlayService, private val guestSession: GuestSession) {
    @PostMapping("/quizzes/{matchQuizId}/select")
    fun select(
        @PathVariable("matchId") matchId: Long,
        @PathVariable("matchQuizId") matchQuizId: Long,
        request: HttpServletRequest,
    ): QuizSelectionResponse = quizPlay.select(guestSession.requirePlayerId(request.getSession(false)), matchId, matchQuizId)
}
