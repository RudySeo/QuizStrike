package com.quizstriker.global.config

import com.nimbusds.jose.jwk.source.ImmutableSecret
import jakarta.servlet.DispatcherType
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.ProviderManager
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationConverter
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository
import org.springframework.security.web.csrf.CookieCsrfTokenRepository
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.OrRequestMatcher
import java.time.Duration
import java.time.Instant
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@Configuration(proxyBeanMethods = false)
class SecurityConfig {
    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        decoder: NimbusJwtDecoder,
        @Value("\${quizstriker.auth.cookie-secure}") secureCookie: Boolean,
        @Value("\${springdoc.api-docs.enabled:false}") apiDocsEnabled: Boolean,
    ): SecurityFilterChain {
        val routes = PathPatternRequestMatcher.withDefaults()
        val publicRoutes = OrRequestMatcher(
            routes.matcher(HttpMethod.GET, "/api/health"),
            routes.matcher(HttpMethod.GET, "/api/matches"),
            routes.matcher(HttpMethod.GET, "/api/matches/waiting"),
            routes.matcher(HttpMethod.GET, "/api/csrf"),
            routes.matcher(HttpMethod.POST, "/api/players"),
            routes.matcher(HttpMethod.POST, "/api/players/login"),
            // CSRF 검증을 통과한 로그아웃은 이미 만료된 인증 쿠키도 지울 수 있다.
            routes.matcher(HttpMethod.POST, "/api/players/logout"),
        )
        val csrfCookies = CookieCsrfTokenRepository().apply {
            setCookieCustomizer { cookie -> cookie.path("/").secure(secureCookie).sameSite("Lax") }
        }
        val unauthorized = HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)
        val tokenConverter = BearerTokenAuthenticationConverter().apply {
            setBearerTokenResolver { request ->
                if (publicRoutes.matches(request)) null
                else request.cookies?.firstOrNull { it.name == AUTH_COOKIE }?.value
            }
        }
        val authentication = BearerTokenAuthenticationFilter(
            ProviderManager(JwtAuthenticationProvider(decoder)),
            tokenConverter,
        ).apply { setAuthenticationEntryPoint(unauthorized) }

        // 브라우저가 JWT 쿠키를 자동 전송하므로 인증된 쓰기 요청에도 CSRF 검증을 적용한다.
        return http
            .sessionManagement { it.disable() }
            .securityContext { it.securityContextRepository(RequestAttributeSecurityContextRepository()) }
            .requestCache { it.disable() }
            .logout { it.disable() }
            .csrf { it.csrfTokenRepository(csrfCookies) }
            .exceptionHandling { it.authenticationEntryPoint(unauthorized) }
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                    .requestMatchers(publicRoutes).permitAll()
                if (apiDocsEnabled) {
                    // 테스트 문서와 UI 리소스만 공개하고 게임 API는 기존 인증 규칙을 적용한다.
                    it.requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/v3/api-docs.yaml")
                        .permitAll()
                }
                it.anyRequest().authenticated()
            }
            .addFilterAt(authentication, BearerTokenAuthenticationFilter::class.java)
            .build()
    }

    @Bean
    fun passwordEncoder(): PasswordEncoder = Pbkdf2PasswordEncoder(
        "",
        16,
        600_000,
        Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256,
    )

    @Bean
    fun jwtKey(@Value("\${quizstriker.auth.signing-key}") base64Key: String): SecretKey {
        val key = Base64.getDecoder().decode(base64Key)
        require(key.size >= 32) { "JWT signing key must contain at least 32 bytes." }
        return SecretKeySpec(key, "HmacSHA256")
    }

    @Bean
    fun jwtEncoder(key: SecretKey): NimbusJwtEncoder = NimbusJwtEncoder(ImmutableSecret(key))

    @Bean
    fun jwtDecoder(key: SecretKey): NimbusJwtDecoder =
        NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build().apply {
            setJwtValidator(
                DelegatingOAuth2TokenValidator(
                    JwtIssuerValidator(AUTH_ISSUER),
                    JwtTimestampValidator(Duration.ZERO),
                    OAuth2TokenValidator<Jwt> { token ->
                        val expiration = token.expiresAt
                        if (token.subject?.toLongOrNull()?.let { it > 0 } == true &&
                            expiration != null && Instant.now().isBefore(expiration)
                        ) {
                            OAuth2TokenValidatorResult.success()
                        } else {
                            OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token"))
                        }
                    },
                ),
            )
        }

    companion object {
        const val AUTH_COOKIE = "QUIZSTRIKE_ACCESS"
        const val AUTH_ISSUER = "quizstrike"
    }
}
