@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import kotlinx.coroutines.sync.withLock
import kotlin.native.HiddenFromObjC

private fun SQLiteConnection.declinedCloudUrls(account: String): Set<String>? =
    prepare("SELECT value FROM settings WHERE key=?").use { row ->
        row.bindText(1,"dav.cloud.declined:$account")
        if (row.step()) row.getText(0).lineSequence().filter(String::isNotEmpty).toSet() else null
    }

private fun SQLiteConnection.saveDeclinedCloudUrls(account: String, urls: Set<String>) {
    require(urls.none { '\n' in it || '\r' in it })
    write("INSERT OR REPLACE INTO settings(key,value) VALUES(?,?)") {
        bindText(1,"dav.cloud.declined:$account"); bindText(2,urls.sorted().joinToString("\n"))
    }
}

/** Record the user's actual picker choice. A calendar omitted here cannot be silently added by a
 * future foreground check, even after a restart or if the server briefly stops listing it. */
@HiddenFromObjC suspend fun TaskRepository.recordCloudListReview(account: String, offered: Set<String>, accepted: Set<String>) {
    davMutex.withLock { access { _, _, _ ->
        saveDeclinedCloudUrls(account,(declinedCloudUrls(account).orEmpty() + offered) - accepted)
    } }
}

/** Only new remote identities create fresh, empty local lists. Never claim a same-named private
 * list, resume a detached/deleted binding, or take an address reserved for a pending local upload. */
@HiddenFromObjC suspend fun TaskRepository.adoptNewCloudCalendars(account: String, home: String,
    calendars: List<DiscoveredDavCalendar>): List<DavBinding> = davMutex.withLock {
    access { _, _, _ ->
        val active = prepare("""SELECT 1 FROM dav_bindings b JOIN lists l ON l.uid=b.list_uid
            WHERE b.account=? AND b.enabled=1 AND l.deleted_batch IS NULL LIMIT 1""").use {
            it.bindText(1,account); it.step()
        }
        if (!active) return@access emptyList()
        val existing = prepare("""SELECT collection FROM dav_bindings WHERE account=? UNION
            SELECT home || path_key || '/' FROM dav_publications WHERE account=? AND home=?""").use {
            it.bindText(1,account); it.bindText(2,account); it.bindText(3,home)
            buildSet { while (it.step()) add(it.getText(0)) }
        }
        val candidates = calendars.filter { it.url !in existing }
        val declined = declinedCloudUrls(account)
        if (declined == null) {
            // Upgrades have no record of the previous list review. Preserve those choices; only a
            // subsequent new calendar or an explicit selection should appear automatically.
            saveDeclinedCloudUrls(account,candidates.mapTo(mutableSetOf()) { it.url })
            return@access emptyList()
        }
        candidates.filter { it.url !in declined }.map { remote ->
            DavBinding(insertRemoteCalendar(account,remote.url,remote.name),remote.url,remote.name)
        }
    }
}
