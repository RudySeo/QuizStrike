package com.quizstriker.player.dto

import jakarta.validation.constraints.NotBlank

data class RegisterPlayerRequest(
    @field:NotBlank
    val nickname: String? = null,
)
