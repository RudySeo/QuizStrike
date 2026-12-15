package com.quizstriker.quiz.repository

import com.quizstriker.quiz.domain.Quiz
import org.springframework.data.jpa.repository.JpaRepository

interface QuizRepository : JpaRepository<Quiz, Long>
