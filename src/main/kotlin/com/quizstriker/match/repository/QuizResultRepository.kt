package com.quizstriker.match.repository

import com.quizstriker.match.domain.QuizResult
import org.springframework.data.jpa.repository.JpaRepository

interface QuizResultRepository : JpaRepository<QuizResult, Long>
