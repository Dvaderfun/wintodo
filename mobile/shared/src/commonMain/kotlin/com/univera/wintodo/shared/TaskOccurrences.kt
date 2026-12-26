package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal fun requireAlarmInstant(millis: Long) {
    // iCalendar absolute TRIGGER is a UTC date-time with whole-second precision.
    require(millis % 1_000L == 0L && Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).year in 1..9999)
}

internal fun SQLiteConnection.advanceOccurrence(task: TaskItem, now: Instant, today: String) {
    val rule = checkNotNull(MobileRepeatRule.parse(checkNotNull(task.repeatRule)))
    val from = LocalDate.parse(task.dueDate ?: today)
    val next = rule.next(from)
    write("INSERT INTO completion_history(task_uid,completed_utc,occurrence_due) VALUES(?,?,?)") {
        bindText(1, task.id); bindText(2, now.toString()); bindText(3, from.toString())
    }
    if (next == null) {
        write("UPDATE tasks SET completed_at=? WHERE uid=?") { bindLong(1, now.toEpochMilliseconds()); bindText(2, task.id) }
    } else {
        // As on Windows, an absolute VALARM shifts by the same elapsed time as the date-only DUE.
        val reminder = task.reminderAtMillis?.let { (it + from.daysUntil(next) * 86_400_000L).also(::requireAlarmInstant) }
        write("UPDATE tasks SET due_date=?,completed_at=NULL,reminder_at_ms=? WHERE uid=?") {
            bindText(1, next.toString()); if (reminder == null) bindNull(2) else bindLong(2, reminder); bindText(3, task.id)
        }
    }
}
