@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)

package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL
import kotlinx.coroutines.sync.withLock
import kotlin.native.HiddenFromObjC
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal fun SQLiteConnection.migrateDavStore() {
    execSQL("""CREATE TABLE dav_bindings(list_uid TEXT PRIMARY KEY REFERENCES lists(uid), account TEXT NOT NULL,
        collection TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1, token TEXT, UNIQUE(account,collection))""")
    execSQL("""CREATE TABLE dav_inventory(list_uid TEXT NOT NULL REFERENCES dav_bindings(list_uid) ON DELETE CASCADE,
        href TEXT NOT NULL, etag TEXT NOT NULL, PRIMARY KEY(list_uid,href))""")
    execSQL("""CREATE TABLE dav_resources(task_uid TEXT PRIMARY KEY REFERENCES tasks(uid), list_uid TEXT NOT NULL
        REFERENCES dav_bindings(list_uid) ON DELETE CASCADE, href TEXT NOT NULL, etag TEXT, header TEXT NOT NULL,
        ack INTEGER NOT NULL DEFAULT 0, attempt_rev INTEGER, attempt_body TEXT, UNIQUE(list_uid,href))""")
    execSQL("CREATE INDEX change_by_entity_uid ON change_log(entity,uid,id)")
    execSQL("PRAGMA user_version=6")
}

@HiddenFromObjC suspend fun TaskRepository.bindDavCollection(accountId: String, href: String, name: String): String =
    davMutex.withLock {
        require(accountId.isNotBlank() && href.endsWith('/') && name.isNotBlank())
        access { now, _, _ ->
            val existing = prepare("""SELECT b.list_uid,l.deleted_batch FROM dav_bindings b
                JOIN lists l ON b.list_uid=l.uid WHERE b.account=? AND b.collection=?""").use { s ->
                s.bindText(1,accountId); s.bindText(2,href); if (s.step()) s.getText(0) to s.textOrNull(1) else null
            }
            if (existing != null) {
                val (list, removed) = existing
                if (removed != null) {
                    // Older builds could reserve an href for a new step before its parent was
                    // available. A bare href is not evidence that the step ever reached the server.
                    // Limit cleanup to this local-list mask: keep remote and individual tombstones.
                    write("""DELETE FROM dav_resources WHERE list_uid=? AND etag IS NULL AND ack=0
                        AND attempt_rev IS NULL AND attempt_body IS NULL AND task_uid IN
                        (SELECT uid FROM tasks WHERE list_uid=? AND deleted_batch=?)""") {
                        bindText(1,list); bindText(2,list); bindText(3,removed)
                    }
                    write("UPDATE lists SET deleted_batch=NULL WHERE uid=?") { bindText(1,list) }
                    log("list",list,"restore",now)
                    // Reopen only members of this exact remote collection hidden by the list deletion.
                    // Keep deliberate task deletions and discarded, never-published local items hidden.
                    write("""UPDATE tasks SET deleted_batch=NULL WHERE list_uid=? AND deleted_batch=?
                        AND uid IN (SELECT d.task_uid FROM dav_resources d WHERE d.list_uid=? AND NOT ($UNCONFIRMED_DAV_CREATE))""") {
                        bindText(1,list); bindText(2,removed); bindText(3,list)
                    }
                    // A currently offered Undo can still recover any local-only tasks the user discarded.
                    write("""DELETE FROM settings WHERE key='undo_delete' AND value=?
                        AND NOT EXISTS (SELECT 1 FROM tasks WHERE deleted_batch=?)""") {
                        bindText(1,removed); bindText(2,removed)
                    }
                }
                write("UPDATE dav_bindings SET enabled=1 WHERE list_uid=?") { bindText(1,list) }; list
            } else insertRemoteCalendar(accountId,href,name)
        }
    }

internal fun SQLiteConnection.insertRemoteCalendar(account: String, href: String, name: String): String {
    val id = Uuid.random().toString()
    write("INSERT INTO lists(uid,name,position) SELECT ?,?,COALESCE(MAX(position),0)+1 FROM lists") {
        bindText(1,id); bindText(2,name.trim())
    }
    write("INSERT INTO dav_bindings(list_uid,account,collection) VALUES(?,?,?)") {
        bindText(1,id); bindText(2,account); bindText(3,href)
    }
    return id
}

@HiddenFromObjC suspend fun TaskRepository.davCollections(accountId: String): List<DavBinding> = access { _, _, _ ->
    prepare("""SELECT b.list_uid,b.collection,l.name FROM dav_bindings b JOIN lists l ON l.uid=b.list_uid
        WHERE b.enabled=1 AND b.account=? AND l.deleted_batch IS NULL ORDER BY l.position""").use { s ->
        s.bindText(1,accountId); buildList { while (s.step()) add(DavBinding(s.getText(0),s.getText(1),s.getText(2))) }
    }
}

@HiddenFromObjC suspend fun TaskRepository.unbindDavAccount(accountId: String): Unit = davMutex.withLock {
    access { _, _, _ -> write("UPDATE dav_bindings SET enabled=0 WHERE account=?") { bindText(1,accountId) } }
}

/** Reconciles a synced collection confirmed missing (404) on the server: soft-deletes it
 * locally when clean, or detaches its DAV binding if unsynced offline edits exist. */
@HiddenFromObjC suspend fun TaskRepository.reconcileRemotelyDeletedCollection(
    accountId: String, listId: String, expectedHref: String
): Boolean = davMutex.withLock {
    access { now, _, _ ->
        val isDefault = prepare("""SELECT l.is_default FROM dav_bindings b JOIN lists l ON l.uid=b.list_uid
            WHERE b.list_uid=? AND b.account=? AND b.collection=? AND b.enabled=1 AND l.deleted_batch IS NULL""").use { s ->
            s.bindText(1,listId); s.bindText(2,accountId); s.bindText(3,expectedHref)
            if (s.step()) s.getLong(0) != 0L else return@access false
        }
        val preserveAsLocal = isDefault || dirtyDavItems(listId).isNotEmpty()
        write("DELETE FROM dav_bindings WHERE list_uid=?") { bindText(1,listId) }
        if (!preserveAsLocal) {
            val batch = "remote-delete:${Uuid.random()}"
            write("UPDATE lists SET deleted_batch=? WHERE uid=? AND deleted_batch IS NULL") {
                bindText(1,batch); bindText(2,listId)
            }
            write("UPDATE tasks SET deleted_batch=? WHERE list_uid=? AND deleted_batch IS NULL") {
                bindText(1,batch); bindText(2,listId)
            }
            log("list",listId,"delete",now)
        }
        true
    }
}

/** Android backs up tasks but not account credentials. Retain a restored calendar's identity and
 * pending edits while making it usable offline until its owner explicitly reconnects it. */
@HiddenFromObjC suspend fun TaskRepository.detachDavAccountsMissingFromVault(available: Set<String>): Boolean =
    davMutex.withLock {
        access { _, _, _ ->
            val missing = prepare("SELECT DISTINCT account FROM dav_bindings WHERE enabled=1").use { s ->
                buildList { while (s.step()) s.getText(0).let { if (it !in available) add(it) } }
            }
            for (account in missing) write("UPDATE dav_bindings SET enabled=0 WHERE account=?") { bindText(1,account) }
            missing.isNotEmpty()
        }
    }

internal fun SQLiteConnection.davCollection(list: String) =
    prepare("SELECT collection FROM dav_bindings WHERE list_uid=? AND enabled=1").use { s ->
        s.bindText(1,list); check(s.step()) { "Collection is not connected" }; s.getText(0)
    }

/** Compare a home-listing hint against the checkpoints committed by the sync engine, without
 * reading each task or advancing the cursor from a hint. */
@HiddenFromObjC suspend fun TaskRepository.davCollectionTokens(accountId: String): Map<String,String> = access { _, _, _ ->
    prepare("SELECT collection,token FROM dav_bindings WHERE account=? AND enabled=1 AND token IS NOT NULL").use { s ->
        s.bindText(1,accountId); buildMap { while (s.step()) put(s.getText(0),s.getText(1)) }
    }
}
internal fun SQLiteConnection.davEnabled(list: String) =
    prepare("SELECT 1 FROM dav_bindings WHERE list_uid=? AND enabled=1").use { it.bindText(1,list); it.step() }
internal fun SQLiteConnection.hasDetachedDavBinding(list: String) =
    prepare("SELECT 1 FROM dav_bindings WHERE list_uid=? AND enabled=0").use { it.bindText(1,list); it.step() }

internal fun SQLiteConnection.checkpoint(list: String): DavCheckpoint? {
    val token = prepare("SELECT token FROM dav_bindings WHERE list_uid=? AND enabled=1").use { s ->
        s.bindText(1,list); check(s.step()); s.textOrNull(0)
    } ?: return null
    val rows = prepare("SELECT href,etag FROM dav_inventory WHERE list_uid=?").use { s ->
        s.bindText(1,list); buildMap { while (s.step()) put(s.getText(0),s.getText(1)) }
    }
    return DavCheckpoint(token,rows)
}
internal fun SQLiteConnection.saveCheckpoint(list: String, current: DavCheckpoint, old: DavCheckpoint?) {
    val token = prepare("SELECT token FROM dav_bindings WHERE list_uid=? AND enabled=1").use { s ->
        s.bindText(1,list); check(s.step()); s.textOrNull(0)
    }
    // A second store can finish inventory while this one is waiting for the network.
    // Never apply a stale delta to a checkpoint other than the one it was requested from.
    if (token != old?.token) throw DavPreconditionFailed()
    val prior = old?.entries.orEmpty()
    if (current.token == null) {
        // No server cursor: a future pass will enumerate from scratch.
        if (old != null) write("DELETE FROM dav_inventory WHERE list_uid=?") { bindText(1,list) }
    } else {
        for (href in prior.keys - current.entries.keys)
            write("DELETE FROM dav_inventory WHERE list_uid=? AND href=?") { bindText(1,list); bindText(2,href) }
        for ((href, tag) in current.entries) if (tag != prior[href])
            write("INSERT OR REPLACE INTO dav_inventory(list_uid,href,etag) VALUES(?,?,?)") {
                bindText(1,list); bindText(2,href); bindText(3,tag)
            }
    }
    if (current.token != old?.token) write("UPDATE dav_bindings SET token=? WHERE list_uid=?") {
        bindOptional(1,current.token); bindText(2,list)
    }
}

private const val defaultHeader = "VERSION:2.0\r\nPRODID:-//Wintodo//Wintodo Mobile//EN\r\n"
private const val revision = "(SELECT COALESCE(MAX(j.id),0) FROM change_log j WHERE j.entity='task' AND j.uid=t.uid)"
internal data class DavState(val uid: String, val list: String, val href: String, val tag: String?, val ack: Long,
    val attempted: Long?, val body: String?, val header: String, val revision: Long, val title: String, val deleteBatch: String?,
    val parentId: String?) {
    val deleted get() = deleteBatch != null
    val discardedCreate get() = deleteBatch?.startsWith(LOCAL_LIST_MASK) == true &&
        tag == null && ack == 0L && attempted != null && body != null
}
private fun CalendarTask.version(parentTitle: String?) =
    DavConflictVersion(title,notes,due,completed != null,priority in 1..4,reminderAt?.toEpochMilliseconds(),repeatRule,
        pin,parent,parentTitle)
internal fun SQLiteConnection.davConflict(state: DavState, tag: String?, remote: CalendarTask?, absent: Set<String> = emptySet()): DavConflict {
    fun parentTitle(id: String?) = id?.let {
        prepare("SELECT title FROM tasks WHERE uid=? AND list_uid=?").use { s ->
            s.bindText(1,it); s.bindText(2,state.list); if (s.step()) s.getText(0) else null
        }
    }
    val local = if (state.deleted) null else requireTask(state.uid).let {
        DavConflictVersion(it.title,it.notes,it.dueDate,it.isCompleted,it.isImportant,it.reminderAtMillis,it.repeatRule,
            it.pinnedOn,it.parentId,parentTitle(it.parentId))
    }
    val other = remote?.version(parentTitle(remote.parent))
    val needed = if (remote == null && local != null) liveDavParent(state)?.takeIf { it.href in absent }?.restoreSnapshot()
        else requiredDavParent(state,remote?.parent)
    return DavConflict(state.href,state.title,state.revision,tag,local,other,needed,localBaseEtag = state.tag)
}
private fun SQLiteConnection.boundDavParent(step: DavState): DavState? {
    if (step.parentId == null) return null
    return prepare("SELECT href FROM dav_resources WHERE list_uid=? AND task_uid=?").use { row ->
        row.bindText(1,step.list); row.bindText(2,step.parentId)
        if (row.step()) davState(step.list,row.getText(0)) else null
    }?.takeIf { it.parentId == null }
}
internal fun SQLiteConnection.liveDavParent(step: DavState) = boundDavParent(step)?.takeIf { !step.deleted && !it.deleted }
internal fun SQLiteConnection.requiredDavParent(step: DavState, parentUid: String?): DavParentRestore? {
    if (!step.deleted || parentUid == null) return null
    // Only the parent removed in this same family deletion. Keeping a step must not undo
    // some other deletion, move it back to another parent, or resurrect a foreign UID.
    return prepare("""SELECT d.href FROM tasks s JOIN tasks p ON p.list_uid=s.list_uid
        JOIN dav_resources d ON d.task_uid=p.uid AND d.list_uid=p.list_uid
        WHERE s.uid=? AND s.list_uid=? AND p.uid=? AND p.parent_uid IS NULL AND p.deleted_batch=s.deleted_batch""").use { row ->
        row.bindText(1,step.uid); row.bindText(2,step.list); row.bindText(3,parentUid)
        if (row.step()) davState(step.list,row.getText(0)) else null
    }?.restoreSnapshot()
}
internal fun DavState.restoreSnapshot() = DavParentRestore(uid,href,revision,tag)

private fun SQLiteConnection.unseenDavStep(list: String, task: CalendarTask, href: String, etag: String): DavConflict? {
    val parent = prepare("""SELECT d.href FROM tasks t JOIN dav_resources d ON d.task_uid=t.uid AND d.list_uid=t.list_uid
        WHERE t.uid=? AND t.list_uid=? AND t.parent_uid IS NULL AND t.deleted_batch IS NOT NULL
        AND t.deleted_batch NOT GLOB '${LOCAL_LIST_MASK}*' AND $revision>d.ack""").use { row ->
        row.bindText(1,task.parent ?: return null); row.bindText(2,list)
        if (row.step()) davState(list,row.getText(0)) else null
    } ?: return null
    return DavConflict(href,task.title,0,etag,null,task.version(parent.title),parent.restoreSnapshot(),task.uid)
}

internal fun SQLiteConnection.deleteReviewedDavStep(uid: String, parentUid: String, now: Instant) {
    write("UPDATE tasks SET deleted_batch=(SELECT deleted_batch FROM tasks WHERE uid=?) WHERE uid=?") {
        bindText(1,parentUid); bindText(2,uid)
    }
    changed(uid,now,"delete")
}

internal fun SQLiteConnection.restoreDavParent(list: String, parent: DavParentRestore, remote: DavObject?,
    calendar: TaskCalendar?, now: Instant) {
    val state = davState(list,parent.href) ?: throw DavPreconditionFailed()
    if (state.discardedCreate) throw DavPreconditionFailed()
    // Preserve independent parent edits. If the phone only deleted an otherwise unchanged
    // parent, restoring its exact server copy also preserves SEQUENCE, timestamps and opaque fields.
    val hadEarlierEdits = prepare("""SELECT 1 FROM change_log WHERE entity='task' AND uid=? AND id>? AND id<? LIMIT 1""").use {
        it.bindText(1,parent.uid); it.bindLong(2,state.ack); it.bindLong(3,state.revision); it.step()
    }
    if (remote != null && remote.etag == state.tag && !hadEarlierEdits) {
        val result = pullDav(list,state.href,remote,calendar,now,expectedTag = state.tag,replaceLocal = true)
        if (!result.applied) throw DavPreconditionFailed()
    } else {
        // The kept step requires a live parent, but does not authorize adopting a different
        // version of it. Retain its local fields and original ETag for separate conditional sync.
        write("UPDATE tasks SET deleted_batch=NULL WHERE uid=?") { bindText(1,state.uid) }
        resetDavAttempt(state,state.tag)
        changed(state.uid,now,"restore")
    }
}
internal data class DavAttempt(val uid:String,val list:String,val href:String,val base:String?,val revision:Long,val body:String?)
internal data class PullResult(val applied:Boolean = false,val blocked:Boolean = false,val conflict:DavConflict? = null)
private fun SQLiteStatement.textOrNull(i: Int) = if (isNull(i)) null else getText(i)
internal fun SQLiteConnection.resourceTags(list:String): Map<String,String?> =
    prepare("SELECT href,etag FROM dav_resources WHERE list_uid=?").use { s ->
        s.bindText(1,list); buildMap { while (s.step()) put(s.getText(0),s.textOrNull(1)) }
    }
internal fun SQLiteConnection.davState(list:String, href:String): DavState? =
    prepare("""SELECT d.task_uid,d.etag,d.ack,d.attempt_rev,d.attempt_body,d.header,$revision,t.title,t.deleted_batch,t.parent_uid
        FROM dav_resources d JOIN tasks t ON t.uid=d.task_uid AND t.list_uid=d.list_uid WHERE d.list_uid=? AND d.href=?""").use { s ->
        s.bindText(1,list); s.bindText(2,href); if (!s.step()) null else DavState(s.getText(0),list,href,s.textOrNull(1),
            s.getLong(2),if(s.isNull(3)) null else s.getLong(3),s.textOrNull(4),s.getText(5),s.getLong(6),s.getText(7),s.textOrNull(8),s.textOrNull(9))
    }
internal fun SQLiteConnection.missingInChildOrder(list:String, hrefs:Set<String>) =
    prepare("""SELECT d.href,d.task_uid FROM dav_resources d JOIN tasks t ON t.uid=d.task_uid WHERE d.list_uid=?
        ORDER BY t.parent_uid IS NULL""").use { s ->
        s.bindText(1,list); buildList { while (s.step()) s.getText(0).let { if (it in hrefs) add(it to s.getText(1)) } }
    }
private const val pendingDavWrite = "((d.task_uid IS NULL AND t.deleted_batch IS NULL) OR d.attempt_rev IS NOT NULL OR $revision > d.ack)"

/** Local edits wake just the collections that need to send writes. */
@HiddenFromObjC suspend fun TaskRepository.dirtyDavLists(): Set<String> = access { _, _, _ ->
    prepare("""SELECT b.list_uid FROM dav_bindings b WHERE b.enabled=1 AND EXISTS (
        SELECT 1 FROM tasks t LEFT JOIN dav_resources d ON d.task_uid=t.uid WHERE t.list_uid=b.list_uid AND $pendingDavWrite)""").use {
        buildSet { while (it.step()) add(it.getText(0)) }
    }
}

internal fun SQLiteConnection.dirtyDavItems(list:String): List<String> =
    prepare("""SELECT t.uid FROM tasks t LEFT JOIN dav_resources d ON d.task_uid=t.uid WHERE t.list_uid=?
        AND $pendingDavWrite
        ORDER BY CASE WHEN t.deleted_batch IS NOT NULL AND t.parent_uid IS NOT NULL THEN 0
        WHEN t.deleted_batch IS NOT NULL THEN 3 WHEN t.parent_uid IS NULL THEN 1 ELSE 2 END""").use { s ->
        s.bindText(1,list); buildList { while(s.step()) add(s.getText(0)) }
    }

internal fun SQLiteConnection.prepareDavWrite(list:String, uid:String, now:Instant, retainForStep:Boolean = false,
    absent: Set<String> = emptySet()): DavAttempt? {
    val base = davCollection(list)
    val priorHref = prepare("SELECT href FROM dav_resources WHERE list_uid=? AND task_uid=?").use { s ->
        s.bindText(1,list); s.bindText(2,uid); if(s.step()) s.getText(0) else null
    }
    var state = (if (priorHref == null) {
        prepare("""SELECT $revision,t.title,t.parent_uid,l.calendar_header FROM tasks t JOIN lists l ON l.uid=t.list_uid
            WHERE t.list_uid=? AND t.uid=? AND t.deleted_batch IS NULL""").use { s ->
            s.bindText(1,list); s.bindText(2,uid)
            if (!s.step()) null else DavState(uid,list,base + Uuid.random().toString() + ".ics",null,0,
                null,null,s.textOrNull(3) ?: defaultHeader,s.getLong(0),s.getText(1),null,s.textOrNull(2))
        }
    } else davState(list,priorHref)) ?: return null
    val href = state.href
    if (state.discardedCreate) return null
    if (state.attempted != null && state.body == null && !state.deleted && state.revision > state.attempted) {
        // A later local restore supersedes the queued deletion. The next write still uses the
        // last observed ETag; a DELETE already accepted by the server is reconciled during pull.
        resetDavAttempt(state,state.tag)
        state = state.copy(attempted = null)
    }
    if ((if (state.attempted != null) state.body == null else state.deleted) && (retainForStep ||
        prepare("""SELECT 1 FROM tasks c JOIN dav_resources d ON d.task_uid=c.uid AND d.list_uid=c.list_uid
            WHERE c.list_uid=? AND c.parent_uid=? AND (d.etag IS NOT NULL OR d.attempt_body IS NOT NULL) LIMIT 1""").use {
            it.bindText(1,list); it.bindText(2,uid); it.step()
        })) return null // A child must have acknowledged its deletion first, even after a 412 or a restart.
    if (state.parentId != null && (if (state.attempted != null) state.body != null else !state.deleted)) {
        val parent = boundDavParent(state)
        if (parent?.tag == null || parent.href in absent) return null
    }
    state.attempted?.let { return DavAttempt(uid,list,href,state.tag,it,state.body) }
    if (state.revision <= state.ack) return null
    val body = if (state.deleted) null else renderTasks(list,now,state.header,uid)
    // A local task gets a durable remote identity only with its first actual write attempt.
    if (priorHref == null) write("INSERT INTO dav_resources(task_uid,list_uid,href,header,attempt_rev,attempt_body) VALUES(?,?,?,?,?,?)") {
        bindText(1,uid); bindText(2,list); bindText(3,href); bindText(4,state.header)
        bindLong(5,state.revision); bindOptional(6,body)
    } else write("UPDATE dav_resources SET attempt_rev=?,attempt_body=? WHERE task_uid=?") {
        bindLong(1,state.revision); bindOptional(2,body); bindText(3,uid)
    }
    return DavAttempt(uid,list,href,state.tag,state.revision,body)
}
/** Persist the exact phone version explicitly approved to recreate an absent resource, even
 * for a server-imported parent whose local journal revision is still zero. */
internal fun SQLiteConnection.queueDavCreate(state: DavState, now: Instant): DavAttempt {
    val body = renderTasks(state.list,now,state.header,state.uid)
    write("UPDATE dav_resources SET etag=NULL,attempt_rev=?,attempt_body=? WHERE list_uid=? AND task_uid=?") {
        bindLong(1,state.revision); bindText(2,body); bindText(3,state.list); bindText(4,state.uid)
    }
    return DavAttempt(state.uid,state.list,state.href,null,state.revision,body)
}
internal fun SQLiteConnection.acknowledgeDav(attempt:DavAttempt, tag:String?) {
    write("""UPDATE dav_resources SET etag=?,ack=?,attempt_rev=NULL,attempt_body=NULL
        WHERE list_uid=? AND task_uid=? AND href=? AND etag IS ? AND attempt_rev=? AND attempt_body IS ?""") {
        bindOptional(1,tag); bindLong(2,attempt.revision); bindText(3,attempt.list); bindText(4,attempt.uid)
        bindText(5,attempt.href); bindOptional(6,attempt.base); bindLong(7,attempt.revision); bindOptional(8,attempt.body)
    }
    if (prepare("SELECT changes()").use { it.step(); it.getLong(0) } != 1L) throw DavPreconditionFailed()
}

internal fun SQLiteConnection.acknowledgeRecoveredDav(state: DavState, item: DavObject?, calendar: TaskCalendar?) {
    acknowledgeDav(DavAttempt(state.uid,state.list,state.href,state.tag,state.attempted!!,state.body),item?.etag)
    // Keep the accepted server's raw spelling and folding on future edits. If another
    // local revision is already pending, leave its current template and fields alone.
    if (state.attempted == state.revision && calendar != null && state.body != item?.body) {
        write("UPDATE tasks SET calendar_properties=? WHERE uid=? AND list_uid=?") {
            bindText(1,calendar.tasks.single().properties.raw()); bindText(2,state.uid); bindText(3,state.list)
        }
        write("UPDATE dav_resources SET header=? WHERE task_uid=? AND list_uid=?") {
            bindText(1,calendar.header.raw()); bindText(2,state.uid); bindText(3,state.list)
        }
    }
}
internal fun SQLiteConnection.resetDavAttempt(state:DavState, tag:String?) {
    write("UPDATE dav_resources SET etag=?,attempt_rev=NULL,attempt_body=NULL WHERE task_uid=?") {
        bindOptional(1,tag); bindText(2,state.uid)
    }
}

/** Caller has fetched the resource but local edits may have happened since then. Only a reviewed or clean
 * local revision can be replaced. Pulls never create outbound journal entries. */
internal fun SQLiteConnection.pullDav(list:String, href:String, item:DavObject?, calendar:TaskCalendar?,
    now:Instant, expectedTag:String?, replaceLocal:Boolean = false, absentHrefs:Set<String> = emptySet(),
    reviewedDeletedParent:String? = null): PullResult {
    if (!davEnabled(list)) throw DavPreconditionFailed()
    val state = davState(list,href)
    if (state?.discardedCreate == true) return PullResult(blocked = true)
    // A second repository instance can have committed a newer server revision during our GET.
    if (state?.tag != expectedTag) return PullResult(blocked = state?.tag != item?.etag)
    val task = calendar?.tasks?.single()
    if (state != null) {
        if (task != null && task.uid != state.uid) return PullResult(blocked = true)
        if (!replaceLocal && state.attempted != null && sameDavPayload(state.body,item?.body)) {
            // A previous PUT/DELETE succeeded just before process death.
            acknowledgeRecoveredDav(state,item,calendar)
            return PullResult()
        }
        if (!replaceLocal && state.tag == item?.etag) return PullResult()
        if (!replaceLocal && (state.revision > state.ack || state.attempted != null) && !(state.deleted && item == null))
            return PullResult(conflict = davConflict(state,item?.etag,task,absentHrefs))
    }
    if (task == null) {
        if (state == null) return PullResult()
        // A dirty/unseen step may still require its parent. Never orphan it by consuming a remote deletion.
        if (hasLiveChildren(state.uid)) return PullResult(blocked = true)
        write("UPDATE tasks SET deleted_batch=COALESCE(deleted_batch,?) WHERE uid=?") {
            bindText(1,"dav:" + Uuid.random().toString()); bindText(2,state.uid)
        }
        write("UPDATE dav_resources SET etag=NULL,ack=?,attempt_rev=NULL,attempt_body=NULL WHERE task_uid=?") {
            bindLong(1,state.revision); bindText(2,state.uid)
        }
        return PullResult(applied = !state.deleted)
    }
    val moved = if (state == null && prepare("SELECT 1 FROM tasks WHERE uid=? OR reminder_uid=?").use {
        it.bindText(1,task.uid); it.bindText(2,task.uid); it.step() }) {
        // Another href claiming a UID is not proof of a move. Require the old member's absence,
        // a clean journal, and the same connected account. Local-only/foreign UIDs never qualify.
        val source = prepare("""SELECT d.list_uid,d.href FROM dav_resources d JOIN dav_bindings src ON src.list_uid=d.list_uid
            JOIN dav_bindings dst ON dst.list_uid=? AND dst.account=src.account
            WHERE d.task_uid=? AND src.enabled=1 AND dst.enabled=1""").use { s ->
            s.bindText(1,list); s.bindText(2,task.uid); if(s.step()) s.getText(0) to s.getText(1) else null
        }?.let { (oldList, oldHref) -> davState(oldList,oldHref) }
        if (source == null || source.attempted != null || source.revision != source.ack ||
            !((source.list == list && source.href in absentHrefs) || (source.deleted && source.tag == null)))
            return PullResult(blocked = true)
        source
    } else null
    val parent = task.parent
    if (parent != null && hasLiveChildren(task.uid)) return PullResult(blocked = true)
    if (parent != null && parent != reviewedDeletedParent && !prepare("""SELECT 1 FROM tasks
        WHERE list_uid=? AND uid=? AND parent_uid IS NULL AND deleted_batch IS NULL""").use {
            it.bindText(1,list); it.bindText(2,parent); it.step() }) {
        if (!replaceLocal && state == null && moved == null)
            unseenDavStep(list,task,href,item!!.etag)?.let { return PullResult(conflict = it) }
        return PullResult(blocked = true)
    }
    if (task.reminderUid != null && prepare("SELECT 1 FROM tasks WHERE uid=? OR (reminder_uid=? AND uid<>?)").use {
        it.bindText(1,task.reminderUid); it.bindText(2,task.reminderUid); it.bindText(3,task.uid); it.step()
    }) return PullResult(blocked = true)

    write("""INSERT INTO tasks(uid,list_uid,title,notes,priority,due_date,pinned_on,parent_uid,position,completed_at,
        created_utc,modified_utc,sequence,calendar_properties,repeat_rule,reminder_at_ms,reminder_uid)
        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(uid) DO UPDATE SET
        list_uid=excluded.list_uid,title=excluded.title,notes=excluded.notes,priority=excluded.priority,due_date=excluded.due_date,
        pinned_on=excluded.pinned_on,parent_uid=excluded.parent_uid,position=excluded.position,
        completed_at=excluded.completed_at,modified_utc=excluded.modified_utc,created_utc=COALESCE(?,tasks.created_utc),
        sequence=excluded.sequence,calendar_properties=excluded.calendar_properties,repeat_rule=excluded.repeat_rule,
        reminder_at_ms=excluded.reminder_at_ms,reminder_uid=excluded.reminder_uid,deleted_batch=NULL""") {
        bindText(1,task.uid); bindText(2,list); bindText(3,task.title); bindText(4,task.notes)
        bindLong(5,task.priority.toLong()); bindOptional(6,task.due); bindOptional(7,task.pin); bindOptional(8,parent)
        bindLong(9,task.order ?: 0L)
        if (task.completed == null) bindNull(10) else bindLong(10,task.completed.toEpochMilliseconds())
        bindText(11,(task.created ?: now).toString()); bindText(12,(task.modified ?: task.created ?: now).toString())
        bindLong(13,task.sequence); bindText(14,task.properties.raw()); bindOptional(15,task.repeatRule)
        if (task.reminderAt == null) bindNull(16) else bindLong(16,task.reminderAt.toEpochMilliseconds())
        bindOptional(17,task.reminderUid); bindOptional(18,task.created?.toString())
    }
    write("""INSERT INTO dav_resources(task_uid,list_uid,href,etag,header,ack) VALUES(?,?,?,?,?,?)
        ON CONFLICT(task_uid) DO UPDATE SET list_uid=excluded.list_uid,href=excluded.href,etag=excluded.etag,
        header=excluded.header,ack=excluded.ack,
        attempt_rev=NULL,attempt_body=NULL""") {
        bindText(1,task.uid); bindText(2,list); bindText(3,href); bindText(4,item!!.etag)
        bindText(5,calendar.header.raw()); bindLong(6,state?.revision ?: moved?.revision ?: 0)
    }
    return PullResult(applied = true)
}

private fun SQLiteConnection.hasLiveChildren(uid:String) =
    prepare("SELECT 1 FROM tasks WHERE parent_uid=? AND deleted_batch IS NULL LIMIT 1").use { it.bindText(1,uid); it.step() }
