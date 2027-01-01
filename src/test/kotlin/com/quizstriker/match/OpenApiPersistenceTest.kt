package com.quizstriker.match

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.test.context.TestPropertySource

@TestPropertySource(properties = ["springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true"])
class OpenApiPersistenceTest : GameplayApiTestSupport() {
    @Test
    fun `공개 문서에서 JWT 쿠키와 CSRF 헤더가 필요한 요청을 확인한다`() {
        val anonymous = Guest(browser(), -1, "")
        val ui = get(anonymous, "/swagger-ui/index.html")
        assertEquals(200, ui.statusCode())
        assertTrue(ui.body().contains("Swagger UI"))
        assertEquals(200, get(anonymous, "/v3/api-docs/swagger-config").statusCode())

        val response = get(anonymous, "/v3/api-docs")
        assertEquals(200, response.statusCode(), response.body())
        val api = json(response)
        val schemes = api.get("components").get("securitySchemes")
        assertEquals("QUIZSTRIKE_ACCESS", schemes.get("cookieAuth").get("name").asString())
        assertEquals("X-XSRF-TOKEN", schemes.get("csrfHeader").get("name").asString())
        val paths = api.get("paths")
        val login = paths.get("/api/players/login").get("post").get("security").get(0)
        assertTrue(login.has("csrfHeader"))
        assertFalse(login.has("cookieAuth"))
        val logout = paths.get("/api/players/logout").get("post").get("security").get(0)
        assertTrue(logout.has("csrfHeader"))
        assertFalse(logout.has("cookieAuth"))
        val waiting = paths.get("/api/matches/waiting").get("get")
        assertFalse(waiting.has("security"))
        val create = paths.get("/api/matches").get("post").get("security").get(0)
        assertTrue(create.has("cookieAuth"))
        assertTrue(create.has("csrfHeader"))
        val state = paths.get("/api/matches/{matchId}/state").get("get")
        assertEquals(listOf("matchId"), state.get("parameters")?.toList()?.map { it.get("name").asString() }, state.toString())

        assertEquals(401, get(anonymous, "/api/players/me").statusCode())
        val player = reconnect(register())
        assertEquals(200, get(player, "/api/players/me").statusCode())
        createMatch(player)
    }
}
