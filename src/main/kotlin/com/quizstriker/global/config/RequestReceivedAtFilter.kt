package com.quizstriker.global.config

import com.quizstriker.match.service.PendingQuizAnswers
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.time.Clock

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestReceivedAtFilter(
    private val clock: Clock,
    private val pendingAnswers: PendingQuizAnswers,
) : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, filterChain: FilterChain) {
        val path = request.servletPath + request.pathInfo.orEmpty()
        val answerPath = if (request.method == "POST") ANSWER_PATH.matchEntire(path) else null
        val matchId = answerPath?.groupValues?.get(1)?.toLongOrNull()
        val resultId = answerPath?.groupValues?.get(2)?.toLongOrNull()
        val hasAuthCookie = request.cookies?.any { it.name == SecurityConfig.AUTH_COOKIE && it.value.isNotBlank() } == true
        val pending = if (matchId != null && resultId != null && hasAuthCookie) {
            pendingAnswers.register(matchId, resultId)
        } else {
            null
        }
        request.setAttribute(RECEIVED_AT_ATTRIBUTE, pending?.receivedAt ?: clock.instant())
        try {
            filterChain.doFilter(request, response)
        } finally {
            // 동기 MVC 요청에서는 서비스 트랜잭션이 끝난 뒤 필터 체인이 반환된다.
            if (pending != null) pendingAnswers.remove(pending)
        }
    }

    companion object {
        private val ANSWER_PATH = Regex("/api/matches/([+-]?[0-9]+)/quiz-results/([+-]?[0-9]+)/answers")
        const val RECEIVED_AT_ATTRIBUTE = "quizstriker.receivedAt"
    }
}
