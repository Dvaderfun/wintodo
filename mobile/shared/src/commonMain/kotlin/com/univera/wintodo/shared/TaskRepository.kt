@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)

package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.native.HiddenFromObjC
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

class TaskStoreException internal constructor(cause: Exception) : Exception("Cannot access the local task store", cause)

class TaskRepository internal constructor(
    private val path: String,
    private val clock: Clock,
    private val timeZone: () -> TimeZone,
) {
    constructor(path: String) : this(path, Clock.System, { TimeZone.currentSystemDefault() })

    private val mutex = Mutex()
    internal val davMutex = Mutex()
    internal fun davNow(): Instant = clock.now()
    private val driver = BundledSQLiteDriver()

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun load(): TaskBoard = transaction { _, _ -> }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun activeReminders(): List<TaskItem> = access { _, _, _ -> pendingReminders() }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun setReminder(id: String, atMillis: Long?): TaskBoard = transaction { now, _ ->
        val task = requireTask(id)
        require(task.parentId == null)
        if (atMillis != null) requireAlarmInstant(atMillis)
        if (task.reminderAtMillis != atMillis) {
            write("UPDATE tasks SET reminder_at_ms=?,reminder_uid=? WHERE uid=?") {
                if (atMillis == null) { bindNull(1); bindNull(2) }
                else { bindLong(1, atMillis); bindText(2, task.reminderUid ?: Uuid.random().toString()) }
                bindText(3, id)
            }
            changed(id, now)
        }
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun setRepeat(id: String, rule: String?): TaskBoard = transaction { now, today ->
        val task = requireTask(id)
        require(task.parentId == null && (rule == null || MobileRepeatRule.parse(rule) != null))
        if (task.repeatRule != rule) {
            write("UPDATE tasks SET repeat_rule=?,due_date=? WHERE uid=?") {
                bindOptional(1, rule)
                bindOptional(2, task.dueDate ?: today.takeIf { rule != null })
                bindText(3, id)
            }
            changed(id, now)
        }
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun exportCalendar(list: String): String = access { now, _, _ -> exportCalendarFile(list, now) }

    @Throws(TaskStoreException::class, CalendarImportException::class, CancellationException::class)
    suspend fun importCalendar(source: String, fallbackName: String): TaskBoard = transaction { now, _ ->
        importCalendarFile(source, fallbackName, now)
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun createList(name: String): TaskBoard = createList(name, null)

    @HiddenFromObjC
    suspend fun createList(name: String, groupId: String?): TaskBoard = transaction { now, _ ->
        require(name.isNotBlank())
        groupId?.let { requireActiveGroup(it) }
        val id = Uuid.random().toString()
        write("INSERT INTO lists(uid,name,group_uid,position) SELECT ?,?,?,COALESCE(MAX(position),0)+1 FROM lists") {
            bindText(1, id); bindText(2, name.trim()); bindOptional(3, groupId)
        }
        log("list", id, "create", now)
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun createTask(view: String, title: String): TaskBoard = transaction { now, today ->
        require(view != TaskViews.completed)
        val destination = when (view) {
            TaskViews.myDay, TaskViews.important, TaskViews.planned, TaskViews.all ->
                prepare("SELECT uid FROM lists WHERE is_default=1").use { check(it.step()); it.getText(0) }
            else -> view
        }
        insertItem(destination, title, "", today.takeIf { view == TaskViews.planned },
            view == TaskViews.important, today.takeIf { view == TaskViews.myDay }, null, now)
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun captureTask(listId: String, title: String, notes: String, dueDate: String?, important: Boolean, pin: Boolean) =
        transaction { now, today -> insertItem(listId, title, notes, dueDate, important, today.takeIf { pin }, null, now) }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun addStep(parentId: String, title: String) = insertStep(parentId, title, Uuid.random().toString())

    internal suspend fun insertStep(parentId: String, title: String, stepId: String) = transaction { now, _ ->
        require(stepId.isNotBlank() && title.isNotBlank())
        val parent = requireTask(parentId)
        require(parent.parentId == null)
        // Retrying the same submission after recreation must not add or journal it twice.
        val alreadyAdded = prepare("SELECT parent_uid,deleted_batch FROM tasks WHERE uid=?").use { row ->
            row.bindText(1, stepId)
            val found = row.step()
            if (found) require(!row.isNull(0) && row.getText(0) == parentId && row.isNull(1))
            found
        }
        if (!alreadyAdded) insertItem(parent.listId, title, "", null, false, null, parent.id, now, stepId)
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun renameStep(id: String, title: String) = transaction { now, _ ->
        val step = requireTask(id)
        require(step.parentId != null && title.isNotBlank())
        if (step.title != title.trim()) {
            write("UPDATE tasks SET title=? WHERE uid=?") { bindText(1, title.trim()); bindText(2, id) }
            changed(id, now)
        }
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun moveTasks(ids: List<String>, toList: String) = transaction { now, _ -> moveRoots(ids, toList, now) }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun deleteTasks(ids: List<String>) = transaction { now, _ -> tombstone(ids, null, now) }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun deleteList(id: String) = transaction { now, _ -> tombstone(emptyList(), id, now) }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun undoDelete(token: String) = transaction { now, _ -> restoreDeletion(token, now) }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun reorderTask(id: String, down: Boolean) = transaction { now, _ -> shiftTask(id, down, now) }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun reorderList(id: String, down: Boolean) = transaction { now, _ -> shiftList(id, down, now) }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun configureList(id: String, name: String, emoji: String, tone: ListTone, groupId: String?, sort: TaskSort,
        descending: Boolean, visibility: CompletedVisibility) = transaction { now, _ ->
        val fixed = requireList(id)
        require(name.isNotBlank() && emoji.length <= 32)
        groupId?.let { requireActiveGroup(it) }
        if (fixed) require(name == "Tasks" && groupId == null)
        val old = prepare("SELECT name,emoji,tone,group_uid FROM lists WHERE uid=?").use {
            it.bindText(1, id); check(it.step())
            listOf(it.getText(0), it.getText(1), it.getText(2), if (it.isNull(3)) null else it.getText(3))
        }
        write("UPDATE lists SET name=?,emoji=?,tone=?,group_uid=?,sort=?,descending=?,visibility=? WHERE uid=?") {
            bindText(1, name.trim()); bindText(2, emoji.trim()); bindText(3, tone.name); bindOptional(4, groupId)
            bindText(5, sort.name); bindLong(6, if (descending) 1 else 0); bindText(7, visibility.name); bindText(8, id)
        }
        if (old != listOf(name.trim(), emoji.trim(), tone.name, groupId)) log("list", id, "update", now)
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun createGroup(name: String) = transaction { now, _ ->
        require(name.isNotBlank())
        val id = Uuid.random().toString()
        write("INSERT INTO list_groups(uid,name) VALUES(?,?)") { bindText(1, id); bindText(2, name.trim()) }
        log("group", id, "create", now)
    }

    private fun SQLiteConnection.requireActiveGroup(id: String) {
        prepare("SELECT 1 FROM list_groups WHERE uid=? AND removed=0").use { it.bindText(1, id); check(it.step()) }
    }

    @HiddenFromObjC
    suspend fun renameGroup(id: String, name: String) = transaction { now, _ ->
        require(name.isNotBlank())
        requireActiveGroup(id)
        write("UPDATE list_groups SET name=? WHERE uid=?") { bindText(1, name.trim()); bindText(2, id) }
        log("group", id, "update", now)
    }

    @HiddenFromObjC
    suspend fun removeGroup(id: String) = transaction { now, _ ->
        requireActiveGroup(id)
        write("""INSERT INTO change_log(entity,uid,operation,changed_utc)
            SELECT 'list',uid,'update',? FROM lists WHERE group_uid=? AND deleted_batch IS NULL""") {
            bindText(1, now.toString()); bindText(2, id)
        }
        // Also detach hidden lists so a later list Undo cannot put them in a removed group.
        write("UPDATE lists SET group_uid=NULL WHERE group_uid=?") { bindText(1, id) }
        write("UPDATE list_groups SET removed=1 WHERE uid=?") { bindText(1, id) }
        log("group", id, "delete", now)
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun searchTaskIds(query: String): List<String> = access { _, _, _ -> search(query) }

    /** Return the latest board even on a mismatch so the editor can offer a choice without losing its draft. */
    @HiddenFromObjC
    suspend fun applyTextDraft(id: String, expected: String, text: String, isTitle: Boolean) = transaction { now, _ ->
        val value = if (isTitle) text.trim() else text
        require(!isTitle || value.isNotEmpty())
        val sql = if (isTitle) "UPDATE tasks SET title=? WHERE uid=? AND title=? AND deleted_batch IS NULL"
            else "UPDATE tasks SET notes=? WHERE uid=? AND notes=? AND deleted_batch IS NULL"
        if (value != expected) {
            write(sql) { bindText(1, value); bindText(2, id); bindText(3, expected) }
            if (prepare("SELECT changes()").use { it.step(); it.getLong(0) == 1L }) changed(id, now)
        }
    }

    /** A deleted task stays deleted on every peer; only the title and note go into a new local task. */
    @HiddenFromObjC
    suspend fun keepDeletedTaskDraft(id: String, copyId: String, text: String, isTitle: Boolean) = transaction { now, _ ->
        val (oldTitle, oldNotes) = prepare("SELECT title,notes FROM tasks WHERE uid=? AND deleted_batch IS NOT NULL").use {
            it.bindText(1, id); check(it.step()); it.getText(0) to it.getText(1)
        }
        val title = if (isTitle) text.trim() else oldTitle
        val notes = if (isTitle) oldNotes else text
        val inbox = prepare("SELECT uid FROM lists WHERE is_default=1").use { check(it.step()); it.getText(0) }
        // Activity recreation can outlive the write callback. A second tap must not duplicate the copy.
        val exists = prepare("SELECT list_uid,title,notes FROM tasks WHERE uid=?").use {
            it.bindText(1, copyId)
            if (!it.step()) false else { check(it.getText(0) == inbox && it.getText(1) == title && it.getText(2) == notes); true }
        }
        if (!exists) insertItem(inbox, title, notes, null, false, null, null, now, copyId)
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun setCompleted(id: String, completed: Boolean): TaskBoard = completeTasks(listOf(id), completed)

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun completeTasks(ids: List<String>, completed: Boolean): TaskBoard = transaction { now, today ->
        for (id in ids.distinct()) {
            val task = requireTask(id)
            if (task.isCompleted == completed) continue
            if (completed && task.repeatRule != null) advanceOccurrence(task, now, today)
            else write("UPDATE tasks SET completed_at=? WHERE uid=?") {
                if (completed) bindLong(1, now.toEpochMilliseconds()) else bindNull(1)
                bindText(2, id)
            }
            changed(id, now)
        }
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun setImportant(id: String, important: Boolean): TaskBoard = transaction { now, _ ->
        if (requireTask(id).isImportant != important) {
            write("UPDATE tasks SET priority=? WHERE uid=?") {
                bindLong(1, if (important) 1 else 0); bindText(2, id)
            }
            changed(id, now)
        }
    }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun saveDetails(id: String, title: String, notes: String, dueDate: String?, dayChange: DayChange): TaskBoard =
        editDetails(id, title, notes, dayChange) { dueDate }

    // Read untouched fields inside the write transaction, not from a screen's older snapshot.
    internal suspend fun editDetails(id: String, title: String? = null, notes: String? = null,
        dayChange: DayChange = DayChange.KEEP, deadline: (TaskItem) -> String? = TaskItem::dueDate): TaskBoard =
        transaction { now, today ->
            val old = requireTask(id)
            val nextTitle = title?.trim() ?: old.title
            val nextNotes = notes ?: old.notes
            val dueDate = deadline(old)
            require(nextTitle.isNotBlank())
            require(dueDate == null || LocalDate.parse(dueDate).toString() == dueDate)
            val pin = when (dayChange) { DayChange.ADD -> today; DayChange.REMOVE -> null; DayChange.KEEP -> old.pinnedOn }
            val dismissal = when (dayChange) {
                DayChange.ADD -> null
                DayChange.REMOVE -> today
                DayChange.KEEP -> old.dismissedOn
            }
            val taskChanged = old.title != nextTitle || old.notes != nextNotes || old.dueDate != dueDate || old.pinnedOn != pin
            if (taskChanged || old.dismissedOn != dismissal) {
                write("UPDATE tasks SET title=?,notes=?,due_date=?,pinned_on=?,dismissed_on=? WHERE uid=?") {
                    bindText(1, nextTitle); bindText(2, nextNotes); bindOptional(3, dueDate)
                    bindOptional(4, pin); bindOptional(5, dismissal); bindText(6, id)
                }
                // Dismissing an automatically included deadline is a device-local choice.
                if (taskChanged) changed(id, now)
            }
        }

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun setAppearance(value: Appearance): TaskBoard = setting("appearance", value.name)

    @HiddenFromObjC
    suspend fun setHomeLayout(value: HomeLayout): TaskBoard = setting("android_home_layout", value.name)

    @HiddenFromObjC
    suspend fun setListColorMode(value: ListColorMode): TaskBoard = setting("android_list_color_mode", value.name)

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun setShowCompleted(value: Boolean): TaskBoard = setting("show_completed", value.toString())

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun setCompletedCollapsed(view: String, collapsed: Boolean): TaskBoard = setting("collapsed:$view",collapsed.toString())

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun setFirstWeekday(iso: Int): TaskBoard = setting("week_start", iso.coerceIn(0,7).toString())

    @Throws(TaskStoreException::class, CancellationException::class)
    suspend fun pinToMyDay(id: String): TaskBoard = transaction { now, today ->
        val task = requireTask(id)
        if (task.pinnedOn != today || task.dismissedOn != null) {
            write("UPDATE tasks SET pinned_on=?,dismissed_on=NULL WHERE uid=?") { bindText(1,today); bindText(2,id) }
            changed(id,now)
        }
    }

    private suspend fun setting(key: String, value: String) = transaction { _, _ ->
        write("INSERT INTO settings(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value") {
            bindText(1, key); bindText(2, value)
        }
    }

    private suspend fun transaction(action: SQLiteConnection.(Instant, String) -> Unit): TaskBoard =
        access { now, today, zone -> action(now, today); board(today, zone) }

    internal suspend fun <T> access(action: SQLiteConnection.(Instant, String, TimeZone) -> T): T =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    driver.open(path).use { db ->
                        db.execSQL("PRAGMA foreign_keys=ON")
                        db.execSQL("PRAGMA busy_timeout=5000")
                        db.execSQL("BEGIN IMMEDIATE")
                        // Closing a connection with an uncommitted transaction rolls it back.
                        db.initialize()
                        val now = clock.now()
                        val zone = timeZone()
                        val today = now.toLocalDateTime(zone).date.toString()
                        val next = db.action(now, today, zone)
                        db.execSQL("COMMIT")
                        next
                    }
                } catch (ex: CalendarImportException) {
                    throw ex
                } catch (ex: DavPreconditionFailed) {
                    throw ex
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    throw TaskStoreException(ex)
                }
            }
        }
}
