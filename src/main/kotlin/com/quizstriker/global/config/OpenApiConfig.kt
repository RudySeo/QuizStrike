package com.quizstriker.global.config

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.PathItem.HttpMethod
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springdoc.core.customizers.OpenApiCustomizer
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = ["springdoc.api-docs.enabled"], havingValue = "true")
class OpenApiConfig {
    @Bean
    fun quizStrikerOpenApi(): OpenAPI = OpenAPI()
        .info(Info().title("QuizStriker API"))
        .components(
            Components()
                .addSecuritySchemes(
                    COOKIE_AUTH,
                    SecurityScheme().type(SecurityScheme.Type.APIKEY).name(SecurityConfig.AUTH_COOKIE)
                        .`in`(SecurityScheme.In.COOKIE)
                        .description("회원가입 또는 로그인 응답의 HttpOnly 쿠키를 브라우저가 자동으로 전송합니다."),
                )
                .addSecuritySchemes(
                    CSRF_HEADER,
                    SecurityScheme().type(SecurityScheme.Type.APIKEY).name("X-XSRF-TOKEN")
                        .`in`(SecurityScheme.In.HEADER)
                        .description("GET /api/csrf 응답의 token 값을 입력합니다. 로그인 또는 가입 뒤 다시 조회합니다."),
                ),
        )

    @Bean
    fun documentAuthentication(): OpenApiCustomizer = OpenApiCustomizer { api ->
        api.paths.forEach { (path, item) ->
            item.readOperationsMap().forEach { (method, operation) ->
                val requirement = SecurityRequirement()
                if ((method to path) !in publicOperations) requirement.addList(COOKIE_AUTH)
                if (method !in safeMethods) requirement.addList(CSRF_HEADER)
                if (requirement.isNotEmpty()) operation.addSecurityItem(requirement)
            }
        }
    }

    companion object {
        private const val COOKIE_AUTH = "cookieAuth"
        private const val CSRF_HEADER = "csrfHeader"
        private val safeMethods = setOf(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS, HttpMethod.TRACE)
        private val publicOperations = setOf(
            HttpMethod.GET to "/api/health",
            HttpMethod.GET to "/api/matches",
            HttpMethod.GET to "/api/matches/waiting",
            HttpMethod.GET to "/api/csrf",
            HttpMethod.POST to "/api/players",
            HttpMethod.POST to "/api/players/login",
            HttpMethod.POST to "/api/players/logout",
        )
    }
}
