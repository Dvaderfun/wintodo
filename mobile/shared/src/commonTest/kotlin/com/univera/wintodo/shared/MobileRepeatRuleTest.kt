package com.univera.wintodo.shared

import kotlinx.datetime.LocalDate
import kotlin.test.*

class MobileRepeatRuleTest {
    @Test fun civilDatesSkipMissingDaysAndRespectTheActiveWeek() {
        fun next(rule: String, date: String) = MobileRepeatRule.parse(rule)!!.next(LocalDate.parse(date)).toString()
        assertEquals("2027-03-31", next("FREQ=MONTHLY", "2027-01-31"))
        assertEquals("2028-02-29", next("FREQ=YEARLY", "2024-02-29"))
        assertEquals("2026-11-30", next("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", "2026-11-27"))
        assertEquals("2026-11-27", next("FREQ=WEEKLY;INTERVAL=2;BYDAY=FR,MO", "2026-11-23"))
        assertEquals("2026-12-07", next("FREQ=WEEKLY;INTERVAL=2;BYDAY=FR,MO", "2026-11-27"))
        assertEquals("2026-12-16", next("FREQ=WEEKLY;INTERVAL=3", "2026-11-25"))
        assertEquals("2026-12-01", next("freq=daily;interval=2", "2026-11-29"))
    }

    @Test fun unsupportedSemanticsAreNeverSilentlyDiscarded() {
        for (rule in listOf("FREQ=HOURLY", "FREQ=DAILY;COUNT=3", "FREQ=DAILY;UNTIL=20261201",
            "FREQ=WEEKLY;BYDAY=TU,XX", "FREQ=MONTHLY;BYDAY=1MO", "FREQ=MONTHLY;BYMONTHDAY=24",
            "FREQ=DAILY;FREQ=WEEKLY", "FREQ=DAILY;INTERVAL=0", "FREQ=DAILY;INTERVAL=1000"))
            assertNull(MobileRepeatRule.parse(rule), rule)
    }
}
