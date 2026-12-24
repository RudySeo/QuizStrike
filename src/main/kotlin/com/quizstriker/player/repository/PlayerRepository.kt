package com.quizstriker.player.repository

import com.quizstriker.player.domain.Player
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface PlayerRepository : JpaRepository<Player, Long> {
    fun findByNickname(nickname: String): Player?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select player from Player player where player.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): Player?
}
