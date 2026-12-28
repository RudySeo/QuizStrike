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

data class MatchFinishRequested(val matchId: Long, val deadline: Instant)

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = ["quizstriker.finish.events-enabled"], matchIfMissing = true)
class MatchFinishSchedulingConfig {
    @Bean(defaultCandidate = false)
    fun matchFinishScheduler(): ThreadPoolTaskScheduler =
        ThreadPoolTaskScheduler().apply { setThreadNamePrefix("match-finish-") }
}

@Component
@ConditionalOnProperty(name = ["quizstriker.finish.events-enabled"], matchIfMissing = true)
class MatchFinishEvents(
    @param:Qualifier("matchFinishScheduler") private val scheduler: TaskScheduler,
    private val finishService: MatchFinishService,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @TransactionalEventListener
    fun handle(request: MatchFinishRequested) {
        schedule(request.matchId, request.deadline)
    }

    private fun schedule(matchId: Long, runAt: Instant) {
        try {
            scheduler.schedule(
                { finishService.finish(matchId)?.let { schedule(matchId, it) } },
                runAt,
            )
        } catch (exception: RuntimeException) {
            logger.error("Could not schedule finish for match {}", matchId, exception)
        }
    }
}
