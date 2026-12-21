package com.quizstriker.match.domain

import com.quizstriker.player.domain.Player
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import java.time.LocalDateTime

@Entity
@Table(name = "matches")
class Match(
    hostPlayer: Player,
    maxPlayers: MaxPlayers,
    quizCount: QuizCount,
) {
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
        protected set

    @field:ManyToOne(fetch = FetchType.LAZY, optional = false)
    @field:JoinColumn(name = "host_player_id", nullable = false)
    var hostPlayer: Player = hostPlayer
        protected set

    @field:Enumerated(EnumType.STRING)
    @field:Column(nullable = false)
    var maxPlayers: MaxPlayers = maxPlayers
        protected set

    @field:Enumerated(EnumType.STRING)
    @field:Column(nullable = false)
    var quizCount: QuizCount = quizCount
        protected set

    @field:Enumerated(EnumType.STRING)
    @field:Column(nullable = false)
    var status: MatchStatus = MatchStatus.WAITING
        protected set

    var startedAt: LocalDateTime? = null
        protected set

    var endedAt: LocalDateTime? = null
        protected set

    @field:CreationTimestamp
    @field:Column(nullable = false, updatable = false)
    lateinit var createdAt: LocalDateTime
        protected set

    fun changeHost(newHost: Player) {
        check(status == MatchStatus.WAITING) { "Only a waiting match can change its host." }
        hostPlayer = newHost
    }

    fun start(startedAt: LocalDateTime) {
        check(status == MatchStatus.WAITING) { "Only a waiting match can be started." }
        this.startedAt = startedAt
        status = MatchStatus.RUNNING
    }

    fun submissionDeadline(): LocalDateTime? = startedAt?.plusSeconds(DURATION_SECONDS)

    fun acceptsPlayAt(time: LocalDateTime): Boolean {
        val start = startedAt ?: return false
        return status == MatchStatus.RUNNING && !time.isBefore(start) && time.isBefore(start.plusSeconds(DURATION_SECONDS))
    }

    fun finish(endedAt: LocalDateTime) {
        check(status == MatchStatus.RUNNING) { "Only a running match can be finished." }
        val matchStartedAt = checkNotNull(startedAt)
        require(!endedAt.isBefore(matchStartedAt)) { "A match cannot finish before it started." }
        this.endedAt = endedAt
        status = MatchStatus.FINISHED
    }

    companion object {
        const val DURATION_SECONDS = 180L
    }
}
