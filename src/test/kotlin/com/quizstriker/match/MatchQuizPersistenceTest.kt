package com.quizstriker.match

import com.quizstriker.PersistenceTest
import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MatchParticipant
import com.quizstriker.match.domain.MatchQuiz
import com.quizstriker.match.domain.MatchQuizStatus
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.domain.QuizResult
import com.quizstriker.match.domain.QuizResultType
import com.quizstriker.match.repository.MatchParticipantRepository
import com.quizstriker.match.repository.MatchQuizRepository
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.match.repository.QuizResultRepository
import com.quizstriker.player.domain.Player
import com.quizstriker.player.repository.PlayerRepository
import com.quizstriker.quiz.domain.Quiz
import com.quizstriker.quiz.domain.QuizDifficulty
import com.quizstriker.quiz.repository.QuizRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import java.time.LocalDateTime

@PersistenceTest
class MatchQuizPersistenceTest @Autowired constructor(
    private val players: PlayerRepository,
    private val matches: MatchRepository,
    private val participants: MatchParticipantRepository,
    private val quizzes: QuizRepository,
    private val matchQuizzes: MatchQuizRepository,
    private val results: QuizResultRepository,
    private val entityManager: EntityManager,
) {
    private val startedAt = LocalDateTime.of(2026, 12, 15, 12, 0)

    @Test
    fun `loads the current quiz for a slot and preserves the previous attempt`() {
        val host = players.save(Player("방장"))
        val match = matches.save(Match(host, MaxPlayers.TWO_2, QuizCount.NINE_9))
        val participant = participants.save(MatchParticipant(match, host))
        val original = saveMatchQuiz(match, "이전 문제", 1)
        val result = results.save(QuizResult(original, participant, startedAt))
        val solvedAt = startedAt.plusSeconds(5)
        original.markSolved(solvedAt)
        val replacement = saveMatchQuiz(match, "교체 문제", 1)
        saveMatchQuiz(match, "다른 칸 문제", 2)
        val otherMatch = matches.save(Match(host, MaxPlayers.TWO_2, QuizCount.NINE_9))
        saveMatchQuiz(otherMatch, "다른 매치 문제", 1)
        entityManager.flush()
        entityManager.clear()

        val latest = matchQuizzes.findFirstByMatch_IdAndBoardPositionOrderByIdDesc(requireNotNull(match.id), 1)
        assertEquals(replacement.id, requireNotNull(latest).id)
        assertEquals(MatchQuizStatus.OPEN, latest.status)

        val reloaded = results.findById(requireNotNull(result.id)).orElseThrow()
        assertEquals(original.id, reloaded.matchQuiz.id)
        assertEquals(1, reloaded.matchQuiz.boardPosition)
        assertEquals(MatchQuizStatus.SOLVED, reloaded.matchQuiz.status)
        assertEquals(solvedAt, reloaded.matchQuiz.solvedAt)
        assertEquals(participant.id, reloaded.matchParticipant.id)
        assertEquals(QuizResultType.SOLVING, reloaded.resultType)
        assertEquals(startedAt, reloaded.startedAt)
        assertEquals(0, reloaded.wrongCount)
        assertEquals(0, reloaded.earnedScore)
    }

    @Test
    fun `database rejects a second appearance of the same quiz in a match`() {
        val host = players.save(Player("방장"))
        val match = matches.save(Match(host, MaxPlayers.TWO_2, QuizCount.NINE_9))
        val original = saveMatchQuiz(match, "중복 출제 문제", 1)

        assertThrows<DataIntegrityViolationException> {
            matchQuizzes.saveAndFlush(MatchQuiz(match, original.quiz, 2))
        }
    }

    @Test
    fun `database rejects a second attempt by the same participant on the same match quiz`() {
        val host = players.save(Player("방장"))
        val match = matches.save(Match(host, MaxPlayers.TWO_2, QuizCount.NINE_9))
        val participant = participants.save(MatchParticipant(match, host))
        val matchQuiz = saveMatchQuiz(match, "중복 풀이 문제", 1)
        results.saveAndFlush(QuizResult(matchQuiz, participant, startedAt))

        assertThrows<DataIntegrityViolationException> {
            results.saveAndFlush(QuizResult(matchQuiz, participant, startedAt.plusSeconds(1)))
        }
    }

    private fun saveMatchQuiz(match: Match, question: String, position: Int): MatchQuiz {
        val quiz = quizzes.save(Quiz(question, "정답", QuizDifficulty.EASY))
        return matchQuizzes.save(MatchQuiz(match, quiz, position))
    }
}
