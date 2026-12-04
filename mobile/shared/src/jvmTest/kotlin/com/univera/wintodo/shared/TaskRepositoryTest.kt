package com.univera.wintodo.shared

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant

class TaskRepositoryTest {
    private class TestClock(var instant: Instant) : Clock {
        override fun now() = instant
    }

    private fun database(test: suspend (String) -> Unit) {
        val path = Files.createTempFile("wintodo-mobile-", ".sqlite")
        try { runBlocking { test(path.toString()) } } finally { Files.deleteIfExists(path) }
    }

    @Test
    fun reopenRetainsIdentityListNotesCompletionAndLocalPreferences() = database { path ->
        val repo = TaskRepository(path)
        val list = repo.createList("Errands").collections.single { !it.isDefault }
        val first = repo.createTask(list.id, "  Pick up Sam’s order  ").activeIn(list.id).single()
        val other = repo.createTask(list.id, first.title).activeIn(list.id).first()
        assertNotEquals(first.id, other.id)
        repo.setImportant(first.id, true)
        repo.saveDetails(first.id, first.title, "Bring the receipt", "2026-12-01", DayChange.KEEP)
        repo.setCompleted(first.id, true)
        repo.setAppearance(Appearance.DARK)
        repo.setShowCompleted(false)

        val reopened = TaskRepository(path)
        val board = reopened.load()
        val saved = board.completedIn(TaskViews.completed).single()
        assertEquals(first.id, saved.id)
        assertEquals(list.id, saved.listId)
        assertEquals("Bring the receipt", saved.notes)
        assertEquals("2026-12-01", saved.dueDate)
        assertTrue(saved.isImportant)
        assertEquals(Appearance.DARK, board.appearance)
        assertFalse(board.showCompleted)
        assertEquals(listOf(other.id), board.activeIn(list.id).map { it.id })
        assertEquals(first.id, reopened.setCompleted(first.id, false).activeIn(TaskViews.important).single().id)
    }

    @Test
    fun homeChoiceSurvivesRestartWithoutChangingTasksOrTheirJournal() = database { path ->
        val repo = TaskRepository(path)
        val before = repo.createTask(TaskViews.myDay, "Book train tickets")
        fun journalSize() = BundledSQLiteDriver().open(path).use { db ->
            db.prepare("SELECT count(*) FROM change_log").use { it.step(); it.getLong(0) }
        }
        val edits = journalSize()
        assertEquals(HomeLayout.LIST, before.homeLayout)
        repo.setHomeLayout(HomeLayout.CLASSIC)
        val reopened = TaskRepository(path)
        val classic = reopened.load()
        assertEquals(HomeLayout.CLASSIC, classic.homeLayout)
        assertEquals(before.activeIn(TaskViews.myDay), classic.activeIn(TaskViews.myDay))
        reopened.setHomeLayout(HomeLayout.LIST)
        assertEquals(HomeLayout.LIST, TaskRepository(path).load().homeLayout)
        assertEquals(edits, journalSize())
    }

    @Test
    fun taskHistoryPreservesOriginalCreationAcrossImportEditsAndReopening() = database { path ->
        val clock = TestClock(Instant.parse("2026-11-29T11:00:00Z"))
        val repo = TaskRepository(path, clock) { TimeZone.UTC }
        val imported = repo.importCalendar(
            listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VTODO", "UID:original", "SUMMARY:Original",
                "CREATED:20260101T173000Z", "LAST-MODIFIED:20260115T090000Z", "END:VTODO",
                "BEGIN:VTODO", "UID:undated", "SUMMARY:No source dates", "END:VTODO", "END:VCALENDAR")
                .joinToString("\r\n"), "Imported",
        )
        val id = "original"
        val created = Instant.parse("2026-01-01T17:30:00Z").toEpochMilliseconds()
        assertEquals(created, imported.task(id)!!.createdAtMillis)
        assertEquals(Instant.parse("2026-01-15T09:00:00Z").toEpochMilliseconds(), imported.task(id)!!.updatedAtMillis)
        assertEquals(clock.instant.toEpochMilliseconds(), imported.task("undated")!!.createdAtMillis)
        assertEquals(clock.instant.toEpochMilliseconds(), repo.setNotes(id, "A local edit").task(id)!!.updatedAtMillis)

        clock.instant = Instant.parse("2026-12-01T10:30:00Z")
        repo.setCompleted(id, true)
        val reopened = TaskRepository(path, clock) { TimeZone.UTC }
        val done = reopened.load().task(id)!!
        assertEquals(created, done.createdAtMillis)
        assertEquals(clock.instant.toEpochMilliseconds(), done.completedAtMillis)
        assertEquals(done.completedAtMillis, done.updatedAtMillis)
        clock.instant = Instant.parse("2026-12-02T12:30:00Z")
        val active = reopened.setCompleted(id, false).task(id)!!
        assertNull(active.completedAtMillis)
        assertEquals(clock.instant.toEpochMilliseconds(), active.updatedAtMillis)
        assertEquals(created, active.createdAtMillis)
    }

    @Test
    fun independentDetailEditsKeepInterveningChangesAndOnlyJournalWireEdits() = database { path ->
        val clock = TestClock(Instant.parse("2026-11-29T12:00:00Z"))
        val editor = TaskRepository(path, clock) { TimeZone.UTC }
        val other = TaskRepository(path, clock) { TimeZone.UTC }
        val opened = editor.createTask(TaskViews.planned, "Original").activeIn(TaskViews.planned).single()
        val id = opened.id
        fun journalSize() = BundledSQLiteDriver().open(path).use { db ->
            db.prepare("SELECT count(*) FROM change_log").use { it.step(); it.getLong(0) }
        }

        other.setImportant(id, true)
        val step = other.addStep(id, "Keep the checklist").steps(id).single()
        other.setNotes(id, "Line one\nLine two")
        val renamed = editor.setTitle(id, "  Renamed  ").task(id)!!
        assertEquals("Renamed", renamed.title)
        assertEquals("Line one\nLine two", renamed.notes)

        val before = journalSize()
        assertEquals(0, editor.setInMyDay(id, false).count(TaskViews.myDay))
        // Removing a due-today item from My Day only dismisses it on this device.
        assertEquals(opened.dueDate, other.load().task(id)?.dueDate)
        editor.setTitle(id, " Renamed ")
        assertEquals(before, journalSize())
        other.setInMyDay(id, true)
        assertEquals(1, editor.setDueDate(id, null).count(TaskViews.myDay))
        val reopened = other.setNotes(id, "")
        val saved = reopened.task(id)!!
        assertEquals(before + 3, journalSize())
        assertTrue(saved.isImportant)
        assertEquals("Renamed", saved.title)
        assertEquals("", saved.notes)
        assertNull(saved.dueDate)
        assertEquals(listOf(step), reopened.steps(id))
    }

    @Test
    fun restoredStepSubmissionIsIdentifiedByUidAndJournaledOnce() = database { path ->
        val editor = TaskRepository(path)
        val first = editor.createTask(TaskViews.all, "First task").activeIn(TaskViews.all).single()
        val second = editor.createTask(TaskViews.all, "Second task").activeIn(TaskViews.all).single { it.id != first.id }
        val id = "f1fd373d-08e1-49dd-b5c9-8172bb3108c6"
        // Same title is an independent step, not proof that this submission completed.
        editor.addStep(first.id, "Check")
        editor.addStep(first.id, "Check", id)
        val restored = TaskRepository(path)
        restored.renameStep(id, "Already renamed")
        val steps = restored.addStep(first.id, "Check", id).steps(first.id)
        assertEquals(listOf("Check", "Already renamed"), steps.map(TaskItem::title))
        assertEquals(id, steps.last().id)
        assertFailsWith<TaskStoreException> { restored.addStep(second.id, "Check", id) }
        BundledSQLiteDriver().open(path).use { db ->
            db.prepare("SELECT count(*) FROM change_log WHERE uid=? AND operation='create'").use {
                it.bindText(1, id); assertTrue(it.step()); assertEquals(1L, it.getLong(0))
            }
        }
    }

    @Test
    fun localDayRolloverAndDismissalDoNotRewriteWireState() = database { path ->
        val clock = TestClock(Instant.parse("2026-11-28T23:00:00Z"))
        val repo = TaskRepository(path, clock) { TimeZone.of("Europe/Kyiv") }
        val board = repo.createTask(TaskViews.planned, "Due today")
        assertEquals("2026-11-29", board.today)
        val task = board.activeIn(TaskViews.myDay).single()
        fun logSize() = BundledSQLiteDriver().open(path).use { db ->
            db.prepare("SELECT count(*) FROM change_log").use { stmt -> stmt.step(); stmt.getLong(0) }
        }
        val before = logSize()
        assertEquals(0, repo.saveDetails(task.id, task.title, "", task.dueDate, DayChange.REMOVE).count(TaskViews.myDay))
        assertEquals(before, logSize())
        assertEquals(1, repo.saveDetails(task.id, task.title, "", task.dueDate, DayChange.ADD).count(TaskViews.myDay))
        assertEquals(before + 1, logSize())
        clock.instant = Instant.parse("2026-11-29T23:00:00Z")
        assertEquals(0, repo.load().count(TaskViews.myDay))
        assertEquals(before + 1, logSize())
    }

    @Test
    fun invalidWritesAndNewerSchemaLeaveExistingTasksAlone() = database { path ->
        val repo = TaskRepository(path)
        val board = repo.createTask(TaskViews.important, "Keep me")
        val task = board.activeIn(TaskViews.important).single()
        assertEquals(board.collections.single { it.isDefault }.id, task.listId)
        assertFailsWith<TaskStoreException> { repo.createTask("missing list", "No orphan") }
        assertFailsWith<TaskStoreException> { repo.saveDetails(task.id, "Changed", "", "2026-02-30", DayChange.KEEP) }
        assertFailsWith<TaskStoreException> { repo.createTask(task.listId, "  ") }
        assertEquals(task, repo.load().activeIn(TaskViews.all).single())
        BundledSQLiteDriver().open(path).use { it.execSQL("PRAGMA user_version = 99") }
        assertFailsWith<TaskStoreException> { TaskRepository(path).load() }
        BundledSQLiteDriver().open(path).use { db ->
            db.prepare("SELECT title FROM tasks").use { stmt -> assertTrue(stmt.step()); assertEquals(task.title, stmt.getText(0)) }
            db.prepare("PRAGMA user_version").use { stmt -> assertTrue(stmt.step()); assertEquals(99L, stmt.getLong(0)) }
        }
    }
}
