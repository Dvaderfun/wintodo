package com.univera.wintodo.shared

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant

class TaskScheduleStoreTest {
    private val clock = object : Clock { override fun now() = Instant.parse("2026-11-29T23:00:00Z") }
    private fun store(path: String) = TaskRepository(path, clock) { TimeZone.of("Europe/Kyiv") }
    private fun millis(date: String) = Instant.parse(date).toEpochMilliseconds()
    private fun database(block: suspend (String) -> Unit) {
        val path = Files.createTempFile("task-schedule-", ".db")
        try { runBlocking { block(path.toString()) } } finally { Files.deleteIfExists(path) }
    }
    private fun scalar(path: String, sql: String) = BundledSQLiteDriver().open(path).use { db ->
        db.prepare(sql).use { assertTrue(it.step()); it.getLong(0) }
    }

    @Test fun v3CalendarTaskUpgradesWithoutChangingItsPropertiesOrRevision() = database { path ->
        // Frozen v3 tables touched by this migration. The existing v1 -> current test covers full startup.
        BundledSQLiteDriver().open(path).use { db ->
            db.execSQL("CREATE TABLE lists(uid TEXT PRIMARY KEY NOT NULL,tone TEXT NOT NULL DEFAULT 'DEFAULT',calendar_header TEXT)")
            db.execSQL("CREATE TABLE list_groups(uid TEXT PRIMARY KEY NOT NULL,name TEXT NOT NULL)")
            db.execSQL("""CREATE TABLE tasks(uid TEXT PRIMARY KEY NOT NULL,list_uid TEXT NOT NULL,title TEXT NOT NULL,
                notes TEXT NOT NULL DEFAULT '',priority INTEGER NOT NULL DEFAULT 0,due_date TEXT,pinned_on TEXT,
                dismissed_on TEXT,completed_at INTEGER,created_utc TEXT NOT NULL,modified_utc TEXT NOT NULL,
                sequence INTEGER NOT NULL DEFAULT 0,parent_uid TEXT,position INTEGER NOT NULL DEFAULT 0,
                deleted_batch TEXT,calendar_properties TEXT)""")
            db.execSQL("CREATE TABLE change_log(id INTEGER PRIMARY KEY,entity TEXT,uid TEXT,operation TEXT,changed_utc TEXT)")
            db.execSQL("""INSERT INTO tasks(uid,list_uid,title,created_utc,modified_utc,sequence,calendar_properties)
                VALUES('old-id','old-list','Trip','2026-11-01T00:00:00Z','2026-11-02T00:00:00Z',7,'X-VENDOR:original')""")
            db.execSQL("INSERT INTO change_log VALUES(42,'task','old-id','update','2026-11-02T00:00:00Z')")
            db.execSQL("PRAGMA user_version=3")
        }
        assertTrue(store(path).activeReminders().isEmpty())
        assertEquals(8L, scalar(path, "PRAGMA user_version"))
        assertEquals(1L, scalar(path, """SELECT count(*) FROM tasks WHERE uid='old-id' AND list_uid='old-list'
            AND sequence=7 AND calendar_properties='X-VENDOR:original' AND reminder_uid IS NULL AND repeat_rule IS NULL"""))
        assertEquals(42L, scalar(path, "SELECT sum(id) FROM change_log"))
    }

    @Test fun absoluteReminderSurvivesRestartAndOnlyActiveTasksCanNotify() = database { path ->
        val editor = store(path)
        val row = editor.createTask(TaskViews.all, "Call").activeIn(TaskViews.all).single()
        val at = millis("2026-12-01T09:30:00Z")
        val initial = editor.setReminder(row.id, at).activeReminders().single()
        assertNull(initial.dueDate)
        assertNotNull(initial.reminderUid)
        val observer = store(path)
        assertEquals(listOf(initial), observer.activeReminders())
        val edited = editor.setReminder(row.id, at + 60_000L).task(row.id)!!
        assertEquals(initial.reminderUid, edited.reminderUid)
        val logSize = scalar(path, "SELECT count(*) FROM change_log")
        editor.setReminder(row.id, edited.reminderAtMillis)
        assertEquals(logSize, scalar(path, "SELECT count(*) FROM change_log"))
        editor.setCompleted(row.id, true)
        assertTrue(observer.activeReminders().isEmpty())
        editor.setCompleted(row.id, false)
        assertEquals(edited, observer.activeReminders().single())
        val deleted = editor.deleteTasks(listOf(row.id))
        assertTrue(observer.activeReminders().isEmpty())
        editor.undoDelete(deleted.undoToken!!)
        assertEquals(edited, observer.activeReminders().single())
        val cleared = editor.setReminder(row.id, null).task(row.id)!!
        assertNull(cleared.reminderUid)
        assertTrue(observer.activeReminders().isEmpty())
        assertNotEquals(initial.reminderUid, editor.setReminder(row.id, at).task(row.id)!!.reminderUid)
    }

    @Test fun recurringCompletionKeepsIdentityStepsAndAlarmAndJournalsOnlyOneUpdate() = database { path ->
        val editor = store(path)
        val task = editor.createTask(TaskViews.important, "Review").activeIn(TaskViews.all).single()
        val step = editor.addStep(task.id, "Read notes").steps(task.id).single()
        editor.setCompleted(step.id, true)
        editor.setDueDate(task.id, "2026-01-31")
        val alarm = editor.setReminder(task.id, millis("2026-01-30T09:30:00Z")).task(task.id)!!
        editor.setRepeat(task.id, "FREQ=MONTHLY")
        val plain = editor.createTask(task.listId, "One-off").activeIn(task.listId).single { it.id != task.id }
        val logSize = scalar(path, "SELECT count(*) FROM change_log")
        // Even if overdue, advance once from the occurrence, never from the time the user taps.
        editor.completeTasks(listOf(task.id, task.id, plain.id), true)
        val next = store(path).load()
        val master = next.task(task.id)!!
        assertFalse(master.isCompleted)
        assertTrue(master.isImportant)
        assertEquals("2026-03-31", master.dueDate)
        assertEquals(alarm.reminderUid, master.reminderUid)
        assertEquals(millis("2026-03-30T09:30:00Z"), master.reminderAtMillis)
        assertTrue(next.steps(master.id).single().isCompleted)
        assertTrue(next.task(plain.id)!!.isCompleted)
        assertEquals(1L, scalar(path, "SELECT count(*) FROM completion_history WHERE occurrence_due='2026-01-31'"))
        assertEquals(logSize + 2, scalar(path, "SELECT count(*) FROM change_log"))
        assertFailsWith<TaskStoreException> { editor.completeTasks(listOf(task.id, "missing"), true) }
        assertEquals(master, store(path).load().task(task.id))
        assertEquals(1L, scalar(path, "SELECT count(*) FROM completion_history"))

        editor.setDueDate(task.id, null)
        assertEquals("FREQ=MONTHLY", store(path).load().task(task.id)!!.repeatRule)
        assertEquals("2026-12-30", editor.setCompleted(task.id, true).task(task.id)!!.dueDate)
        editor.setRepeat(task.id, null)
        assertTrue(editor.setCompleted(task.id, true).task(task.id)!!.isCompleted)
    }

    @Test fun assigningARepeatSuppliesTodayOnlyForAnUndatedTask() = database { path ->
        val repo = store(path)
        val task = repo.createTask(TaskViews.all, "Planning").activeIn(TaskViews.all).single()
        val repeated = repo.setRepeat(task.id, "FREQ=DAILY;INTERVAL=2").task(task.id)!!
        assertEquals("2026-11-30", repeated.dueDate) // Local day, not UTC.
        assertNull(repeated.reminderAtMillis)
        assertFailsWith<TaskStoreException> { repo.setRepeat(task.id, "FREQ=DAILY;COUNT=3") }
        assertEquals(repeated, store(path).load().task(task.id))
        assertEquals(repeated.dueDate, repo.setRepeat(task.id, null).task(task.id)!!.dueDate)
        val step = repo.addStep(task.id, "Child").steps(task.id).single()
        assertFailsWith<TaskStoreException> { repo.setRepeat(step.id, "FREQ=DAILY") }
        assertFailsWith<TaskStoreException> { repo.setReminder(step.id, millis("2026-12-01T01:00:00Z")) }
    }
}
