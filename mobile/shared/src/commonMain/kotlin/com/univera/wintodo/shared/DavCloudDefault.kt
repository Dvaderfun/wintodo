@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import kotlinx.coroutines.sync.withLock
import kotlin.native.HiddenFromObjC

internal const val cloudTaskSource = "dav.cloud.tasks:"

private fun SQLiteConnection.saveCloudTaskSource(source: String, target: String) {
    write("INSERT OR REPLACE INTO settings(key,value) VALUES(?,?)") {
        bindText(1,cloudTaskSource + source); bindText(2,target)
    }
}

/** Both calendars must still be connected, live, and in the same account. An opt-in is local
 * presentation metadata; DAV writes, exports and task IDs keep their original collection. */
internal fun SQLiteConnection.groupedCloudSources(target: String): Set<String> =
    prepare("""SELECT s.list_uid FROM settings m JOIN dav_bindings s ON m.key=? || s.list_uid
        JOIN dav_bindings t ON t.list_uid=m.value AND t.account=s.account
        JOIN lists sl ON sl.uid=s.list_uid JOIN lists tl ON tl.uid=t.list_uid
        WHERE m.value=? AND s.enabled=1 AND t.enabled=1 AND sl.deleted_batch IS NULL
        AND tl.deleted_batch IS NULL AND tl.is_default=1""").use { row ->
        row.bindText(1,cloudTaskSource); row.bindText(2,target); buildSet { while (row.step()) add(row.getText(0)) }
    }

private fun SQLiteConnection.connectedCanonical(account: String, url: String, requireDefault: Boolean): String? =
    prepare("""SELECT l.uid FROM dav_bindings b JOIN lists l ON l.uid=b.list_uid
        WHERE b.account=? AND b.collection=? AND b.enabled=1 AND l.deleted_batch IS NULL
        AND (?=0 OR l.is_default=1)""").use {
        it.bindText(1,account); it.bindText(2,url); it.bindLong(3,if (requireDefault) 1 else 0)
        if (it.step()) it.getText(0) else null
    }

/** Null when the user's pinned Tasks is private or this account's canonical collection is paused. */
@HiddenFromObjC suspend fun TaskRepository.cloudDefaultGrouping(account: String, owner: String, endpoint: String): Set<String>? {
    val canonical = (cloudDavHome(endpoint,owner) ?: return null) + "tasks/"
    return access { _, _, _ -> connectedCanonical(account,canonical,true)?.let { groupedCloudSources(it) } }
}

@HiddenFromObjC suspend fun TaskRepository.setCloudDefaultInclusion(account: String, owner: String, endpoint: String,
    listId: String, included: Boolean): Boolean {
    val home = cloudDavHome(endpoint,owner) ?: return false
    return davMutex.withLock { access { _, _, _ ->
        val target = connectedCanonical(account,home + "tasks/",true) ?: return@access false
        if (target == listId) return@access false
        val href = prepare("""SELECT b.collection FROM dav_bindings b JOIN lists l ON b.list_uid=l.uid
            WHERE b.list_uid=? AND b.account=? AND b.enabled=1 AND l.deleted_batch IS NULL""").use {
            it.bindText(1,listId); it.bindText(2,account); if (it.step()) it.getText(0) else null
        }
        if (href == null || !href.startsWith(home) || !href.endsWith('/') ||
            href.removePrefix(home).dropLast(1).let { it.isEmpty() || '/' in it }) return@access false
        if (included) saveCloudTaskSource(listId,target)
        else write("DELETE FROM settings WHERE key=? AND value=?") { bindText(1,cloudTaskSource + listId); bindText(2,target) }
        true
    } }
}

/** An already-published sticky list stays bound to its exact URL, and displays in the same
 * pinned view as the canonical calendar. Private tasks join only after an explicit upload. */
@HiddenFromObjC suspend fun TaskRepository.reconcileCloudDefault(account: String, owner: String, endpoint: String,
    approvedPrivateList: String? = null): Boolean {
    val canonical = (cloudDavHome(endpoint,owner) ?: return false) + "tasks/"
    return davMutex.withLock {
        access { now, _, _ ->
            val target = connectedCanonical(account,canonical,false) ?: return@access false
            val source = prepare("SELECT uid FROM lists WHERE is_default=1 AND deleted_batch IS NULL").use {
                if (it.step()) it.getText(0) else null
            } ?: return@access false
            if (source == target) return@access false
            if (approvedPrivateList != null && approvedPrivateList != source) return@access false
            val prior = prepare("SELECT account,enabled,collection FROM dav_bindings WHERE list_uid=?").use {
                it.bindText(1,source); if (it.step()) Triple(it.getText(0),it.getLong(1) != 0L,it.getText(2)) else null
            }
            if (prior != null) {
                // Only this device's persisted sticky role proves its earlier publication. Names
                // never identify a source; a fresh device can select its exact connected calendar.
                if (approvedPrivateList != null || prior.first != account || !prior.second ||
                    !prior.third.startsWith(canonical.removeSuffix("tasks/"))) return@access false
                saveCloudTaskSource(source,target)
                write("UPDATE lists SET is_default=0 WHERE uid=?") { bindText(1,source) }
                write("UPDATE lists SET is_default=1 WHERE uid=?") { bindText(1,target) }
                return@access true
            }
            // An interrupted MKCALENDAR must finish against its reserved address.
            if (prepare("SELECT 1 FROM dav_publications WHERE source=?").use { it.bindText(1,source); it.step() })
                return@access false
            if (approvedPrivateList == null && prepare("""SELECT 1 WHERE EXISTS(SELECT 1 FROM tasks WHERE list_uid=?)
                OR EXISTS(SELECT 1 FROM change_log WHERE entity='list' AND uid=? AND operation<>'create')""").use {
                    it.bindText(1,source); it.bindText(2,source); it.step() }) return@access false
            // An imported calendar's VCALENDAR header must continue to wrap its unsent tasks.
            // Canonical inbound resources retain their own per-resource headers.
            val header = prepare("SELECT calendar_header FROM lists WHERE uid=?").use {
                it.bindText(1,source); check(it.step()); if (it.isNull(0)) null else it.getText(0)
            }
            if (header != null) {
                val old = prepare("SELECT calendar_header FROM lists WHERE uid=?").use {
                    it.bindText(1,target); check(it.step()); if (it.isNull(0)) null else it.getText(0)
                }
                check(old == null || old == header) { "The two calendars have distinct calendar properties" }
                write("UPDATE lists SET calendar_header=? WHERE uid=?") { bindText(1,header); bindText(2,target) }
            }
            write("""INSERT INTO change_log(entity,uid,operation,changed_utc)
                SELECT 'task',t.uid,'create',? FROM tasks t WHERE t.list_uid=? AND t.deleted_batch IS NULL
                AND NOT EXISTS(SELECT 1 FROM change_log j WHERE j.entity='task' AND j.uid=t.uid)""") {
                bindText(1,now.toString()); bindText(2,source)
            }
            write("UPDATE tasks SET list_uid=? WHERE list_uid=?") { bindText(1,target); bindText(2,source) }
            // Keep the retired local row and its journal. No DAV deletion or list removal is queued.
            write("UPDATE lists SET is_default=0,deleted_batch=? WHERE uid=?") {
                bindText(1,"cloud-default:" + source); bindText(2,source)
            }
            log("list",source,"delete",now)
            write("UPDATE lists SET is_default=1 WHERE uid=?") { bindText(1,target) }
            true
        }
    }
}
