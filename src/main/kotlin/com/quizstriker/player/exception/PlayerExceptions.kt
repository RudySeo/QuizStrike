package com.quizstriker.player.exception

class InvalidNicknameException : RuntimeException("Nickname must contain between 1 and 50 characters.")

class NicknameAlreadyExistsException : RuntimeException("Nickname is already registered.")

class PlayerIdentityConflictException : RuntimeException("This session is already registered with another nickname.")

class GuestSessionRequiredException : RuntimeException("A valid guest session is required.")
