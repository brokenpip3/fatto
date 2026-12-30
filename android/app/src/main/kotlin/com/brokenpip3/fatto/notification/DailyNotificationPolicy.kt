package com.brokenpip3.fatto.notification

import java.time.LocalDate
import java.time.ZonedDateTime

internal fun dailyTarget(
    now: ZonedDateTime,
    hour: Int,
    pending: Boolean,
    completed: Set<LocalDate>,
): ZonedDateTime {
    var date = now.toLocalDate()

    fun target() = date.atTime(hour, 0).atZone(now.zone)
    if (!pending && target().isBefore(now)) date = date.plusDays(1)
    while (date in completed) date = date.plusDays(1)
    return target()
}
