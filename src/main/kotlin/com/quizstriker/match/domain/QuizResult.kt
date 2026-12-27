package com.quizstriker.match.domain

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
import jakarta.persistence.UniqueConstraint
import java.time.LocalDateTime

@Entity
@Table(
    name = "quiz_results",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_quiz_result_quiz_participant",
            columnNames = ["match_quiz_id", "match_participant_id"],
        ),
    ],
)
class QuizResult(matchQuiz: MatchQuiz, matchParticipant: MatchParticipant, startedAt: LocalDateTime) {
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
        protected set

    @field:ManyToOne(fetch = FetchType.LAZY, optional = false)
    @field:JoinColumn(name = "match_quiz_id", nullable = false)
    var matchQuiz: MatchQuiz = matchQuiz
        protected set

    @field:ManyToOne(fetch = FetchType.LAZY, optional = false)
    @field:JoinColumn(name = "match_participant_id", nullable = false)
    var matchParticipant: MatchParticipant = matchParticipant
        protected set

    @field:Column(nullable = false)
    var wrongCount: Int = 0
        protected set

    @field:Enumerated(EnumType.STRING)
    @field:Column(nullable = false)
    var resultType: QuizResultType = QuizResultType.SOLVING
        protected set

    @field:Column(nullable = false)
    var earnedScore: Int = 0
        protected set

    @field:Column(nullable = false)
    var startedAt: LocalDateTime = startedAt
        protected set

    init {
        val quizMatch = matchQuiz.match
        val participantMatch = matchParticipant.match
        val quizMatchId = quizMatch.id
        require(quizMatch === participantMatch || (quizMatchId != null && quizMatchId == participantMatch.id)) {
            "Quiz and participant must belong to the same match."
        }
    }

    fun expiresAt(): LocalDateTime = startedAt.plusSeconds(DURATION_SECONDS)

    fun isSolvingAt(time: LocalDateTime): Boolean =
        resultType == QuizResultType.SOLVING && !time.isBefore(startedAt) && time.isBefore(expiresAt())

    fun nextAttemptNo(): Int? = if (resultType == QuizResultType.SOLVING) wrongCount + 1 else null

    fun wasCorrectAttempt(attemptNo: Int): Boolean =
        (resultType == QuizResultType.BEST || resultType == QuizResultType.GOOD) && attemptNo == wrongCount + 1

    fun hasProcessedAttempt(attemptNo: Int): Boolean =
        attemptNo in 1..wrongCount || wasCorrectAttempt(attemptNo)

    fun recordTimeout() {
        check(resultType == QuizResultType.SOLVING)
        resultType = QuizResultType.TIMEOUT
    }

    fun giveUp() {
        check(resultType == QuizResultType.SOLVING)
        resultType = QuizResultType.GIVE_UP
    }

    fun recordWrongAnswer() {
        check(resultType == QuizResultType.SOLVING && wrongCount < MAX_ATTEMPTS) { "No answer attempts remain." }
        wrongCount++
        if (wrongCount == MAX_ATTEMPTS) {
            resultType = QuizResultType.WRONG_LIMIT
        }
    }

    fun recordSuccess(type: QuizResultType, score: Int) {
        check(resultType == QuizResultType.SOLVING && wrongCount < MAX_ATTEMPTS) { "No answer attempts remain." }
        require(type == QuizResultType.BEST || type == QuizResultType.GOOD) { "A successful result must be BEST or GOOD." }
        require(score > 0) { "A successful result must earn points." }
        resultType = type
        earnedScore = score
    }

    companion object {
        const val DURATION_SECONDS = 30L
        const val MAX_ATTEMPTS = 3
    }
}
