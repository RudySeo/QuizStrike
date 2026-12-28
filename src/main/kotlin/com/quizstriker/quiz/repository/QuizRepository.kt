package com.quizstriker.quiz.repository

import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import com.quizstriker.statistics.QuizOutcomeCounts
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

    // 하나의 출제에 여러 풀이가 연결되므로 출제 ID만 중복 제거한다.
    @Query(
        """
        select new com.quizstriker.statistics.QuizOutcomeCounts(
            q.id, q.difficulty, count(distinct mq.id),
            count(case when r.resultType = com.quizstriker.match.domain.QuizResultType.BEST then r.id else null end),
            count(case when r.resultType = com.quizstriker.match.domain.QuizResultType.GOOD then r.id else null end),
            count(case when r.resultType = com.quizstriker.match.domain.QuizResultType.WRONG_LIMIT then r.id else null end),
            count(case when r.resultType = com.quizstriker.match.domain.QuizResultType.TIMEOUT then r.id else null end),
            count(case when r.resultType = com.quizstriker.match.domain.QuizResultType.GIVE_UP then r.id else null end)
        )
        from Quiz q
        left join MatchQuiz mq on mq.quiz = q
        left join QuizResult r on r.matchQuiz = mq
        group by q.id, q.difficulty
        order by q.id
        """,
    )
    fun findOutcomeCounts(): List<QuizOutcomeCounts>
}
