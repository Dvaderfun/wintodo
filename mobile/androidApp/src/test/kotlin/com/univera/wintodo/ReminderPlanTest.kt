package com.univera.wintodo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderPlanTest {
    private val first = ReminderOccurrence("alarm:from:calendar", 100)
    private val later = ReminderOccurrence("alarm-b", 200)

    @Test fun rebootCatchesUpPreviouslyArmedAlarmsWithoutAnnouncingImportedHistory() {
        val active = mapOf("one" to first, "two" to later)
        val before = planReminders(active, emptyMap(), 50, waking = false, notificationsEnabled = true)
        assertEquals(100L, before.next)
        val persisted = before.records.mapValues { (_, v) -> checkNotNull(ReminderRecord.decode(v.encode())) }
        val afterReboot = planReminders(active + ("old-import" to first.copy(at = 10)), persisted,
            150, waking = true, notificationsEnabled = true)
        assertEquals(listOf("one"), afterReboot.post)
        assertEquals(200L, afterReboot.next)
        assertFalse("old-import" in afterReboot.records)
        val wakeAgain = planReminders(active, afterReboot.records, 150, waking = true, notificationsEnabled = true)
        assertTrue(wakeAgain.post.isEmpty())
        val clockBack = planReminders(active, wakeAgain.records, 60, waking = true, notificationsEnabled = true)
        assertEquals(200L, clockBack.next)
    }

    @Test fun anOldWakeCannotPostAnEditedOrDeletedReminder() {
        val before = planReminders(mapOf("changed" to first, "deleted" to first), emptyMap(), 50,
            waking = false, notificationsEnabled = true)
        val newTime = first.copy(at = 300)
        val after = planReminders(mapOf("changed" to newTime), before.records, 110, waking = true, notificationsEnabled = true)
        assertTrue(after.post.isEmpty())
        assertEquals(300L, after.next)
        val due = planReminders(mapOf("changed" to newTime), after.records, 305, waking = true, notificationsEnabled = true)
        val repeat = newTime.copy(at = 500)
        val nextOccurrence = planReminders(mapOf("changed" to repeat), due.records, 310, waking = false, notificationsEnabled = true)
        assertEquals(listOf("changed"), nextOccurrence.cancel)
        assertEquals(500L, nextOccurrence.next)
        val clear = planReminders(emptyMap(), nextOccurrence.records, 320, waking = false, notificationsEnabled = true)
        assertNull(clear.next)
    }

    @Test fun blockedNotificationsSkipOnlyTheOccurrenceThatCameDue() {
        val active = mapOf("one" to first, "two" to later)
        val saved = planReminders(active, emptyMap(), 50, waking = false, notificationsEnabled = false)
        val skipped = planReminders(active, saved.records, 110, waking = true, notificationsEnabled = false)
        assertTrue(skipped.post.isEmpty())
        val enabled = planReminders(active, skipped.records, 205, waking = true, notificationsEnabled = true)
        assertEquals(listOf("two"), enabled.post)
        assertNull(enabled.next)
    }
}
