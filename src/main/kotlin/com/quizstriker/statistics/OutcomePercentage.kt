package com.quizstriker.statistics

import java.math.BigDecimal
import java.math.RoundingMode

/** Q-08에 따라 최종 풀이가 없으면 비율을 비워 두고, 나머지는 소수점 한 자리로 반올림한다. */
internal fun percentage(count: Long, total: Long): BigDecimal? =
    if (total == 0L) null else BigDecimal.valueOf(count).movePointRight(2)
        .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP)
