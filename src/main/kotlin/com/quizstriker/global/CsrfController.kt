package com.quizstriker.global

import io.swagger.v3.oas.annotations.Parameter
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class CsrfController {
    @GetMapping("/api/csrf")
    fun csrf(@Parameter(hidden = true) token: CsrfToken) = CsrfResponse(token.headerName, token.token)

    data class CsrfResponse(val headerName: String, val token: String)
}
