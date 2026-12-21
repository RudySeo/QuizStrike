package com.quizstriker.match.domain

import com.quizstriker.quiz.domain.Quiz
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.LocalDateTime

@Entity
@Table(
    name = "match_quizzes",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_match_quiz_original", columnNames = ["match_id", "quiz_id"]),
    ],
    indexes = [Index(name = "ix_match_quiz_board_position", columnList = "match_id, board_position, id")],
)
class MatchQuiz(match: Match, quiz: Quiz, boardPosition: Int) {
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
        protected set

    @field:ManyToOne(fetch = FetchType.LAZY, optional = false)
    @field:JoinColumn(name = "match_id", nullable = false)
    var match: Match = match
        protected set

    @field:ManyToOne(fetch = FetchType.LAZY, optional = false)
    @field:JoinColumn(name = "quiz_id", nullable = false)
    var quiz: Quiz = quiz
        protected set

    @field:Column(name = "board_position", nullable = false)
    var boardPosition: Int = boardPosition
        protected set

    @field:Enumerated(EnumType.STRING)
    @field:Column(nullable = false)
    var status: MatchQuizStatus = MatchQuizStatus.OPEN
        protected set

    var solvedAt: LocalDateTime? = null
        protected set

    init {
        require(boardPosition in 1..match.quizCount.count) { "Board position is outside the match board." }
    }

    fun markSolved(solvedAt: LocalDateTime) {
        check(status == MatchQuizStatus.OPEN) { "Only an open match quiz can be solved." }
        this.solvedAt = solvedAt
        status = MatchQuizStatus.SOLVED
    }

    // 조건부 UPDATE가 성공한 시점의 서버 시간을 같은 트랜잭션에서 기록한다.
    fun recordSolvedAt(solvedAt: LocalDateTime) {
        check(status == MatchQuizStatus.SOLVED && this.solvedAt == null) { "Only a newly solved match quiz can record its solved time." }
        this.solvedAt = solvedAt
    }

    fun markUnsolved() {
        check(status == MatchQuizStatus.OPEN) { "Only an open match quiz can become unsolved." }
        status = MatchQuizStatus.UNSOLVED
    }
}
