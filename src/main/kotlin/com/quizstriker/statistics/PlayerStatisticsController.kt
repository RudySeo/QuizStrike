package com.quizstriker.statistics

import com.quizstriker.player.controller.CurrentPlayerId
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class PlayerStatisticsController(private val statistics: PlayerStatisticsService) {
    @GetMapping("/api/players/me/statistics")
    fun current(@CurrentPlayerId playerId: Long): PlayerStatisticsResponse = statistics.get(playerId)
}
