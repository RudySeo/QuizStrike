package com.quizstriker.player.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

class PlayerCredentialsRequest(
    @field:NotBlank
    val nickname: String,
    @field:NotBlank
    @field:Size(min = 15, max = 128)
    val password: String,
)
