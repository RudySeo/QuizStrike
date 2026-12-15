package com.quizstriker.match.domain

import com.quizstriker.player.domain.Player
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.CreationTimestamp
import java.time.LocalDateTime

@Entity
@Table(
    name = "match_participants",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_match_participant_player", columnNames = ["match_id", "player_id"]),
    ],
)
open class MatchParticipant(match: Match, player: Player) {
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    open var id: Long? = null
        protected set

    @field:ManyToOne(fetch = FetchType.LAZY, optional = false)
    @field:JoinColumn(name = "match_id", nullable = false)
    open var match: Match = match
        protected set

    @field:ManyToOne(fetch = FetchType.LAZY, optional = false)
    @field:JoinColumn(name = "player_id", nullable = false)
    open var player: Player = player
        protected set

    @field:Column(nullable = false)
    open var score: Int = 0
        protected set

    @field:CreationTimestamp
    @field:Column(nullable = false, updatable = false)
    open lateinit var createdAt: LocalDateTime
        protected set

    open fun addScore(points: Int) {
        require(points >= 0) { "Score increment must not be negative." }
        score = Math.addExact(score, points)
    }
}
