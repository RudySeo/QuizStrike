package com.quizstriker.match.service

import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Instant

/** 단일 서버에서 답변 수신 시각 기록과 개인 타임아웃 판정의 순서를 조정한다. */
@Component
class PendingQuizAnswers(private val clock: Clock) {
    class Receipt(val matchId: Long, val resultId: Long, val receivedAt: Instant)

    private val active = mutableMapOf<Long, MutableSet<Receipt>>()

    @Synchronized
    fun register(matchId: Long, resultId: Long): Receipt {
        val receipt = Receipt(matchId, resultId, clock.instant())
        active.getOrPut(resultId) { mutableSetOf() }.add(receipt)
        return receipt
    }

    @Synchronized
    fun remove(receipt: Receipt) {
        val receipts = active.getValue(receipt.resultId)
        receipts.remove(receipt)
        if (receipts.isEmpty()) active.remove(receipt.resultId)
    }

    @Synchronized
    fun canExpire(resultId: Long, cutoff: Instant): Boolean =
        !clock.instant().isBefore(cutoff) && active[resultId].orEmpty().none { it.receivedAt.isBefore(cutoff) }

    @Synchronized
    fun canFinish(matchId: Long, solvingIds: Set<Long>, cutoff: Instant): Boolean =
        !clock.instant().isBefore(cutoff) && solvingIds.none { resultId ->
            active[resultId].orEmpty().any { it.matchId == matchId && it.receivedAt.isBefore(cutoff) }
        }
}
