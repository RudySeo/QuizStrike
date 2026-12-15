package com.quizstriker.match.repository

import com.quizstriker.match.domain.MatchParticipant
import org.springframework.data.jpa.repository.JpaRepository

interface MatchParticipantRepository : JpaRepository<MatchParticipant, Long>
