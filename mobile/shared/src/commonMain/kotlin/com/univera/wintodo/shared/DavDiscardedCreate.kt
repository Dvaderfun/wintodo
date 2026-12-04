package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import kotlin.time.Instant

internal const val LOCAL_LIST_MASK = "local-list:"
internal const val UNCONFIRMED_DAV_CREATE =
    "d.etag IS NULL AND d.ack=0 AND d.attempt_rev IS NOT NULL AND d.attempt_body IS NOT NULL"

internal data class DiscardedDavCreates(val held: Set<String>, val protectedUids: Set<String>, val recovered: Int)

/** The first PUT might have reached the server before its response was lost. After the
 * user removes a disconnected list, only a GET can justify bringing that member back. */
internal suspend fun TaskRepository.checkDiscardedDavCreates(list: String, remote: DavCollectionRemote): DiscardedDavCreates {
    val (collection, hrefs) = access { _, _, _ ->
        davCollection(list) to prepare("""SELECT d.href FROM dav_resources d JOIN tasks t
            ON t.uid=d.task_uid AND t.list_uid=d.list_uid WHERE d.list_uid=? AND $UNCONFIRMED_DAV_CREATE
            AND t.deleted_batch GLOB '${LOCAL_LIST_MASK}*' ORDER BY t.parent_uid IS NOT NULL""").use { s ->
            s.bindText(1,list); buildList { while (s.step()) add(s.getText(0)) }
        }
    }
    val held = mutableSetOf<String>()
    val protectedUids = mutableSetOf<String>()
    var recovered = 0
    for (href in hrefs) {
        val prior = access { _, _, _ -> davState(list,href) }?.takeIf { it.discardedCreate } ?: continue
        require(validMember(collection,href))
        val item = remote.get(href)
        if (item != null) require(item.href == href && strongDavEtag(item.etag))
        val result = access { now, _, _ -> checkDiscardedDavCreate(collection,prior,item,now) }
        if (result.applied) recovered++
        if (result.blocked) {
            held += href
            protectedUids += prior.uid
            // A different step may now own this href. Do not delete its parent while this
            // member is held for review, even if the step is absent from the local database.
            if (item != null) {
                val task = try { readCalendar(item.body,davNow(),separateResource = true).tasks.single() }
                    catch (_: CalendarImportException) { null }
                if (task != null) {
                    protectedUids += task.uid
                    task.parent?.let(protectedUids::add)
                }
            }
        }
    }
    return DiscardedDavCreates(held,protectedUids,recovered)
}

private fun SQLiteConnection.checkDiscardedDavCreate(collection: String, prior: DavState, item: DavObject?, now: Instant): PullResult {
    val list = prior.list
    // Undo or another store may have changed the task while its GET was in flight.
    if (davCollection(list) != collection || davState(list,prior.href) != prior) return PullResult(blocked = true)
    if (item == null) {
        // No server copy: discard only the attempted upload, leaving the local task and its Undo intact.
        write("DELETE FROM dav_resources WHERE task_uid=? AND list_uid=?") { bindText(1,prior.uid); bindText(2,list) }
        return PullResult()
    }
    if (!sameDavPayload(prior.body,item.body) || (prior.parentId != null && !prepare("""SELECT 1 FROM tasks
        WHERE uid=? AND list_uid=? AND parent_uid IS NULL AND deleted_batch IS NULL""").use {
        it.bindText(1,prior.parentId); it.bindText(2,list); it.step()
    })) return PullResult(blocked = true)

    val calendar = if (prior.body != item.body && prior.attempted == prior.revision)
        readCalendar(item.body,now,separateResource = true) else null
    acknowledgeRecoveredDav(prior,item,calendar)
    write("UPDATE tasks SET deleted_batch=NULL WHERE uid=?") { bindText(1,prior.uid) }
    write("""DELETE FROM settings WHERE key='undo_delete' AND value=?
        AND NOT EXISTS (SELECT 1 FROM tasks WHERE deleted_batch=?)""") {
        bindText(1,prior.deleteBatch!!); bindText(2,prior.deleteBatch)
    }
    return PullResult(applied = true)
}
