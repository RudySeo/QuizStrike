package com.quizstriker.match.service

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.TaskScheduler
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionalEventListener
import java.time.Instant

data class QuizReplacementRequested(val matchId: Long, val matchQuizId: Long, val runAt: Instant? = null)

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = ["quizstriker.replacement.events-enabled"], havingValue = "true", matchIfMissing = true)
class QuizReplacementSchedulingConfig {
    @Bean(defaultCandidate = false)
    fun quizReplacementScheduler(): ThreadPoolTaskScheduler =
        ThreadPoolTaskScheduler().apply {
            setThreadNamePrefix("quiz-replacement-")
            setRemoveOnCancelPolicy(true)
        }
}

@Component
@ConditionalOnProperty(name = ["quizstriker.replacement.events-enabled"], havingValue = "true", matchIfMissing = true)
class QuizReplacementEvents(
    @param:Qualifier("quizReplacementScheduler") private val scheduler: TaskScheduler,
    private val replacement: QuizReplacementService,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @TransactionalEventListener
    fun handle(request: QuizReplacementRequested) {
        try {
            scheduler.schedule(
                { replacement.replace(request.matchId, request.matchQuizId) },
                request.runAt ?: scheduler.clock.instant(),
            )
        } catch (exception: RuntimeException) {
            logger.error("Could not schedule replacement for match quiz {}", request.matchQuizId, exception)
        }
    }
}
