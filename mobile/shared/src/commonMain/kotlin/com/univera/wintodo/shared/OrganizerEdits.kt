package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlinx.datetime.LocalDate
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal fun SQLiteConnection.requireList(id: String): Boolean =
    prepare("SELECT is_default FROM lists WHERE uid=? AND deleted_batch IS NULL").use {
        it.bindText(1, id); check(it.step()) { "List no longer exists" }; it.getLong(0) == 1L
    }

internal fun SQLiteConnection.log(entity: String, id: String, op: String, now: Instant) {
    write("INSERT INTO change_log(entity,uid,operation,changed_utc) VALUES(?,?,?,?)") {
        bindText(1, entity); bindText(2, id); bindText(3, op); bindText(4, now.toString())
    }
}

internal fun SQLiteConnection.changed(id: String, now: Instant, op: String = "update") {
    write("UPDATE tasks SET modified_utc=?,sequence=sequence+1 WHERE uid=?") {
        bindText(1, now.toString()); bindText(2, id)
    }
    log("task", id, op, now)
}

private fun SQLiteConnection.ids(sql: String, bind: SQLiteStatement.() -> Unit): List<String> =
    prepare(sql).use { s -> s.bind(); buildList { while (s.step()) add(s.getText(0)) } }

private fun SQLiteConnection.nextPosition(list: String, parent: String?): Long {
    // Roots retain the preview's newest-first order; checklist steps append in entry order.
    val aggregate = if (parent == null) "COALESCE(MIN(position),0)-1" else "COALESCE(MAX(position),0)+1"
    return prepare("SELECT $aggregate FROM tasks WHERE list_uid=? AND parent_uid IS ?").use {
        it.bindText(1, list); it.bindOptional(2, parent); check(it.step()); it.getLong(0)
    }
}

internal fun SQLiteConnection.insertItem(list: String, title: String, notes: String, due: String?, important: Boolean,
    pin: String?, parent: String?, now: Instant, id: String = Uuid.random().toString()) {
    requireList(list)
    require(title.isNotBlank() && (due == null || LocalDate.parse(due).toString() == due))
    if (parent != null) require(requireTask(parent).let { it.parentId == null && it.listId == list })
    val position = nextPosition(list, parent)
    write("""INSERT INTO tasks(uid,list_uid,title,notes,priority,due_date,pinned_on,parent_uid,position,created_utc,modified_utc)
        VALUES(?,?,?,?,?,?,?,?,?,?,?)""") {
        bindText(1,id); bindText(2,list); bindText(3,title.trim()); bindText(4,notes); bindLong(5,if (important) 1 else 0)
        bindOptional(6,due); bindOptional(7,pin); bindOptional(8,parent); bindLong(9,position)
        bindText(10,now.toString()); bindText(11,now.toString())
    }
    log("task", id, "create", now)
}

private fun SQLiteConnection.liveChildren(id: String) =
    ids("SELECT uid FROM tasks WHERE parent_uid=? AND deleted_batch IS NULL ORDER BY position") { bindText(1,id) }

internal fun SQLiteConnection.moveRoots(ids: List<String>, destination: String, now: Instant) {
    requireList(destination)
    for (id in ids.distinct().asReversed()) {
        val root = requireTask(id)
        require(root.parentId == null)
        if (root.listId == destination) continue
        // Do not implement a remote move as an independent create and delete; Windows uses
        // a destination-first recoverable outbox (ADR-017). A move into a linked list from a
        // purely local list is a new conditional create; there is no remote source to lose.
        check(!davEnabled(root.listId)) { "Disconnect the source collection before moving tasks out of it" }
        write("DELETE FROM dav_resources WHERE task_uid IN (SELECT uid FROM tasks WHERE uid=? OR parent_uid=?)") {
            bindText(1,id); bindText(2,id)
        }
        val position = nextPosition(destination, null)
        write("UPDATE tasks SET list_uid=?,position=? WHERE uid=?") {
            bindText(1,destination); bindLong(2,position); bindText(3,id)
        }
        changed(id, now)
        for (child in liveChildren(id)) {
            write("UPDATE tasks SET list_uid=? WHERE uid=?") { bindText(1,destination); bindText(2,child) }
            changed(child, now)
        }
    }
}

internal fun SQLiteConnection.tombstone(selection: List<String>, list: String?, now: Instant) {
    val detached = list != null && hasDetachedDavBinding(list)
    val batch = (if (detached) LOCAL_LIST_MASK else "") + Uuid.random().toString()
    val victims = if (list != null) {
        require(!requireList(list)) { "The default list cannot be deleted" }
        check(!davEnabled(list)) { "Disconnect the collection before deleting the local list" }
        write("UPDATE lists SET deleted_batch=? WHERE uid=?") { bindText(1,batch); bindText(2,list) }
        log("list", list, "delete", now)
        if (detached) {
            // Removing the local copy is one list action, not a queued DELETE for every server task.
            // Keep member provenance, pending revisions and any earlier individual task tombstones.
            write("UPDATE tasks SET deleted_batch=? WHERE list_uid=? AND deleted_batch IS NULL") {
                bindText(1,batch); bindText(2,list)
            }
            emptyList()
        } else ids("SELECT uid FROM tasks WHERE list_uid=? AND deleted_batch IS NULL") { bindText(1,list) }
    } else {
        if (selection.isEmpty()) return
        buildSet { for (id in selection) { requireTask(id); add(id); addAll(liveChildren(id)) } }
    }
    for (id in victims) {
        write("UPDATE tasks SET deleted_batch=? WHERE uid=?") { bindText(1,batch); bindText(2,id) }
        changed(id, now, "delete")
    }
    write("INSERT OR REPLACE INTO settings(key,value) VALUES('undo_delete',?)") { bindText(1,batch) }
}

internal fun SQLiteConnection.restoreDeletion(token: String, now: Instant) {
    val latest = ids("SELECT value FROM settings WHERE key='undo_delete'") {}
    if (latest.singleOrNull() != token) return
    for (id in ids("SELECT uid FROM lists WHERE deleted_batch=?") { bindText(1,token) }) {
        write("UPDATE lists SET deleted_batch=NULL WHERE uid=?") { bindText(1,id) }
        log("list", id, "restore", now)
        if (hasDetachedDavBinding(id)) {
            // Undo the local-only mask without manufacturing newer local task revisions.
            write("UPDATE tasks SET deleted_batch=NULL WHERE list_uid=? AND deleted_batch=?") {
                bindText(1,id); bindText(2,token)
            }
        }
    }
    for (id in ids("SELECT uid FROM tasks WHERE deleted_batch=? ORDER BY parent_uid IS NOT NULL") { bindText(1,token) }) {
        // Follow a moved parent, but do not queue a step whose parent disappeared on the server.
        // Fail atomically so other members of this batch and the recovery token remain available.
        val target = prepare("""SELECT l.uid FROM tasks t LEFT JOIN tasks p ON p.uid=t.parent_uid
            JOIN lists l ON l.uid=COALESCE(p.list_uid,t.list_uid) WHERE t.uid=? AND l.deleted_batch IS NULL
            AND (t.parent_uid IS NULL OR (p.uid IS NOT NULL AND p.deleted_batch IS NULL))""").use { s ->
            s.bindText(1,id); check(s.step()) { "The parent task or list is no longer available" }; s.getText(0)
        }
        write("UPDATE tasks SET deleted_batch=NULL,list_uid=? WHERE uid=?") {
            bindText(1,target); bindText(2,id)
        }
        changed(id, now, "restore")
    }
    write("DELETE FROM settings WHERE key='undo_delete'")
}

private fun SQLiteConnection.neighbor(id: String, down: Boolean, sql: String, bind: SQLiteStatement.() -> Unit):
    Pair<Pair<String,Long>,Pair<String,Long>>? {
    val siblings = prepare(sql).use { s -> s.bind(); buildList { while (s.step()) add(s.getText(0) to s.getLong(1)) } }
    val from = siblings.indexOfFirst { it.first == id }
    if (from < 0) return null
    val to = siblings.getOrNull(from + if (down) 1 else -1) ?: return null
    return siblings[from] to to
}

internal fun SQLiteConnection.shiftTask(id: String, down: Boolean, now: Instant) {
    val item = requireTask(id)
    val (from,to) = neighbor(id, down, """SELECT uid,position FROM tasks WHERE list_uid=? AND parent_uid IS ?
        AND deleted_batch IS NULL AND (parent_uid IS NOT NULL OR completed_at IS NULL) ORDER BY position,rowid""") {
        bindText(1,item.listId); bindOptional(2,item.parentId)
    } ?: return
    for ((uid,pos) in listOf(from.first to to.second, to.first to from.second)) {
        write("UPDATE tasks SET position=? WHERE uid=?") { bindLong(1,pos); bindText(2,uid) }
        changed(uid,now)
    }
}

internal fun SQLiteConnection.shiftList(id: String, down: Boolean, now: Instant) {
    require(!requireList(id))
    val (from,to) = neighbor(id, down, """SELECT uid,position FROM lists WHERE is_default=0 AND deleted_batch IS NULL
        AND group_uid IS (SELECT group_uid FROM lists WHERE uid=?) ORDER BY position,rowid""") { bindText(1,id) } ?: return
    for ((uid,pos) in listOf(from.first to to.second,to.first to from.second)) {
        write("UPDATE lists SET position=? WHERE uid=?") { bindLong(1,pos); bindText(2,uid) }
        log("list",uid,"update",now)
    }
}

internal fun SQLiteConnection.search(query: String): List<String> {
    // Bind literal prefix tokens. User punctuation and FTS operators are never executed as syntax.
    val words = query.take(512).map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        .split(' ').filter(String::isNotEmpty).take(16)
    if (words.isEmpty()) return emptyList()
    return ids("""SELECT COALESCE(t.parent_uid,t.uid) FROM task_search JOIN tasks t ON t.rowid=task_search.rowid
        WHERE task_search MATCH ? AND t.deleted_batch IS NULL ORDER BY rank,t.rowid""") {
        bindText(1,words.joinToString(" AND ") { "\"$it\"*" })
    }.distinct()
}
