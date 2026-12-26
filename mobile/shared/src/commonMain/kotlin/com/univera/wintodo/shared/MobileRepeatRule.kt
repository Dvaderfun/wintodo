@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)

package com.univera.wintodo.shared

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlin.native.HiddenFromObjC

/** The date-only rules the mobile store can advance. Unsupported components are never ignored. */
@HiddenFromObjC
class MobileRepeatRule private constructor(val frequency: String, val interval: Int, val weekdays: Set<Int>) {
    internal fun next(from: LocalDate): LocalDate? {
        fun days(n: Int) = from.plus(n, DateTimeUnit.DAY).takeIf { it.year <= 9999 }
        return when (frequency) {
            "DAILY" -> days(interval)
            "WEEKLY" -> {
                val day = from.dayOfWeek.isoDayNumber
                val later = weekdays.filter { it > day }.minOrNull()
                days(if (later != null) later - day else 7 * interval + (weekdays.minOrNull() ?: day) - day)
            }
            else -> nextMonthDay(from)
        }
    }

    private fun nextMonthDay(from: LocalDate): LocalDate? {
        // Don't clamp Jan 31 to Feb 28 or Feb 29 to Feb 28. Skip the invalid occurrence.
        val unit = if (frequency == "MONTHLY") DateTimeUnit.MONTH else DateTimeUnit.YEAR
        var month = LocalDate(from.year, from.month, 1)
        while (true) {
            month = month.plus(interval, unit)
            if (month.year > 9999) return null
            val candidate = month.plus(from.day - 1, DateTimeUnit.DAY)
            if (candidate.month == month.month) return candidate
        }
    }

    companion object {
        private val names = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
        private val keys = setOf("FREQ", "INTERVAL", "BYDAY")
        private val frequencies = setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")

        fun parse(raw: String): MobileRepeatRule? {
            if (raw.length !in 1..128) return null
            val parts = mutableMapOf<String, String>()
            for (part in raw.uppercase().split(';')) {
                val equals = part.indexOf('=')
                if (equals <= 0 || equals == part.lastIndex) return null
                val key = part.substring(0, equals)
                if (key !in keys || parts.put(key, part.substring(equals + 1)) != null)
                    return null
            }
            val frequency = parts["FREQ"] ?: return null
            if (frequency !in frequencies) return null
            val interval = parts["INTERVAL"]?.let {
                if (!it.all { digit -> digit in '0'..'9' }) return null
                it.toIntOrNull()?.takeIf { n -> n in 1..999 } ?: return null
            } ?: 1
            val weekdays = mutableSetOf<Int>()
            parts["BYDAY"]?.let { value ->
                if (frequency != "WEEKLY") return null
                for (name in value.split(',')) {
                    val iso = names.indexOf(name) + 1
                    if (iso == 0 || !weekdays.add(iso)) return null
                }
            }
            return MobileRepeatRule(frequency, interval, weekdays)
        }
    }
}
