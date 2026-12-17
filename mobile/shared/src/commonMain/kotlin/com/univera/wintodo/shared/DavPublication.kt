@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)

package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.coroutines.sync.withLock
import kotlin.native.HiddenFromObjC
import kotlin.uuid.Uuid

@HiddenFromObjC data class DavLocalList(val id: String, val name: String, val taskCount: Long, val isDefault: Boolean = false)
@HiddenFromObjC class DavPublicationCollision : Exception("This collection does not match the pending publication")

/** Empty source means create a new empty Tasks list; a nonempty source is the user's exact local list UID. */
@HiddenFromObjC data class DavPublication(val account: String, val home: String, val source: String,
    val key: String, val proof: String, val name: String) {
    init { require(home.endsWith('/') && Uuid.parse(key).toString() == key && Uuid.parse(proof).toString() == proof) }
    val href: String get() = home + key + "/"
    val marker: String get() = "Created by Wintodo: " + proof
}

internal fun SQLiteConnection.migrateDavPublication() {
    execSQL("""CREATE TABLE dav_publications(account TEXT NOT NULL, home TEXT NOT NULL, source TEXT NOT NULL,
        path_key TEXT NOT NULL UNIQUE, proof TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY(account,home,source))""")
    execSQL("PRAGMA user_version=8")
}

private fun SQLiteConnection.privateLists(): List<DavLocalList> =
    prepare("""SELECT l.uid,l.name,(SELECT count(*) FROM tasks t WHERE t.list_uid=l.uid AND t.parent_uid IS NULL AND t.deleted_batch IS NULL),l.is_default
        FROM lists l WHERE l.deleted_batch IS NULL AND NOT EXISTS(SELECT 1 FROM dav_bindings b WHERE b.list_uid=l.uid)
        ORDER BY l.is_default DESC,l.position,l.uid""").use { row ->
        buildList { while (row.step()) add(DavLocalList(row.getText(0),row.getText(1),row.getLong(2),row.getLong(3) != 0L)) }
    }

@HiddenFromObjC suspend fun TaskRepository.publishableDavLists(): List<DavLocalList> = access { _, _, _ -> privateLists() }

internal fun cloudDavHome(endpoint: String, owner: String): String? =
    if (owner.matches(Regex("acc_[0-9a-f]{32}")) && endpoint.startsWith("https://") && endpoint.endsWith("/dav/"))
        endpoint + owner + "/"
    else null

/** On a brand-new organizer, make future quick captures use the managed account's actual Tasks
 * calendar. Recheck all local data under the writer transaction after network discovery: an edit
 * or another account appearing in the meantime must take the explicit review path. */
@HiddenFromObjC suspend fun TaskRepository.bindPristineCloudDefault(account: String, owner: String, endpoint: String,
    discovered: List<DiscoveredDavCalendar>): Boolean {
    if (account.isEmpty()) return false
    val canonical = (cloudDavHome(endpoint,owner) ?: return false) + "tasks/"
    if (discovered.count { it.url == canonical } != 1) return false
    return davMutex.withLock {
        access { _, _, _ ->
            val id = prepare("""SELECT l.uid FROM lists l WHERE l.is_default=1 AND l.deleted_batch IS NULL
                AND NOT EXISTS (SELECT 1 FROM lists other WHERE other.uid<>l.uid)
                AND NOT EXISTS (SELECT 1 FROM tasks) AND NOT EXISTS (SELECT 1 FROM list_groups)
                AND NOT EXISTS (SELECT 1 FROM change_log) AND NOT EXISTS (SELECT 1 FROM dav_bindings)
                AND NOT EXISTS (SELECT 1 FROM dav_publications)""").use { if (it.step()) it.getText(0) else null }
                ?: return@access false
            write("INSERT INTO dav_bindings(list_uid,account,collection) VALUES(?,?,?)") {
                bindText(1,id); bindText(2,account); bindText(3,canonical)
            }
            true
        }
    }
}

private fun SQLiteConnection.publications(account: String, home: String): List<DavPublication> =
    prepare("SELECT source,path_key,proof,name FROM dav_publications WHERE account=? AND home=?").use { row ->
        row.bindText(1,account); row.bindText(2,home)
        buildList { while (row.step()) add(DavPublication(account,home,row.getText(0),row.getText(1),row.getText(2),row.getText(3))) }
    }

@HiddenFromObjC suspend fun TaskRepository.pendingDavPublications(account: String, home: String): List<DavPublication> =
    access { _, _, _ -> publications(account, home) }

/** Owner chose a new address after an ownership mismatch. This never changes a remote calendar or task. */
@HiddenFromObjC suspend fun TaskRepository.abandonDavPublication(intent: DavPublication) {
    access { _, _, _ ->
        write("DELETE FROM dav_publications WHERE path_key=? AND account=? AND home=? AND source=?") {
            bindText(1,intent.key); bindText(2,intent.account); bindText(3,intent.home); bindText(4,intent.source)
        }
    }
}

@HiddenFromObjC suspend fun TaskRepository.reserveDavPublication(account: String, home: String, source: String): DavPublication =
    access { _, _, _ ->
        require(account.isNotBlank() && home.endsWith('/'))
        val name = if (source.isEmpty()) "Tasks" else privateLists().single { it.id == source }.name
        publications(account,home).singleOrNull { it.source == source } ?: run {
            val intent = DavPublication(account,home,source,Uuid.random().toString(),Uuid.random().toString(),name)
            write("INSERT INTO dav_publications(account,home,source,path_key,proof,name) VALUES(?,?,?,?,?,?)") {
                bindText(1,account); bindText(2,home); bindText(3,source)
                bindText(4,intent.key); bindText(5,intent.proof); bindText(6,name)
            }
            intent
        }
    }

/** Bind locally only after a successful MKCALENDAR or an exact recovery proof. A task's UID never changes. */
@HiddenFromObjC suspend fun TaskRepository.finishDavPublication(intent: DavPublication): String = access { now, _, _ ->
    check(intent in publications(intent.account,intent.home))
    val list = if (intent.source.isEmpty()) {
        val id = Uuid.random().toString()
        write("INSERT INTO lists(uid,name,position) SELECT ?,?,COALESCE(MAX(position),0)+1 FROM lists") {
            bindText(1,id); bindText(2,intent.name)
        }
        log("list",id,"create",now)
        id
    } else {
        check(privateLists().any { it.id == intent.source })
        // An older offline database can contain intact tasks without journal rows. Give
        // these a first upload revision without altering their iCalendar SEQUENCE or dates.
        write("""INSERT INTO change_log(entity,uid,operation,changed_utc)
            SELECT 'task',t.uid,'create',? FROM tasks t WHERE t.list_uid=? AND t.deleted_batch IS NULL
            AND NOT EXISTS(SELECT 1 FROM change_log j WHERE j.entity='task' AND j.uid=t.uid)""") {
            bindText(1,now.toString()); bindText(2,intent.source)
        }
        intent.source
    }
    write("INSERT INTO dav_bindings(list_uid,account,collection) VALUES(?,?,?)") {
        bindText(1,list); bindText(2,intent.account); bindText(3,intent.href)
    }
    write("DELETE FROM dav_publications WHERE path_key=?") { bindText(1,intent.key) }
    list
}
