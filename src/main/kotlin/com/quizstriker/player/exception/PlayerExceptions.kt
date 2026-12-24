package com.quizstriker.player.exception

class InvalidNicknameException : RuntimeException("Nickname must contain between 1 and 50 characters.")

class NicknameAlreadyExistsException : RuntimeException("Nickname is already registered.")

class InvalidCredentialsException : RuntimeException("Invalid nickname or password.")

class PlayerAuthenticationRequiredException : RuntimeException("A valid player login is required.")
