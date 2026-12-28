package com.quizstriker.match.service

import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.dto.MatchBoardRow
import com.quizstriker.match.dto.MatchParticipantState
import com.quizstriker.match.dto.MatchRanking
import com.quizstriker.match.dto.toMatchRankings
import com.quizstriker.match.exception.MatchNotFoundException
import com.quizstriker.match.exception.MatchParticipantAccessException
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchQuizRepository
import com.quizstriker.match.repository.MatchRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.event.ContextClosedEvent
import org.springframework.context.event.EventListener
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.event.TransactionalEventListener
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap

data class MatchChanged(val matchId: Long)

@Configuration(proxyBeanMethods = false)
class MatchUpdateExecution {
    @Bean(defaultCandidate = false)
    fun matchUpdateExecutor(): ThreadPoolTaskExecutor =
        ThreadPoolTaskExecutor().apply {
            corePoolSize = 2
            maxPoolSize = 2
            setThreadNamePrefix("match-updates-")
        }
}

@Component
class MatchUpdates(
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val quizzes: MatchQuizRepository,
    private val clock: Clock,
    transactionManager: PlatformTransactionManager,
    @param:Qualifier("matchUpdateExecutor") private val executor: ThreadPoolTaskExecutor,
) {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val roomLocks = Array(32) { Any() }
    private val rooms = ConcurrentHashMap<Long, Room>()

    @Volatile
    private var closing = false
    private val committedRead = TransactionTemplate(transactionManager).apply {
        isReadOnly = true
        propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
        isolationLevel = TransactionDefinition.ISOLATION_REPEATABLE_READ
    }

    /** 구독을 등록한 뒤 ready를 보내 초기 상태 조회 이전의 변경도 수신할 수 있게 한다. */
    fun subscribe(matchId: Long, playerId: Long, expiresAt: Instant): SseEmitter = synchronized(lock(matchId)) {
        if (closing) throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE)
        val snapshot = snapshot(matchId) ?: throw MatchNotFoundException()
        if (snapshot.participants.none { it.playerId == playerId }) throw MatchParticipantAccessException()
        val remainingMillis = expiresAt.toEpochMilli() - Instant.now().toEpochMilli()
        val emitter = SseEmitter(remainingMillis.coerceIn(1, 60_000))
        val room = rooms.getOrPut(matchId) { Room(snapshot) }
        val subscription = Subscription(playerId, emitter)
        room.subscriptions.add(subscription)
        if (closing) {
            remove(matchId, subscription)
            throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE)
        }

        emitter.onCompletion { remove(matchId, subscription) }
        emitter.onTimeout { remove(matchId, subscription); emitter.complete() }
        emitter.onError { remove(matchId, subscription) }
        send(matchId, subscription, "ready", mapOf("matchId" to matchId))
        emitter
    }

    // 커밋 순서와 리스너 실행 순서가 달라도 DB의 최신 공개 상태만 읽어 오래된 값이 다시 전송되지 않게 한다.
    @TransactionalEventListener
    fun onChanged(change: MatchChanged) {
        if (rooms.containsKey(change.matchId)) {
            // DB 트랜잭션의 커넥션을 보유한 요청 스레드에서 SSE 전송이나 새 조회를 기다리지 않는다.
            executor.execute { notifyRoom(change.matchId) }
        }
    }

    private fun notifyRoom(matchId: Long) {
        synchronized(lock(matchId)) {
            val room = rooms[matchId] ?: return
            val current = snapshot(matchId)
            val allowed = current?.participants.orEmpty().mapTo(mutableSetOf()) { it.playerId }
            room.subscriptions.toList().filter { it.playerId !in allowed }.forEach {
                remove(matchId, it)
                it.emitter.complete()
            }
            if (current == null || room.subscriptions.isEmpty()) return

            val previous = room.snapshot
            room.snapshot = current
            broadcastChanges(matchId, room, previous, current)
        }
    }

    private fun broadcastChanges(matchId: Long, room: Room, previous: Snapshot, current: Snapshot) {
        fun emit(name: String, data: Any) {
            room.subscriptions.toList().forEach { send(matchId, it, name, data) }
        }

        val oldRoster = previous.participants.map { it.playerId }
        val newRoster = current.participants.map { it.playerId }
        if (previous.hostPlayerId != current.hostPlayerId || oldRoster != newRoster) {
            emit("participants-changed", Roster(current.hostPlayerId, current.participants))
        }
        if (previous.status != current.status && current.status == MatchStatus.RUNNING) {
            emit("match-started", Started(current.status, current.startedAt, current.endsAt, current.board))
        } else if (previous.status != current.status && current.status == MatchStatus.FINISHED) {
            emit("match-finished", Finished(current.status, current.endedAt, current.participants.toMatchRankings(), current.board))
        } else {
            val previousBoard = previous.board.associateBy { it.boardPosition }
            current.board.forEach { cell ->
                val before = previousBoard[cell.boardPosition]
                if (before != cell) {
                    emit(if (before?.matchQuizId == cell.matchQuizId) "quiz-state-changed" else "quiz-replaced", cell)
                }
            }
        }
        val oldScores = previous.participants.associate { it.playerId to it.score }
        current.participants.filter { oldScores[it.playerId]?.let { score -> score != it.score } == true }
            .forEach { emit("score-changed", Score(it.playerId, it.score)) }
    }

    // 참가자 전용 API의 DTO 대신 정답과 개별 풀이 정보가 구조상 없는 공개 행만 조회한다.
    private fun snapshot(matchId: Long): Snapshot? = committedRead.execute {
        val match = matches.findById(matchId).orElse(null) ?: return@execute null
        val now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
        val board = quizzes.findBoardRows(matchId, QuizResultType.SOLVING, now.minusSeconds(QuizResult.DURATION_SECONDS))
            .map { if (match.acceptsPlayAt(now)) it else it.copy(solvingCount = 0) }
        Snapshot(
            match.status,
            requireNotNull(match.hostPlayer.id),
            match.startedAt?.toInstant(ZoneOffset.UTC),
            match.submissionDeadline()?.toInstant(ZoneOffset.UTC),
            match.endedAt?.toInstant(ZoneOffset.UTC),
            participants.findParticipantStates(matchId),
            board,
        )
    }

    private fun send(matchId: Long, subscription: Subscription, name: String, data: Any) {
        try {
            subscription.emitter.send(SseEmitter.event().name(name).data(data))
        } catch (exception: IOException) {
            logger.debug("Match {} SSE connection closed", matchId, exception)
            remove(matchId, subscription)
        } catch (exception: IllegalStateException) {
            logger.debug("Match {} SSE connection could not send {}", matchId, name, exception)
            remove(matchId, subscription)
            subscription.emitter.completeWithError(exception)
        }
    }

    private fun remove(matchId: Long, subscription: Subscription) = synchronized(lock(matchId)) {
        val room = rooms[matchId] ?: return@synchronized
        room.subscriptions.remove(subscription)
        if (room.subscriptions.isEmpty()) rooms.remove(matchId)
    }

    // 열린 스트림을 먼저 닫아 서버 종료가 구독 만료 시각까지 기다리지 않게 한다.
    @EventListener(ContextClosedEvent::class)
    fun close() {
        closing = true
        rooms.keys.toList().forEach { matchId ->
            synchronized(lock(matchId)) {
                rooms.remove(matchId)?.subscriptions?.forEach { it.emitter.complete() }
            }
        }
    }

    private fun lock(matchId: Long): Any = roomLocks[Math.floorMod(matchId, roomLocks.size.toLong()).toInt()]

    private class Room(var snapshot: Snapshot, val subscriptions: MutableSet<Subscription> = mutableSetOf())
    private data class Subscription(val playerId: Long, val emitter: SseEmitter)
    private data class Snapshot(
        val status: MatchStatus,
        val hostPlayerId: Long,
        val startedAt: Instant?,
        val endsAt: Instant?,
        val endedAt: Instant?,
        val participants: List<MatchParticipantState>,
        val board: List<MatchBoardRow>,
    )

    private data class Roster(val hostPlayerId: Long, val participants: List<MatchParticipantState>)
    private data class Started(val status: MatchStatus, val startedAt: Instant?, val endsAt: Instant?, val board: List<MatchBoardRow>)
    private data class Finished(val status: MatchStatus, val endedAt: Instant?, val rankings: List<MatchRanking>, val board: List<MatchBoardRow>)
    private data class Score(val playerId: Long, val score: Int)
}
