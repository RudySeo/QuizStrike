package com.quizstriker.match.dto

import jakarta.validation.constraints.NotNull
import tools.jackson.databind.JsonNode

data class CreateMatchRequest(
    @field:NotNull
    val maxPlayers: JsonNode? = null,
    @field:NotNull
    val quizCount: JsonNode? = null,
) {
    fun maxPlayersValue(): Int? = maxPlayers.integerValueOrNull()

    fun quizCountValue(): Int? = quizCount.integerValueOrNull()

    private fun JsonNode?.integerValueOrNull(): Int? =
        this?.takeIf { it.isIntegralNumber && it.canConvertToInt() }?.intValue()
}
