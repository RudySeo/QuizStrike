package com.quizstriker.global.config

import org.springframework.boot.web.servlet.ServletListenerRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.util.HttpSessionMutexListener
import java.time.Clock

@Configuration(proxyBeanMethods = false)
class GuestSessionConfig {
    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun sessionMutexListener() = ServletListenerRegistrationBean(HttpSessionMutexListener())
}
