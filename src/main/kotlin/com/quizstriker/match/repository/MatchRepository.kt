package com.quizstriker.match.repository

import com.quizstriker.match.domain.Match
import org.springframework.data.jpa.repository.JpaRepository

interface MatchRepository : JpaRepository<Match, Long>
