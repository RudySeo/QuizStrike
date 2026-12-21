package com.quizstriker.match.controller

import com.quizstriker.global.config.RequestReceivedAtFilter
import com.quizstriker.match.dto.QuizAnswerRequest
import com.quizstriker.match.dto.QuizAnswerResponse
import com.quizstriker.match.dto.QuizSelectionResponse
import com.quizstriker.match.service.QuizPlayService
import com.quizstriker.player.controller.GuestSession
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

@RestController
@RequestMapping("/api/matches/{matchId}")
class QuizPlayController(private val quizPlay: QuizPlayService, private val guestSession: GuestSession) {
    @PostMapping("/quizzes/{matchQuizId}/select")
    fun select(
        @PathVariable("matchId") matchId: Long,
        @PathVariable("matchQuizId") matchQuizId: Long,
        request: HttpServletRequest,
    ): QuizSelectionResponse = quizPlay.select(guestSession.requirePlayerId(request.getSession(false)), matchId, matchQuizId)

    @PostMapping("/quiz-results/{quizResultId}/answers", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun submit(
        @PathVariable("matchId") matchId: Long,
        @PathVariable("quizResultId") quizResultId: Long,
        @Valid @RequestBody body: QuizAnswerRequest,
        @RequestAttribute(RequestReceivedAtFilter.RECEIVED_AT_ATTRIBUTE) receivedAt: Instant,
        request: HttpServletRequest,
    ): QuizAnswerResponse = quizPlay.submit(
        guestSession.requirePlayerId(request.getSession(false)),
        matchId,
        quizResultId,
        body.attemptNoValue(),
        body.answerValue(),
        receivedAt,
    )
}
