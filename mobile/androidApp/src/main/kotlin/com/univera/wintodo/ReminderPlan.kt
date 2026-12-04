package com.univera.wintodo

/** A VALARM UID is scoped to its task; editing or repeating it can change its trigger. */
internal data class ReminderOccurrence(val uid: String, val at: Long)
internal data class ReminderRecord(val occurrence: ReminderOccurrence, val handled: Boolean) {
    fun encode() = "${if (handled) 1 else 0}:${occurrence.at}:${occurrence.uid}"

    companion object {
        fun decode(raw: String): ReminderRecord? {
            val parts = raw.split(':', limit = 3)
            if (parts.size != 3 || parts[0] !in listOf("0", "1") || parts[2].isEmpty()) return null
            return ReminderRecord(ReminderOccurrence(parts[2], parts[1].toLongOrNull() ?: return null), parts[0] == "1")
        }
    }
}

internal data class ReminderPlan(
    val records: Map<String, ReminderRecord>,
    val post: List<String>,
    val cancel: List<String>,
    val next: Long?,
)

/** Only an occurrence previously armed on this installation can produce a late notification. */
internal fun planReminders(
    active: Map<String, ReminderOccurrence>, previous: Map<String, ReminderRecord>,
    now: Long, waking: Boolean, notificationsEnabled: Boolean,
): ReminderPlan {
    val records = mutableMapOf<String, ReminderRecord>()
    val post = mutableListOf<String>()
    val cancel = previous.filter { (task, old) -> old.handled && old.occurrence != active[task] }.keys.toList()
    var next: Long? = null
    for ((task, occurrence) in active) {
        val prior = previous[task]?.takeIf { it.occurrence == occurrence }
        when {
            prior?.handled == true -> records[task] = prior // Also prevents replay if the clock moves back.
            occurrence.at > now || (prior != null && !waking) -> {
                records[task] = ReminderRecord(occurrence, false)
                next = minOf(next ?: occurrence.at, occurrence.at)
            }
            prior != null -> {
                if (notificationsEnabled) post.add(task)
                records[task] = ReminderRecord(occurrence, true)
            }
        }
    }
    return ReminderPlan(records, post, cancel, next)
}
