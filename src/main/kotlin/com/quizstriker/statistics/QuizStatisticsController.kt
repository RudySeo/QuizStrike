package com.quizstriker.statistics

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class QuizStatisticsController(private val statistics: QuizStatisticsService) {
    @GetMapping("/api/quizzes/statistics")
    fun list(): List<QuizStatisticsResponse> = statistics.list()
}
