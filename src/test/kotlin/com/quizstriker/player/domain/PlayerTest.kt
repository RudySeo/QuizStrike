package com.quizstriker.player.domain

import com.quizstriker.testing.testPlayer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PlayerTest {
    @Test
    fun `accepts a nickname of 50 characters`() {
        val nickname = "가".repeat(50)

        assertEquals(nickname, testPlayer(nickname).nickname)
    }

    @Test
    fun `rejects a blank nickname`() {
        assertThrows<IllegalArgumentException> { testPlayer(" ") }
    }

    @Test
    fun `rejects a nickname longer than 50 characters`() {
        assertThrows<IllegalArgumentException> { testPlayer("가".repeat(51)) }
    }
}
