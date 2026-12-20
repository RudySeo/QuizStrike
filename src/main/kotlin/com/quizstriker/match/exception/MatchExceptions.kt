package com.quizstriker.match.exception

class InvalidMatchSettingsException(message: String) : RuntimeException(message)

class ActiveMatchParticipationException : RuntimeException("Player already participates in a waiting or running match.")

class MatchNotFoundException : RuntimeException("Match not found.")

class MatchNotWaitingException(message: String = "Only a waiting match can be joined.") : RuntimeException(message)

class MatchFullException : RuntimeException("Match is full.")

class MatchParticipationRequiredException : RuntimeException("Player does not participate in this match.")
