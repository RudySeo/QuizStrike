package com.quizstriker.match.dto

import com.quizstriker.match.exception.InvalidQuizSubmissionException
import jakarta.validation.constraints.NotNull
import tools.jackson.databind.JsonNode

data class QuizAnswerRequest(
    @field:NotNull
    val attemptNo: JsonNode? = null,
    @field:NotNull
    val answer: JsonNode? = null,
) {
    fun attemptNoValue(): Int =
        attemptNo?.takeIf { it.isIntegralNumber && it.canConvertToInt() }?.intValue()
            ?: throw InvalidQuizSubmissionException("Attempt number must be an integer.")

    fun answerValue(): String =
        answer?.takeIf { it.isString }?.stringValue()
            ?: throw InvalidQuizSubmissionException("Answer must be a string.")
}
