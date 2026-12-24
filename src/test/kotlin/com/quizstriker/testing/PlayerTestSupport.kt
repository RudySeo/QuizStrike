package com.quizstriker.testing

import com.quizstriker.player.domain.Player
import org.junit.jupiter.api.Assertions.assertEquals
import tools.jackson.databind.json.JsonMapper
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.WeakHashMap

const val TEST_PASSWORD = "test-player-password"

fun testPlayer(nickname: String): Player = Player(nickname, "fixture-password-hash")

private val csrfMapper = JsonMapper.builder().build()
private val csrfTokens = WeakHashMap<HttpClient, CsrfHeader>()

fun HttpClient.sendWithCsrf(request: HttpRequest): HttpResponse<String> =
    send(addCsrf(request), HttpResponse.BodyHandlers.ofString())

fun HttpClient.sendWithCsrfAsync(request: HttpRequest) =
    sendAsync(addCsrf(request), HttpResponse.BodyHandlers.ofString())

private fun HttpClient.addCsrf(request: HttpRequest): HttpRequest {
    if (request.method() in setOf("GET", "HEAD", "OPTIONS", "TRACE")) return request

    val header = synchronized(csrfTokens) {
        csrfTokens.getOrPut(this) { fetchCsrfHeader(request) }
    }
    return HttpRequest.newBuilder(request) { _, _ -> true }
        .header(header.name, header.token)
        .build()
}

private fun HttpClient.fetchCsrfHeader(request: HttpRequest): CsrfHeader {
    val response = send(
        HttpRequest.newBuilder(request.uri().resolve("/api/csrf")).timeout(Duration.ofSeconds(15)).GET().build(),
        HttpResponse.BodyHandlers.ofString(),
    )
    assertEquals(200, response.statusCode(), response.body())
    val body = csrfMapper.readTree(response.body())
    return CsrfHeader(body.get("headerName").asString(), body.get("token").asString())
}

private data class CsrfHeader(val name: String, val token: String)
