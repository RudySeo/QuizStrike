package com.quizstriker.player.repository

import com.quizstriker.player.domain.Player
import org.springframework.data.jpa.repository.JpaRepository

interface PlayerRepository : JpaRepository<Player, Long>
