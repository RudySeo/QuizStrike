package com.quizstriker

import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@DataJpaTest(
    properties = [
        "spring.datasource.url=\${QUIZSTRIKER_TEST_JDBC_URL:jdbc:h2:mem:quizstriker}",
        "spring.datasource.username=\${QUIZSTRIKER_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=\${QUIZSTRIKER_TEST_DB_PASSWORD:}",
        "spring.datasource.driver-class-name=",
        "spring.jpa.hibernate.ddl-auto=update",
    ],
)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
annotation class PersistenceTest
