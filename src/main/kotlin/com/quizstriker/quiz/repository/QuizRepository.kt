package com.quizstriker.quiz.repository

import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface QuizRepository : JpaRepository<Quiz, Long> {
    @Query("select q from Quiz q where q.difficulty = :difficulty order by function('rand')")
    fun findRandomByDifficulty(@Param("difficulty") difficulty: QuizDifficulty, pageable: Pageable): List<Quiz>

    @Query(
        """
        select q from Quiz q
        where q.difficulty = :difficulty
          and not exists (
              select mq.id from MatchQuiz mq where mq.match.id = :matchId and mq.quiz.id = q.id
          )
        order by function('rand')
        """,
    )
    fun findUnusedByDifficulty(
        @Param("matchId") matchId: Long,
        @Param("difficulty") difficulty: QuizDifficulty,
        pageable: Pageable,
    ): List<Quiz>
}
