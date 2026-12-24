package com.quizstriker.match.service

import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchQuiz
import com.quizstriker.match.domain.MatchStatus
import com.quizstriker.match.exception.InsufficientQuizzesException
import com.quizstriker.quiz.repository.QuizRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class MatchQuizService(private val quizzes: QuizRepository) {
    /** 난이도별 배분을 충족하는 원본 퀴즈를 뽑아 섞고, 초기 보드의 칸 번호를 부여한다. */
    @Transactional(readOnly = true)
    fun prepareInitialBoard(match: Match): List<MatchQuiz> {
        check(match.status == MatchStatus.WAITING) { "Only a waiting match can prepare its initial board." }

        val selected = match.quizCount.difficultyCounts.flatMap { (difficulty, requiredCount) ->
            val candidates = quizzes.findRandomByDifficulty(difficulty, PageRequest.of(0, requiredCount))
            if (candidates.size < requiredCount) {
                throw InsufficientQuizzesException(difficulty, requiredCount, candidates.size)
            }
            candidates
        }

        return selected.shuffled().mapIndexed { index, quiz ->
            MatchQuiz(match, quiz, index + 1)
        }
    }
}
