package com.quizstriker.match.repository

import com.quizstriker.match.domain.MatchQuiz
import org.springframework.data.jpa.repository.JpaRepository

interface MatchQuizRepository : JpaRepository<MatchQuiz, Long> {
    fun findFirstByMatch_IdAndBoardPositionOrderByIdDesc(matchId: Long, boardPosition: Int): MatchQuiz?
}
