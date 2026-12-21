package com.quizstriker.global.exception

import com.quizstriker.match.exception.ActiveMatchParticipationException
import com.quizstriker.match.exception.InsufficientQuizzesException
import com.quizstriker.match.exception.MatchFullException
import com.quizstriker.match.exception.MatchHostRequiredException
import com.quizstriker.match.exception.MatchNotFoundException
import com.quizstriker.match.exception.MatchNotFullException
import com.quizstriker.match.exception.MatchNotWaitingException
import com.quizstriker.match.exception.MatchParticipantAccessException
import com.quizstriker.match.exception.MatchPlayUnavailableException
import com.quizstriker.match.exception.MatchQuizNotFoundException
import com.quizstriker.match.exception.MatchParticipationRequiredException
import com.quizstriker.match.exception.QuizSelectionConflictException
import com.quizstriker.match.exception.InvalidQuizSubmissionException
import com.quizstriker.match.exception.QuizResultNotFoundException
import com.quizstriker.match.exception.QuizSubmissionConflictException
import com.quizstriker.player.exception.GuestSessionRequiredException
import com.quizstriker.player.exception.InvalidNicknameException
import com.quizstriker.player.exception.NicknameAlreadyExistsException
import com.quizstriker.player.exception.PlayerIdentityConflictException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

@RestControllerAdvice
class GlobalExceptionHandler {
    @ExceptionHandler(InvalidNicknameException::class, InvalidQuizSubmissionException::class)
    fun invalidInput(exception: RuntimeException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, requireNotNull(exception.message))

    @ExceptionHandler(MethodArgumentNotValidException::class, HttpMessageNotReadableException::class)
    fun invalidRequest(): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request body.")

    @ExceptionHandler(MethodArgumentTypeMismatchException::class, MissingServletRequestParameterException::class)
    fun invalidParameter(): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request parameters.")

    @ExceptionHandler(NicknameAlreadyExistsException::class, PlayerIdentityConflictException::class)
    fun playerConflict(exception: RuntimeException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, requireNotNull(exception.message))

    @ExceptionHandler(
        ActiveMatchParticipationException::class,
        MatchFullException::class,
        MatchNotFullException::class,
        MatchNotWaitingException::class,
        MatchParticipationRequiredException::class,
        InsufficientQuizzesException::class,
        MatchPlayUnavailableException::class,
        QuizSelectionConflictException::class,
        QuizSubmissionConflictException::class,
    )
    fun matchConflict(exception: RuntimeException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, requireNotNull(exception.message))

    @ExceptionHandler(MatchHostRequiredException::class, MatchParticipantAccessException::class)
    fun matchAccessDenied(exception: RuntimeException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, requireNotNull(exception.message))

    @ExceptionHandler(MatchNotFoundException::class, MatchQuizNotFoundException::class, QuizResultNotFoundException::class)
    fun matchNotFound(exception: RuntimeException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, requireNotNull(exception.message))

    @ExceptionHandler(GuestSessionRequiredException::class)
    fun guestSessionRequired(exception: GuestSessionRequiredException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, requireNotNull(exception.message))
}
