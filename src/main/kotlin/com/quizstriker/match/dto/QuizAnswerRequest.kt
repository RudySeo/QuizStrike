package com.quizstriker.match.dto

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank

data class QuizAnswerRequest(
    @field:Min(1)
    @field:Max(3)
    val attemptNo: Int,
    @field:NotBlank
    val answer: String,
)
