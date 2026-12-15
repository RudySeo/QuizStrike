package com.quizstriker.quiz.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

@Entity
@Table(name = "quizzes")
open class Quiz(
    question: String,
    answer: String,
    difficulty: QuizDifficulty,
) {
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    open var id: Long? = null
        protected set

    @field:NotBlank
    @field:Column(nullable = false, columnDefinition = "TEXT")
    open var question: String = question
        protected set

    @field:NotBlank
    @field:Size(max = 255)
    @field:Column(nullable = false, length = 255)
    open var answer: String = answer
        protected set

    @field:Enumerated(EnumType.STRING)
    @field:Column(nullable = false, length = 20)
    open var difficulty: QuizDifficulty = difficulty
        protected set

    init {
        require(question.isNotBlank()) { "Question must not be blank." }
        require(answer.isNotBlank()) { "Answer must not be blank." }
        require(answer.length <= 255) { "Answer must be at most 255 characters." }
    }
}
