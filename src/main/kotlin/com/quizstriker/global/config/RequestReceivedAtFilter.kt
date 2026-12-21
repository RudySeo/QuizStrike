package com.quizstriker.global.config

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
class RequestReceivedAtFilter(private val clock: Clock) : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, filterChain: FilterChain) {
        request.setAttribute(RECEIVED_AT_ATTRIBUTE, clock.instant())
        filterChain.doFilter(request, response)
    }

    companion object {
        const val RECEIVED_AT_ATTRIBUTE = "quizstriker.receivedAt"
    }
}
