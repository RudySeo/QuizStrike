package com.quizstriker.match.service

import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.repository.QuizResultRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneOffset

@Component
@EnableScheduling
@ConditionalOnProperty(name = ["quizstriker.timeout.scheduling-enabled"], matchIfMissing = true)
class QuizTimeoutScheduler(
    private val results: QuizResultRepository,
    private val quizPlay: QuizPlayService,
    private val clock: Clock,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = 1000)
    fun expireDueResults() {
        val startedBefore = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).minusSeconds(QuizResult.DURATION_SECONDS)
        results.findTimeoutCandidates(startedBefore).forEach { candidate ->
            try {
                quizPlay.expire(candidate)
            } catch (exception: RuntimeException) {
                logger.warn("Could not expire quiz result {}", candidate.resultId, exception)
            }
        }
    }
}
