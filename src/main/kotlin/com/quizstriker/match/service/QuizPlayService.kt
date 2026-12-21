package com.quizstriker.match.service

import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.dto.QuizAnswerResponse
import com.quizstriker.match.dto.QuizSelectionResponse
import com.quizstriker.match.exception.MatchNotFoundException
import com.quizstriker.match.exception.MatchParticipantAccessException
import com.quizstriker.match.exception.MatchPlayUnavailableException
import com.quizstriker.match.exception.MatchQuizNotFoundException
import com.quizstriker.match.exception.InvalidQuizSubmissionException
import com.quizstriker.match.exception.QuizResultNotFoundException
import com.quizstriker.match.exception.QuizSelectionConflictException
import com.quizstriker.match.exception.QuizSubmissionConflictException
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchQuizRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.repository.QuizResultRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@Service
class QuizPlayService(
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val matchQuizzes: MatchQuizRepository,
    private val results: QuizResultRepository,
    private val clock: Clock,
) {
    @Transactional
    fun select(playerId: Long, matchId: Long, matchQuizId: Long): QuizSelectionResponse {
        val match = matches.findByIdForUpdate(matchId) ?: throw MatchNotFoundException()
        val participant = participants.findByMatch_IdAndPlayer_Id(matchId, playerId)
            ?: throw MatchParticipantAccessException()
        val quiz = matchQuizzes.findByIdAndMatch_Id(matchQuizId, matchId) ?: throw MatchQuizNotFoundException()
        val participantId = requireNotNull(participant.id)
        val previous = results.findByMatchQuiz_IdAndMatchParticipant_Id(matchQuizId, participantId)
        val now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
        if (!match.acceptsPlayAt(now)) {
            throw MatchPlayUnavailableException()
        }
        val deadline = requireNotNull(match.submissionDeadline())

        if (previous != null) {
            if (!previous.isSolvingAt(now)) {
                throw QuizSelectionConflictException("This quiz has already been attempted.")
            }
            return previous.toSelectionResponse(deadline)
        }
        val current = matchQuizzes.findFirstByMatch_IdAndBoardPositionOrderByIdDesc(matchId, quiz.boardPosition)
        if (quiz.status != MatchQuizStatus.OPEN || current?.id != quiz.id) {
            throw QuizSelectionConflictException("This quiz is no longer available for selection.")
        }
        if (results.existsByMatchParticipant_IdAndResultType(participantId, QuizResultType.SOLVING)) {
            throw QuizSelectionConflictException("Player is already solving a quiz.")
        }

        return results.save(QuizResult(quiz, participant, now)).toSelectionResponse(deadline)
    }

    @Transactional
    fun submit(playerId: Long, matchId: Long, resultId: Long, attemptNo: Int, answer: String, receivedAt: Instant): QuizAnswerResponse {
        if (attemptNo !in 1..QuizResult.MAX_ATTEMPTS || answer.isBlank()) {
            throw InvalidQuizSubmissionException("A non-blank answer and an attempt number from 1 to 3 are required.")
        }
        val match = matches.findByIdForUpdate(matchId) ?: throw MatchNotFoundException()
        val result = results.findByIdAndMatchQuiz_Match_Id(resultId, matchId) ?: throw QuizResultNotFoundException()
        if (result.matchParticipant.player.id != playerId || result.matchParticipant.match.id != matchId) {
            throw MatchParticipantAccessException()
        }
        if (result.hasProcessedAttempt(attemptNo)) {
            return result.toAnswerResponse(attemptNo, result.wasCorrectAttempt(attemptNo), replayed = true)
        }
        if (attemptNo != result.nextAttemptNo()) {
            throw QuizSubmissionConflictException("This is not the next available answer attempt.")
        }
        val submittedAt = LocalDateTime.ofInstant(receivedAt, ZoneOffset.UTC)
        if (!match.acceptsPlayAt(submittedAt)) {
            throw MatchPlayUnavailableException()
        }
        if (!result.isSolvingAt(submittedAt) || result.matchQuiz.status == MatchQuizStatus.UNSOLVED) {
            throw QuizSubmissionConflictException("This quiz is no longer available for answering.")
        }
        val correct = result.matchQuiz.quiz.matchesAnswer(answer)
        if (correct) {
            completeCorrectAnswer(result)
        } else {
            result.recordWrongAnswer()
        }
        return result.toAnswerResponse(attemptNo, correct, replayed = false)
    }

    private fun completeCorrectAnswer(result: QuizResult) {
        val matchQuiz = result.matchQuiz
        val resultType = when (matchQuiz.status) {
            MatchQuizStatus.OPEN -> {
                val solvedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
                matchQuiz.markSolved(solvedAt)
                QuizResultType.BEST
            }
            MatchQuizStatus.SOLVED -> QuizResultType.GOOD
            MatchQuizStatus.UNSOLVED -> throw QuizSubmissionConflictException("This quiz is no longer available for answering.")
        }
        val baseScore = matchQuiz.quiz.difficulty.baseScore
        val earnedScore = if (resultType == QuizResultType.BEST) baseScore * 2 else baseScore
        result.recordSuccess(resultType, earnedScore)
        result.matchParticipant.addScore(earnedScore)
    }

    private fun QuizResult.toAnswerResponse(attemptNo: Int, correct: Boolean, replayed: Boolean): QuizAnswerResponse =
        QuizAnswerResponse(
            quizResultId = requireNotNull(id),
            matchQuizId = requireNotNull(matchQuiz.id),
            attemptNo = attemptNo,
            correct = correct,
            replayed = replayed,
            resultType = resultType,
            wrongCount = wrongCount,
            earnedScore = earnedScore,
            nextAttemptNo = nextAttemptNo(),
        )

    private fun QuizResult.toSelectionResponse(matchDeadline: LocalDateTime): QuizSelectionResponse =
        QuizSelectionResponse(
            quizResultId = requireNotNull(id),
            matchQuizId = requireNotNull(matchQuiz.id),
            question = matchQuiz.quiz.question,
            difficulty = matchQuiz.quiz.difficulty,
            resultType = resultType,
            startedAt = startedAt.toInstant(ZoneOffset.UTC),
            expiresAt = minOf(expiresAt(), matchDeadline).toInstant(ZoneOffset.UTC),
            wrongCount = wrongCount,
            nextAttemptNo = requireNotNull(nextAttemptNo()),
        )
}
