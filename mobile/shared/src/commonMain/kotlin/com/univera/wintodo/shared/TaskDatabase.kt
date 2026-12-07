package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL
import kotlin.uuid.Uuid

internal inline fun SQLiteConnection.write(sql: String, bind: SQLiteStatement.() -> Unit = {}) {
    prepare(sql).use { statement -> statement.bind(); statement.step() }
}

internal fun SQLiteStatement.bindOptional(index: Int, value: String?) {
    if (value == null) bindNull(index) else bindText(index, value)
}

internal fun SQLiteConnection.initialize() {
    val version = prepare("PRAGMA user_version").use { check(it.step()); it.getLong(0) }
    check(version in 0L..8L) { "Unsupported mobile database version" }
    if (version == 0L) initializeV1()
    if (version < 2L) migrateV2()
    if (version < 3L) {
        execSQL("ALTER TABLE lists ADD COLUMN calendar_header TEXT")
        execSQL("ALTER TABLE tasks ADD COLUMN calendar_properties TEXT")
        execSQL("PRAGMA user_version=3")
    }
    if (version < 4L) {
        execSQL("ALTER TABLE tasks ADD COLUMN repeat_rule TEXT")
        execSQL("ALTER TABLE tasks ADD COLUMN reminder_uid TEXT")
        execSQL("ALTER TABLE tasks ADD COLUMN reminder_at_ms INTEGER CHECK ((reminder_at_ms IS NULL) = (reminder_uid IS NULL))")
        execSQL("CREATE UNIQUE INDEX task_reminder_uid ON tasks(reminder_uid) WHERE reminder_uid IS NOT NULL")
        execSQL("""CREATE INDEX task_pending_reminders ON tasks(reminder_at_ms)
            WHERE deleted_batch IS NULL AND completed_at IS NULL AND parent_uid IS NULL AND reminder_at_ms IS NOT NULL""")
        execSQL("""CREATE TABLE completion_history(id INTEGER PRIMARY KEY, task_uid TEXT NOT NULL REFERENCES tasks(uid),
            completed_utc TEXT NOT NULL, occurrence_due TEXT NOT NULL)""")
        execSQL("PRAGMA user_version=4")
    }
    if (version < 5L) migrateV5ListColors()
    if (version < 6L) migrateDavStore()
    if (version < 7L) {
        execSQL("ALTER TABLE list_groups ADD COLUMN removed INTEGER NOT NULL DEFAULT 0 CHECK(removed IN (0,1))")
        execSQL("PRAGMA user_version=7")
    }
    if (version < 8L) migrateDavPublication()
}

private fun SQLiteConnection.migrateV5ListColors() {
    // V4 retained unrecognized desktop colors in the original calendar header. Do not
    // restore the four previously editable colors: a user may have explicitly reset one.
    val added = setOf(ListTone.ORANGE, ListTone.YELLOW, ListTone.TEAL, ListTone.LIME,
        ListTone.PINK, ListTone.OLIVE, ListTone.GRAPHITE, ListTone.NAVY)
    val recovered = prepare("SELECT uid,calendar_header FROM lists WHERE tone='DEFAULT' AND calendar_header IS NOT NULL").use { rows ->
        buildMap {
            while (rows.step()) {
                val color = ListTone.fromCalendar(savedProperties(rows.getText(1)).get("X-WINTODO-LIST-COLOR"))
                if (color in added) put(rows.getText(0), color)
            }
        }
    }
    for ((id, tone) in recovered) write("UPDATE lists SET tone=? WHERE uid=?") {
        bindText(1, tone.name); bindText(2, id)
    }
    execSQL("PRAGMA user_version=5")
}

private fun SQLiteConnection.initializeV1() {
    execSQL("CREATE TABLE lists (uid TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, is_default INTEGER NOT NULL DEFAULT 0)")
    execSQL("CREATE UNIQUE INDEX one_default_list ON lists(is_default) WHERE is_default = 1")
    execSQL("""CREATE TABLE tasks (
        uid TEXT PRIMARY KEY NOT NULL, list_uid TEXT NOT NULL REFERENCES lists(uid),
        title TEXT NOT NULL, notes TEXT NOT NULL DEFAULT '', priority INTEGER NOT NULL DEFAULT 0,
        due_date TEXT, pinned_on TEXT, dismissed_on TEXT, completed_at INTEGER,
        created_utc TEXT NOT NULL, modified_utc TEXT NOT NULL, sequence INTEGER NOT NULL DEFAULT 0
    )""")
    execSQL("CREATE INDEX tasks_list ON tasks(list_uid)")
    execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)")
    execSQL("""CREATE TABLE change_log (id INTEGER PRIMARY KEY, entity TEXT NOT NULL,
        uid TEXT NOT NULL, operation TEXT NOT NULL, changed_utc TEXT NOT NULL)""")
    write("INSERT INTO lists(uid,name,is_default) VALUES(?,'Tasks',1)") { bindText(1, Uuid.random().toString()) }
    execSQL("PRAGMA user_version = 1")
}

private fun SQLiteConnection.migrateV2() {
    execSQL("CREATE TABLE list_groups (uid TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL)")
    execSQL("ALTER TABLE lists ADD COLUMN group_uid TEXT REFERENCES list_groups(uid)")
    execSQL("ALTER TABLE lists ADD COLUMN emoji TEXT NOT NULL DEFAULT ''")
    execSQL("ALTER TABLE lists ADD COLUMN tone TEXT NOT NULL DEFAULT 'DEFAULT'")
    execSQL("ALTER TABLE lists ADD COLUMN sort TEXT NOT NULL DEFAULT 'MANUAL'")
    execSQL("ALTER TABLE lists ADD COLUMN descending INTEGER NOT NULL DEFAULT 0")
    execSQL("ALTER TABLE lists ADD COLUMN visibility TEXT NOT NULL DEFAULT 'DEFAULT'")
    execSQL("ALTER TABLE lists ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
    execSQL("ALTER TABLE lists ADD COLUMN deleted_batch TEXT")
    execSQL("UPDATE lists SET position=rowid")
    execSQL("ALTER TABLE tasks ADD COLUMN parent_uid TEXT REFERENCES tasks(uid)")
    execSQL("ALTER TABLE tasks ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
    execSQL("ALTER TABLE tasks ADD COLUMN deleted_batch TEXT")
    // Preserve the v1 view order, including duplicate titles.
    execSQL("UPDATE tasks SET position=-rowid")
    execSQL("CREATE INDEX task_family ON tasks(parent_uid,position)")
    execSQL("CREATE VIRTUAL TABLE task_search USING fts5(title,notes,tokenize='unicode61 remove_diacritics 2')")
    execSQL("INSERT INTO task_search(rowid,title,notes) SELECT rowid,title,notes FROM tasks")
    execSQL("""CREATE TRIGGER task_search_insert AFTER INSERT ON tasks BEGIN
        INSERT INTO task_search(rowid,title,notes) VALUES(new.rowid,new.title,new.notes); END""")
    execSQL("""CREATE TRIGGER task_search_edit AFTER UPDATE OF title,notes ON tasks BEGIN
        UPDATE task_search SET title=new.title,notes=new.notes WHERE rowid=new.rowid; END""")
    execSQL("PRAGMA user_version=2")
}

private const val taskColumns = "uid,list_uid,title,notes,priority,due_date,pinned_on,dismissed_on,completed_at,parent_uid,position,created_utc,reminder_at_ms,reminder_uid,repeat_rule,modified_utc"

private fun SQLiteStatement.readTask() = TaskItem(
    getText(0), getText(1), getText(2), getText(3), getLong(4).toInt(),
    if (isNull(5)) null else getText(5), if (isNull(6)) null else getText(6),
    if (isNull(7)) null else getText(7), if (isNull(8)) null else getLong(8),
    if (isNull(9)) null else getText(9), getLong(10), getText(11),
    if (isNull(12)) null else getLong(12), if (isNull(13)) null else getText(13), if (isNull(14)) null else getText(14),
    modified = getText(15),
)

internal fun SQLiteConnection.pendingReminders(): List<TaskItem> =
    prepare("""SELECT $taskColumns FROM tasks WHERE deleted_batch IS NULL AND completed_at IS NULL
        AND parent_uid IS NULL AND reminder_at_ms IS NOT NULL ORDER BY reminder_at_ms,uid""").use {
        buildList { while (it.step()) add(it.readTask()) }
    }

internal fun SQLiteConnection.requireTask(id: String): TaskItem =
    prepare("SELECT $taskColumns FROM tasks WHERE uid=? AND deleted_batch IS NULL").use {
        it.bindText(1, id)
        check(it.step()) { "Task no longer exists" }
        it.readTask()
    }

internal fun SQLiteConnection.board(today: String, zone: kotlinx.datetime.TimeZone): TaskBoard {
    val lists = prepare("""SELECT uid,name,is_default,emoji,tone,group_uid,sort,descending,visibility FROM lists
        WHERE deleted_batch IS NULL ORDER BY is_default DESC,position,rowid""").use {
        buildList { while (it.step()) add(TaskCollection(it.getText(0), it.getText(1), it.getLong(2) != 0L,
            it.getText(3), ListTone.valueOf(it.getText(4)), if (it.isNull(5)) null else it.getText(5),
            TaskSort.valueOf(it.getText(6)), it.getLong(7) != 0L, CompletedVisibility.valueOf(it.getText(8)))) }
    }
    val tasks = prepare("SELECT $taskColumns FROM tasks WHERE deleted_batch IS NULL ORDER BY rowid DESC").use {
        buildList { while (it.step()) add(it.readTask()) }
    }
    val settings = prepare("SELECT key,value FROM settings").use {
        buildMap { while (it.step()) put(it.getText(0), it.getText(1)) }
    }
    val groups = prepare("SELECT uid,name FROM list_groups WHERE removed=0 ORDER BY rowid").use {
        buildList { while (it.step()) add(ListGroup(it.getText(0), it.getText(1))) }
    }
    return TaskBoard(lists, tasks, today,
        Appearance.entries.find { it.name == settings["appearance"] } ?: Appearance.SYSTEM,
        settings["show_completed"] != "false", groups, settings["undo_delete"], settings["week_start"]?.toIntOrNull() ?: 0, zone,
        settings.filter { (key,value) -> key.startsWith("collapsed:") && value == "true" }.keys.map { it.removePrefix("collapsed:") }.toSet(),
        homeLayout = HomeLayout.entries.find { it.name == settings["android_home_layout"] } ?: HomeLayout.LIST,
        listColorMode = ListColorMode.entries.find { it.name == settings["android_list_color_mode"] } ?: ListColorMode.LIST_COLORS,
        syncedListIds = prepare("SELECT list_uid FROM dav_bindings WHERE enabled=1").use { row ->
            buildSet { while (row.step()) add(row.getText(0)) }
        }, groupedTaskSources = if (settings.keys.any { it.startsWith(cloudTaskSource) })
            lists.firstOrNull { it.isDefault }?.let { groupedCloudSources(it.id) }.orEmpty() else emptySet())
}
