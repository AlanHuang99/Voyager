package com.voyagerfiles.data.recents

import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentPeriodTest {
    private val zone = ZoneId.of("Europe/Vienna")
    private fun date(value: String) = Date.from(LocalDate.parse(value).atStartOfDay(zone).toInstant())

    @Test fun chronologicalGroupsDoNotOverlap() {
        val today = LocalDate.parse("2026-12-03")
        assertEquals(RecentPeriod.TODAY, recentPeriod(date("2026-12-03"), today, zone))
        assertEquals(RecentPeriod.YESTERDAY, recentPeriod(date("2026-12-02"), today, zone))
        assertEquals(RecentPeriod.THIS_WEEK, recentPeriod(date("2026-11-30"), today, zone))
        assertEquals(RecentPeriod.OLDER, recentPeriod(date("2026-11-29"), today, zone))
    }

    @Test fun yesterdayTakesPrecedenceAcrossWeekAndYearBoundaries() {
        assertEquals(RecentPeriod.YESTERDAY, recentPeriod(date("2026-11-29"), LocalDate.parse("2026-11-30"), zone))
        assertEquals(RecentPeriod.YESTERDAY, recentPeriod(date("2026-12-31"), LocalDate.parse("2027-01-01"), zone))
    }

    @Test fun usesLocalCalendarDaysAcrossDaylightSaving() {
        val beforeMidnight = Date.from(java.time.Instant.parse("2026-10-24T21:59:00Z"))
        val afterMidnight = Date.from(java.time.Instant.parse("2026-10-24T22:01:00Z"))
        assertEquals(RecentPeriod.YESTERDAY, recentPeriod(beforeMidnight, LocalDate.parse("2026-10-25"), zone))
        assertEquals(RecentPeriod.TODAY, recentPeriod(afterMidnight, LocalDate.parse("2026-10-25"), zone))
    }
}
