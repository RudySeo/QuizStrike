package com.quizstriker.match.controller

import com.quizstriker.global.config.RequestReceivedAtFilter
import com.quizstriker.match.dto.QuizAnswerRequest
import com.quizstriker.match.dto.QuizAnswerResponse
import com.quizstriker.match.dto.QuizSelectionResponse
import com.quizstriker.match.service.QuizPlayService
import com.quizstriker.player.controller.CurrentPlayerId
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
class QuizPlayController(private val quizPlay: QuizPlayService) {
    @PostMapping("/quizzes/{matchQuizId}/select")
    fun select(
        @PathVariable("matchId") matchId: Long,
        @PathVariable("matchQuizId") matchQuizId: Long,
        @CurrentPlayerId playerId: Long,
    ): QuizSelectionResponse = quizPlay.select(playerId, matchId, matchQuizId)

    @PostMapping("/quiz-results/{quizResultId}/answers", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun submit(
        @PathVariable("matchId") matchId: Long,
        @PathVariable("quizResultId") quizResultId: Long,
        @Valid @RequestBody body: QuizAnswerRequest,
        @RequestAttribute(RequestReceivedAtFilter.RECEIVED_AT_ATTRIBUTE) receivedAt: Instant,
        @CurrentPlayerId playerId: Long,
    ): QuizAnswerResponse = quizPlay.submit(
        playerId,
        matchId,
        quizResultId,
        body.attemptNo,
        body.answer,
        receivedAt,
    )
}
