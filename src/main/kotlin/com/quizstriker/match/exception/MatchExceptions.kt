package com.quizstriker.match.exception

class InvalidMatchSettingsException(message: String) : RuntimeException(message)

class ActiveMatchParticipationException : RuntimeException("Player already participates in a waiting or running match.")
