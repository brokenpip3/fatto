package com.brokenpip3.fatto

import com.brokenpip3.fatto.notification.dailyTarget
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DailyPolicyTest {
    private val zone = ZoneId.of("Europe/Rome")

    private fun check(
        now: String,
        expected: String,
        pending: Boolean = true,
        done: Boolean = false,
        hour: Int = 9,
    ) {
        val time = ZonedDateTime.parse(now).withZoneSameInstant(zone)
        val completed = if (done) setOf(time.toLocalDate()) else emptySet()
        assertEquals(ZonedDateTime.parse(expected).toInstant(), dailyTarget(time, hour, pending, completed).toInstant())
    }

    @Test fun preservePendingAcrossLaunches() {
        check("2026-12-30T08:00+01:00", "2026-12-30T09:00+01:00")
        check("2026-12-30T09:17+01:00", "2026-12-30T09:00+01:00")
        check("2026-12-30T09:17+01:00", "2026-12-31T09:00+01:00", pending = false)
        check("2026-12-30T14:00+01:00", "2026-12-31T09:00+01:00", done = true)
        check("2026-12-30T08:00+01:00", "2026-12-31T09:00+01:00", done = true)
    }

    @Test fun daylightSaving() {
        check("2026-03-29T01:00+01:00", "2026-03-29T03:00+02:00", hour = 2)
        check("2026-10-25T01:00+02:00", "2026-10-25T02:00+02:00", hour = 2)
    }
}
