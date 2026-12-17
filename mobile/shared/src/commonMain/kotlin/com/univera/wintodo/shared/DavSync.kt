@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)

package com.univera.wintodo.shared

import kotlinx.coroutines.sync.withLock
import kotlin.native.HiddenFromObjC

@HiddenFromObjC data class DavObject(val href: String, val etag: String, val body: String)
@HiddenFromObjC data class DavCheckpoint(val token: String?, val entries: Map<String, String>)
@HiddenFromObjC class DavPreconditionFailed : Exception("The task changed; sync again to review the current versions.")
@HiddenFromObjC interface DavCollectionRemote {
    /** Complete inventory of task resources, keyed by absolute resource URL, never an incomplete page. */
    suspend fun list(): Map<String, String>
    suspend fun snapshot(previous: DavCheckpoint?): DavCheckpoint = DavCheckpoint(null, list())
    suspend fun get(href: String): DavObject?
    /** A null ETag requires If-None-Match: *. An update requires If-Match. */
    suspend fun put(href: String, body: String, ifMatch: String?): String
    suspend fun delete(href: String, ifMatch: String)
}

@HiddenFromObjC data class DavBinding(val listId: String, val href: String, val name: String)
@HiddenFromObjC data class DavConflictVersion(val title: String, val notes: String, val dueDate: String?,
    val completed: Boolean, val important: Boolean, val reminderAtMillis: Long?, val repeatRule: String?,
    val pinnedOn: String?, val parentId: String?, val parentTitle: String?)
@HiddenFromObjC data class DavConflict(val href: String, val title: String, val localRevision: Long, val remoteEtag: String?,
    val localVersion: DavConflictVersion?, val remoteVersion: DavConflictVersion?, val requiredParent: DavParentRestore? = null,
    val unseenStepUid: String? = null, val localBaseEtag: String? = null)
/** A server step can be kept only with its parent. The revision binds that choice to the same phone deletion. */
@HiddenFromObjC data class DavParentRestore(val uid: String, val href: String, val revision: Long, val etag: String?)
@HiddenFromObjC enum class DavChoice { LOCAL, REMOTE }
@HiddenFromObjC data class DavSyncResult(val uploaded: Int, val downloaded: Int, val conflicts: List<DavConflict>, val skipped: Int)

internal fun strongDavEtag(value: String) = value.length >= 2 && value.first() == '"' && value.last() == '"' &&
    value.substring(1, value.length - 1).all { it.code == 0x21 || it.code in 0x23..0x7e || it.code in 0x80..0xff }

/** The network never holds the SQLite writer. Pulls and acknowledgements re-read local revisions in the transaction. */
@HiddenFromObjC class DavSync(private val repository: TaskRepository) {
    suspend fun sync(listId: String, remote: DavCollectionRemote): DavSyncResult = repository.davMutex.withLock {
        syncLocked(listId,remote)
    }
    private suspend fun syncLocked(listId: String, remote: DavCollectionRemote): DavSyncResult {
        val discarded = repository.checkDiscardedDavCreates(listId,remote)
        val (old, known) = repository.access { _, _, _ -> checkpoint(listId) to resourceTags(listId) }
        val current = remote.snapshot(old)
        val collection = repository.access { _, _, _ -> davCollection(listId) }
        require(current.entries.all { (href, etag) -> validMember(collection, href) && strongDavEtag(etag) })
        // Inventory records the server observation, not successful processing. Unsupported/failed items
        // remain different from dav_resources and are re-examined, even if the next delta is empty.
        repository.access { _, _, _ -> saveCheckpoint(listId, current, old) }
        val conflicts = mutableMapOf<String, DavConflict>()
        val retainedParents = mutableSetOf<String>()
        fun preserve(issue: DavConflict) {
            conflicts[issue.href] = issue
            issue.remoteVersion?.parentId?.let(retainedParents::add)
        }
        val blocked = discarded.protectedUids.toMutableSet()
        var skipped = discarded.held.size
        var downloaded = discarded.recovered
        var uploaded = 0
        val rejected = discarded.held.toMutableSet()
        val remainingSteps = mutableListOf<String>()
        // A filtered/empty REPORT is not proof of deletion or of an href rename. Only a GET
        // that confirms the old member is gone authorizes either operation. A still-present
        // member omitted by the server stays untouched, including pending local writes.
        val absent = mutableSetOf<String>()
        for ((href, tag) in known) {
            if (tag == null || href in current.entries) continue
            val existing = remote.get(href)
            if (existing == null) absent += href else {
                validateObject(href, existing)
                rejected += href
                skipped++
            }
        }
        suspend fun receive(href: String, retryStep: Boolean) {
            val item = remote.get(href)
            if (item == null) { rejected += href; skipped++; return }
            validateObject(href, item)
            val cal = try { readCalendar(item.body, repository.davNow(), separateResource = true) }
                catch (_: CalendarImportException) { rejected += href; skipped++; return }
            val task = cal.tasks.single()
            val applied = repository.access { now, _, _ -> pullDav(listId, href, item, cal, now,
                expectedTag = known[href], absentHrefs = absent) }
            applied.conflict?.let(::preserve)
            if (applied.blocked) {
                if (task.parent != null && !retryStep) remainingSteps += href
                else {
                    rejected += href; blocked += task.uid
                    // Never delete a server parent while an unprocessed remote step still references it.
                    task.parent?.let { blocked += it }
                    skipped++
                }
            }
            if (applied.applied) downloaded++
        }
        // A collection REPORT isn't an instruction to DELETE a resource. A later write always uses its own ETag.
        for ((href, tag) in current.entries) {
            if (known[href] == tag || href in rejected) continue
            receive(href, false)
        }
        // A Windows step may precede its parent in a REPORT. Retain only hrefs, not every downloaded body.
        for (href in remainingSteps) receive(href, true)
        val removals = repository.access { _, _, _ -> missingInChildOrder(listId, absent) }
        for ((href, uid) in removals) {
            if (uid in blocked) continue // the same UID appeared at another href; retain both versions
            val result = repository.access { now, _, _ -> pullDav(listId, href, null, null, now, expectedTag = known[href],absentHrefs = absent) }
            result.conflict?.let(::preserve)
            if (result.blocked) { rejected += href; skipped++ }
            if (result.applied) downloaded++
        }
        val dirty = repository.access { _, _, _ -> dirtyDavItems(listId) }
        for (uid in dirty) {
            if (uid in blocked) continue
            val attempt = repository.access { now, _, _ -> prepareDavWrite(listId, uid, now, uid in retainedParents,absent) } ?: continue
            if (attempt.href in conflicts || attempt.href in rejected) continue
            try {
                send(remote, attempt)
                if (attempt.body != null) absent.remove(attempt.href)
                uploaded++
            } catch (_: DavPreconditionFailed) {
                val latest = remote.get(attempt.href)
                if (latest != null) validateObject(attempt.href, latest)
                val theirTask = latest?.let { try {
                    readCalendar(it.body, repository.davNow(), separateResource = true).tasks.single()
                } catch (_: CalendarImportException) { null } }
                if (latest != null && theirTask?.uid != uid) {
                    // A different UID at the same URL cannot be replaced by choosing "keep mine".
                    skipped++; continue
                }
                preserve(repository.access { _, _, _ ->
                    davConflict(davState(listId, attempt.href)!!, latest?.etag, theirTask,absent)
                })
            }
        }
        return DavSyncResult(uploaded, downloaded, conflicts.values.toList(), skipped)
    }

    suspend fun resolve(listId: String, remote: DavCollectionRemote, conflict: DavConflict, choice: DavChoice): Unit =
        repository.davMutex.withLock {
            val latest = remote.get(conflict.href)
            if (latest != null) validateObject(conflict.href, latest)
            if (latest?.etag != conflict.remoteEtag) throw DavPreconditionFailed()
            val incoming = latest?.let { readCalendar(it.body, repository.davNow(), separateResource = true) }
            val restorePhoneParent = conflict.requiredParent?.takeIf { choice == DavChoice.REMOTE && conflict.localVersion == null }
            val recreatingStep = choice == DavChoice.LOCAL && latest == null && conflict.localVersion?.parentId != null
            val parent = if (recreatingStep) repository.access { _, _, _ ->
                davState(listId,conflict.href)?.let { liveDavParent(it) }?.restoreSnapshot() ?: throw DavPreconditionFailed()
            } else restorePhoneParent
            val parentObject = parent?.let {
                val collection = repository.access { _, _, _ -> davCollection(listId) }
                if (!validMember(collection,it.href) || (restorePhoneParent != null && it.uid != incoming?.tasks?.single()?.parent))
                    throw DavPreconditionFailed()
                remote.get(it.href)
            }
            if (recreatingStep && (if (parentObject == null) parent else null) != conflict.requiredParent) throw DavPreconditionFailed()
            val parentCalendar = if (parent != null && parentObject != null) {
                validateObject(parent.href, parentObject)
                readCalendar(parentObject.body, repository.davNow(), separateResource = true).also { calendar ->
                    val root = calendar.tasks.single()
                    if (root.uid != parent.uid || root.parent != null) throw DavPreconditionFailed()
                }
            } else null
            var createParent: DavAttempt? = null
            val attempt = repository.access { now, _, _ ->
                if (conflict.unseenStepUid != null) {
                    val step = incoming?.tasks?.single() ?: throw DavPreconditionFailed()
                    val required = conflict.requiredParent ?: throw DavPreconditionFailed()
                    // Re-run every UID, href and parent check inside the writer. If another store
                    // already handled this step, rolling back also rolls back any tentative pull.
                    if (pullDav(listId,conflict.href,latest,incoming,now,expectedTag = null).conflict != conflict)
                        throw DavPreconditionFailed()
                    if (choice == DavChoice.REMOTE) restoreDavParent(listId,required,parentObject,parentCalendar,now)
                    val materialized = pullDav(listId,conflict.href,latest,incoming,now,expectedTag = null,replaceLocal = true,
                        reviewedDeletedParent = required.uid.takeIf { choice == DavChoice.LOCAL })
                    if (!materialized.applied) throw DavPreconditionFailed()
                    if (choice == DavChoice.REMOTE) return@access null
                    // Only an explicit choice may delete a step first seen on the server. Keep
                    // its full VTODO locally and journal the conditional DELETE before sending.
                    deleteReviewedDavStep(step.uid,required.uid,now)
                    return@access prepareDavWrite(listId,step.uid,now)
                }
                val state = davState(listId, conflict.href) ?: throw DavPreconditionFailed()
                if (state.discardedCreate) throw DavPreconditionFailed()
                if (state.revision != conflict.localRevision || state.tag != conflict.localBaseEtag ||
                    (incoming != null && incoming.tasks.single().uid != state.uid))
                    throw DavPreconditionFailed()
                if (choice == DavChoice.REMOTE) {
                    if (requiredDavParent(state, incoming?.tasks?.single()?.parent) != restorePhoneParent) throw DavPreconditionFailed()
                    if (restorePhoneParent != null) restoreDavParent(listId, restorePhoneParent, parentObject, parentCalendar, now)
                    val result = pullDav(listId, conflict.href, latest, incoming, now, expectedTag = state.tag, replaceLocal = true)
                    if (result.blocked || result.conflict != null) throw DavPreconditionFailed()
                    null
                } else {
                    if (recreatingStep) {
                        val currentParent = liveDavParent(state) ?: throw DavPreconditionFailed()
                        if (currentParent.restoreSnapshot() != parent) throw DavPreconditionFailed()
                        if (parentObject == null) createParent = queueDavCreate(currentParent,now)
                        return@access queueDavCreate(state,now)
                    }
                    // Explicit choice authorizes precisely the fetched ETag. Persist it with the attempted payload.
                    resetDavAttempt(state, latest?.etag)
                    if (state.deleted && state.parentId == null) {
                        // Another client's new or reparented step can reference this root without
                        // appearing in the local family. The next regular sync checks the inventory
                        // before sending the approved deletion (Android immediately requests it).
                        null
                    } else prepareDavWrite(listId, state.uid, now)
                }
            }
            createParent?.let { send(remote,it) }
            if (attempt != null) send(remote, attempt)
        }

    private suspend fun send(remote: DavCollectionRemote, attempt: DavAttempt) {
        val tag = if (attempt.body != null) remote.put(attempt.href, attempt.body, attempt.base).also { require(strongDavEtag(it)) }
        else { attempt.base?.let { remote.delete(attempt.href, it) }; null }
        repository.access { _, _, _ -> acknowledgeDav(attempt, tag) }
    }
    private fun validateObject(href: String, item: DavObject) = require(href == item.href && strongDavEtag(item.etag))
}

internal fun validMember(collection: String, href: String): Boolean =
    href.startsWith(collection) && href.removePrefix(collection).let { name ->
        name.isNotBlank() && '/' !in name && '?' !in name && '#' !in name && name != "." && name != ".."
    }
