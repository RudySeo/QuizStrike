package com.quizstriker.match.service

import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.MatchStatus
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
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import org.springframework.context.ApplicationEventPublisher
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
    private val entityManager: EntityManager,
    private val pendingAnswers: PendingQuizAnswers,
    private val events: ApplicationEventPublisher,
) {
    /**
     * 현재 보드에서 선택 가능한 문제의 풀이를 시작하거나, 같은 문제에서 진행 중인 풀이를 반환한다.
     *
     * @param playerId 인증된 JWT로 식별한 요청자
     * @param matchId 참가 중인 게임방 ID
     * @param matchQuizId 보드에서 선택한 출제 문제 ID
     */
    @Transactional
    fun select(playerId: Long, matchId: Long, matchQuizId: Long): QuizSelectionResponse {
        // Match 공유 락은 종료 및 교체와의 경합을 제어한다.
        val match = matches.findByIdForShare(matchId) ?: throw MatchNotFoundException()
        // 요청자의 참가 기록을 잠가 다른 문제를 동시에 선택하지 못하게 한다.
        val participant = participants.findByMatchAndPlayerForUpdate(matchId, playerId)
            ?: throw MatchParticipantAccessException()
        // 선택이 완료되기 전에 같은 출제 문제가 SOLVED로 변경되지 않도록 공유 락을 획득한다.
        val quiz = matchQuizzes.findByIdAndMatchIdForShare(matchQuizId, matchId) ?: throw MatchQuizNotFoundException()
        // 참가 기록 PK는 해당 게임의 개별 풀이를 식별하는 데 사용한다.
        val participantId = requireNotNull(participant.id)
        // 필요한 락을 모두 획득한 뒤 이전 풀이를 조회해 최신 커밋 상태의 스냅샷을 사용한다.
        val previous = results.findByMatchQuiz_IdAndMatchParticipant_Id(matchQuizId, participantId)
        // 실제 선택을 처리하는 서버 시각을 풀이 시작 시각으로 사용한다.
        val now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
        if (!match.acceptsPlayAt(now)) {
            throw MatchPlayUnavailableException()
        }
        // 게임 전체 제출 마감은 개인 풀이 제한 시간보다 먼저 도래할 수 있다.
        val deadline = requireNotNull(match.submissionDeadline())

        if (previous != null) {
            if (!previous.isSolvingAt(now)) {
                throw QuizSelectionConflictException("This quiz has already been attempted.")
            }
            return previous.toSelectionResponse(deadline)
        }
        // 교체 이력을 유지하므로 같은 보드 위치의 최신 출제 문제인지를 확인한다.
        val current = matchQuizzes.findFirstByMatch_IdAndBoardPositionOrderByIdDesc(matchId, quiz.boardPosition)
        if (quiz.status != MatchQuizStatus.OPEN || current?.id != quiz.id) {
            throw QuizSelectionConflictException("This quiz is no longer available for selection.")
        }
        val active = results.findByMatchParticipant_IdAndResultType(participantId, QuizResultType.SOLVING)
        if (active != null && (now.isBefore(active.expiresAt()) || !expireIfDue(active, deadline))) {
            throw QuizSelectionConflictException("Player is already solving a quiz.")
        }

        return results.save(QuizResult(quiz, participant, now)).toSelectionResponse(deadline)
    }

    /**
     * 제출자의 풀이를 채점하고, 같은 시도의 재전송으로 오답 횟수나 점수가 중복 반영되지 않게 한다.
     *
     * @param playerId 인증된 JWT로 식별한 답변 제출자
     * @param matchId 제출 대상 게임방 ID
     * @param resultId 제출자의 개별 풀이 ID
     * @param attemptNo 재전송을 구분하는 답변 시도 번호
     * @param answer 클라이언트가 제출한 답변
     * @param receivedAt 락 대기 이전에 서버가 기록한 요청 수신 시각
     */
    @Transactional
    fun submit(playerId: Long, matchId: Long, resultId: Long, attemptNo: Int, answer: String, receivedAt: Instant): QuizAnswerResponse {
        if (attemptNo !in 1..QuizResult.MAX_ATTEMPTS || answer.isBlank()) {
            throw InvalidQuizSubmissionException("A non-blank answer and an attempt number from 1 to 3 are required.")
        }
        // 게임 상태를 공유 락으로 보호해 서로 다른 문제의 답변 처리는 병렬로 진행할 수 있다.
        val match = matches.findByIdForShare(matchId) ?: throw MatchNotFoundException()
        // 같은 참가자의 시도 번호, 오답 횟수 및 누적 점수는 참가자 행 락으로 보호한다.
        val participant = participants.findByMatchAndPlayerForUpdate(matchId, playerId)
            ?: throw MatchParticipantAccessException()
        // 두 락을 획득한 뒤 제출 대상 풀이의 최신 상태를 조회한다.
        val result = results.findByIdAndMatchQuiz_Match_Id(resultId, matchId) ?: throw QuizResultNotFoundException()
        if (result.matchParticipant.id != participant.id) {
            throw MatchParticipantAccessException()
        }
        if (result.hasProcessedAttempt(attemptNo)) {
            return result.toAnswerResponse(attemptNo, result.wasCorrectAttempt(attemptNo), replayed = true)
        }
        if (attemptNo != result.nextAttemptNo()) {
            throw QuizSubmissionConflictException("This is not the next available answer attempt.")
        }
        // 서버 수신 시각을 UTC로 변환해 락 대기 시간의 영향을 받지 않는 마감 기준으로 사용한다.
        val submittedAt = LocalDateTime.ofInstant(receivedAt, ZoneOffset.UTC)
        if (!match.acceptsPlayAt(submittedAt)) {
            throw MatchPlayUnavailableException()
        }
        if (!result.isSolvingAt(submittedAt) || result.matchQuiz.status == MatchQuizStatus.UNSOLVED) {
            throw QuizSubmissionConflictException("This quiz is no longer available for answering.")
        }
        // 공식 정답과 제출 답변을 동일한 정규화 기준으로 비교한 결과다.
        val correct = result.matchQuiz.quiz.matchesAnswer(answer)
        if (correct) {
            completeCorrectAnswer(result, participant)
        } else {
            result.recordWrongAnswer()
            if (result.resultType == QuizResultType.WRONG_LIMIT) publishFailure(result)
        }
        return result.toAnswerResponse(attemptNo, correct, replayed = false)
    }

    @Transactional
    fun giveUp(playerId: Long, matchId: Long, resultId: Long): QuizResultType {
        val match = matches.findByIdForShare(matchId) ?: throw MatchNotFoundException()
        val participant = participants.findByMatchAndPlayerForUpdate(matchId, playerId)
            ?: throw MatchParticipantAccessException()
        val result = results.findByIdAndMatchQuiz_Match_Id(resultId, matchId) ?: throw QuizResultNotFoundException()
        if (result.matchParticipant.id != participant.id) {
            throw MatchParticipantAccessException()
        }
        if (result.resultType == QuizResultType.GIVE_UP || result.resultType == QuizResultType.TIMEOUT) {
            return result.resultType
        }
        val now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
        if (!match.acceptsPlayAt(now)) {
            throw MatchPlayUnavailableException()
        }
        val deadline = requireNotNull(match.submissionDeadline())
        if (expireIfDue(result, deadline)) return result.resultType
        if (!result.isSolvingAt(now)) {
            throw QuizSubmissionConflictException("This quiz is no longer available to give up.")
        }
        result.giveUp()
        publishFailure(result)
        return result.resultType
    }

    @Transactional
    fun expire(candidate: QuizResultRepository.TimeoutCandidate) {
        val match = matches.findByIdForShare(candidate.matchId) ?: return
        if (match.status != MatchStatus.RUNNING) return
        val participant = participants.findByMatchAndPlayerForUpdate(candidate.matchId, candidate.playerId) ?: return
        val result = results.findByIdAndMatchQuiz_Match_Id(candidate.resultId, candidate.matchId) ?: return
        if (result.matchParticipant.id == participant.id) {
            expireIfDue(result, requireNotNull(match.submissionDeadline()))
        }
    }

    private fun expireIfDue(result: QuizResult, matchDeadline: LocalDateTime): Boolean {
        if (result.resultType != QuizResultType.SOLVING || !result.expiresAt().isBefore(matchDeadline)) return false
        val cutoff = result.expiresAt().toInstant(ZoneOffset.UTC)
        if (!pendingAnswers.canExpire(requireNotNull(result.id), cutoff)) return false
        result.recordTimeout()
        publishFailure(result)
        return true
    }

    /**
     * BEST 또는 GOOD을 판정해 풀이 결과와 참가자 점수를 제출 트랜잭션에서 함께 반영한다.
     *
     * @param result 유효한 정답을 제출한 개별 풀이
     * @param participant 비관적 락을 획득한 점수 반영 대상 참가자
     */
    private fun completeCorrectAnswer(result: QuizResult, participant: MatchParticipant) {
        // 현재 보드 대신 이미 시작한 풀이에 연결된 원래 출제 문제를 사용한다.
        val matchQuiz = result.matchQuiz
        // OPEN 조건을 충족한 트랜잭션만 상태를 변경하고 BEST를 얻을 수 있다.
        val affectedRows = matchQuizzes.markSolvedIfOpen(requireNotNull(matchQuiz.id))
        check(affectedRows in 0..1) { "Unexpected number of updated match quizzes." }

        // 벌크 UPDATE는 영속성 컨텍스트를 갱신하지 않으므로 해당 Entity만 Locking Read로 새로 읽는다.
        // REPEATABLE_READ의 이전 스냅샷 대신 UPDATE 이후의 상태로 BEST와 GOOD을 판정한다.
        entityManager.refresh(matchQuiz, LockModeType.PESSIMISTIC_WRITE)
        // 변경된 행 수와 최신 문제 상태를 기준으로 성공 결과를 결정한다.
        val resultType = when {
            affectedRows == 1 -> {
                // 조건부 UPDATE의 락 대기가 끝난 뒤 서버 시각을 기록해 문제 교체 기준을 설정한다.
                val solvedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
                matchQuiz.recordSolvedAt(solvedAt)
                QuizResultType.BEST
            }
            matchQuiz.status == MatchQuizStatus.SOLVED -> QuizResultType.GOOD
            else -> throw QuizSubmissionConflictException("This quiz is no longer available for answering.")
        }
        // 난이도 기본 점수와 성공 유형으로 이번 풀이의 획득 점수를 계산한다.
        val baseScore = matchQuiz.quiz.difficulty.baseScore
        val earnedScore = if (resultType == QuizResultType.BEST) baseScore * 2 else baseScore
        result.recordSuccess(resultType, earnedScore)
        participant.addScore(earnedScore)
        if (resultType == QuizResultType.BEST) {
            events.publishEvent(
                QuizReplacementRequested(
                    requireNotNull(matchQuiz.match.id),
                    requireNotNull(matchQuiz.id),
                    QuizReplacementService.replacementTime(requireNotNull(matchQuiz.solvedAt)).toInstant(ZoneOffset.UTC),
                ),
            )
        }
    }

    private fun publishFailure(result: QuizResult) {
        events.publishEvent(
            QuizReplacementRequested(requireNotNull(result.matchQuiz.match.id), requireNotNull(result.matchQuiz.id)),
        )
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
