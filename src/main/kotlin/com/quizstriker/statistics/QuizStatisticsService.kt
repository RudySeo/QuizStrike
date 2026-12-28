package com.quizstriker.statistics

import com.quizstriker.quiz.repository.QuizRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class QuizStatisticsService(private val quizzes: QuizRepository) {
    @Transactional(readOnly = true)
    fun list(): List<QuizStatisticsResponse> = quizzes.findOutcomeCounts().map { counts ->
        val successes = counts.bestCount + counts.goodCount
        val failures = counts.wrongLimitCount + counts.timeoutCount + counts.giveUpCount
        // 집계에 포함된 다섯 가지 최종 결과만 비율의 분모로 사용한다.
        val total = successes + failures
        QuizStatisticsResponse(
            quizId = counts.quizId,
            difficulty = counts.difficulty,
            issuedCount = counts.issuedCount,
            bestCount = counts.bestCount,
            goodCount = counts.goodCount,
            wrongLimitCount = counts.wrongLimitCount,
            timeoutCount = counts.timeoutCount,
            giveUpCount = counts.giveUpCount,
            successRate = percentage(successes, total),
            failureRate = percentage(failures, total),
        )
    }
}
