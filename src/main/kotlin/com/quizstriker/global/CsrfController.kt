package com.quizstriker.global

import org.springframework.security.web.csrf.CsrfToken
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class CsrfController {
    @GetMapping("/api/csrf")
    fun csrf(token: CsrfToken) = CsrfResponse(token.headerName, token.token)

    data class CsrfResponse(val headerName: String, val token: String)
}
