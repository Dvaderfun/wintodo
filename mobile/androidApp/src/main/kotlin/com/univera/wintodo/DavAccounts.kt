package com.univera.wintodo

import androidx.compose.runtime.*
import com.univera.wintodo.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.net.URISyntaxException

internal fun openDavClient(login: DavLogin) = AndroidDavClient(login.endpoint,login.username,login.password,managed = login.managedDevice != null)

internal data class AccountEntry(val id: String, val endpoint: String, val host: String, val username: String, val lists: List<DavBinding>,
    val managed: Boolean = false, val paused: Boolean = false, val displayName: String? = null,
    val canGroupTasks: Boolean = false, val includedInTasks: Set<String> = emptySet())
internal data class TaskConflict(val accountId: String, val list: DavBinding, val item: DavConflict)
internal data class DavSkippedList(val accountId: String, val list: DavBinding, val count: Int)

/** Owned by the activity's ViewModel. Remote I/O never locks the task editor. */
internal class DavAccounts(private val repo: TaskRepository, private val vault: DavAccountVault,
    private val scope: CoroutineScope, private val schedule: (Boolean) -> Unit, private val changed: () -> Unit,
    private val registeredDavEndpoint: String? = cloudRegistration?.davEndpoint,
    private val openClient: (DavLogin) -> AndroidDavClient = ::openDavClient) {
    var entries by mutableStateOf(emptyList<AccountEntry>()); private set
    var ready by mutableStateOf(false); private set
    var working by mutableStateOf(false); private set
    var activeListId by mutableStateOf<String?>(null); private set
    var found by mutableStateOf<List<DiscoveredDavCalendar>?>(null); private set
    var subscribed by mutableStateOf(emptySet<String>()); private set
    var publishable by mutableStateOf(emptyList<DavLocalList>()); private set
    var calendarHome by mutableStateOf<String?>(null); private set
    var offerEmpty by mutableStateOf(false); private set
    var suggested by mutableStateOf(emptySet<String>()); private set
    var blockedPublication by mutableStateOf<DavPublication?>(null); private set
    var conflicts by mutableStateOf(emptyList<TaskConflict>()); private set
    var skippedLists by mutableStateOf(emptyList<DavSkippedList>()); private set
    var message by mutableIntStateOf(0); private set
    var lastSync by mutableLongStateOf(0); private set
    private var draft: DavLogin? = null
    val targetUser: String get() = draft?.username.orEmpty()
    val targetHost: String get() = draft?.host.orEmpty()
    val targetDisplayName: String? get() = draft?.displayName
    val managedTarget: Boolean get() = draft?.managedDevice != null
    val canonicalTasksUrl: String? get() = draft?.takeIf { it.managedDevice != null }?.let { login ->
        found?.singleOrNull { it.url == login.endpoint + login.username + "/tasks/" }?.url
    }
    var resumesDefaultPublication by mutableStateOf(false); private set
    private var scheduled: Job? = null
    private var needsSync = false
    private var needsRefresh = false
    private val failedLists = mutableSetOf<String>()
    private var discoverySession = 0

    private suspend fun readVault() = withContext(Dispatchers.IO) { vault.read() }
    private suspend fun logins() = davAccountChanges.withLock { readVault() }
    private suspend fun save(logins: List<DavLogin>) = withContext(Dispatchers.IO) { vault.write(logins) }
    private fun open(login: DavLogin): AndroidDavClient {
        if (!login.canSyncWith(registeredDavEndpoint)) throw DavRegistrationUnavailable()
        return openClient(login)
    }
    private suspend fun <T> useClient(login: DavLogin, block: suspend (AndroidDavClient) -> T): T =
        withDavClient({ open(login) }, block)
    private suspend fun reloadLocked() {
        // A locked, corrupt or temporarily unreadable vault throws before touching any binding.
        val accounts = readVault()
        val detached = repo.detachDavAccountsMissingFromVault(accounts.mapTo(mutableSetOf()) { it.id })
        val managed = accounts.singleOrNull { it.managedDevice != null && it.canSyncWith(registeredDavEndpoint) }
        val adopted = managed != null && repo.reconcileCloudDefault(managed.id,managed.username,managed.endpoint)
        entries = accounts.map {
            val grouping = if (it == managed) repo.cloudDefaultGrouping(it.id,it.username,it.endpoint) else null
            AccountEntry(it.id, it.endpoint, it.host, it.username, repo.davCollections(it.id),
                it.managedDevice != null, paused = !it.canSyncWith(registeredDavEndpoint), displayName = it.displayName,
                canGroupTasks = grouping != null, includedInTasks = grouping.orEmpty())
        }
        ready = true
        val hasSyncableLists = entries.any { !it.paused && it.lists.isNotEmpty() }
        if (!hasSyncableLists) lastSync = 0
        schedule(hasSyncableLists)
        if (detached || adopted) changed()
    }
    private val engine = DavSync(repo)
    private fun operation(block: suspend () -> Unit) {
        if (working) return
        working = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = errorLabel(e) }
            finally { finishWork() }
        }
    }
    private fun finishWork() {
        working = false
        if (needsRefresh) { needsRefresh = false; needsSync = false; foreground() }
        else if (needsSync && draft == null) { needsSync = false; queueSync() }
    }

    fun foreground() {
        if (working) { needsRefresh = true; return }
        operation { davAccountChanges.withLock { reloadLocked() }; if (entries.isNotEmpty() && draft == null) syncEntries(entries) }
    }
    fun queueSync() {
        if (entries.none { !it.paused && it.lists.isNotEmpty() }) return
        if (scheduled?.isActive == true) return
        scheduled = scope.launch {
            delay(450)
            if (working || draft != null) needsSync = true else operation {
                val dirty = repo.dirtyDavLists()
                syncEntries(entries.map { entry -> entry.copy(lists = entry.lists.filter { it.listId in dirty }) })
            }
        }
    }
    fun syncNow() { if (entries.isNotEmpty()) operation { syncEntries(entries) } }
    private suspend fun syncEntries(targets: List<AccountEntry>): Boolean {
        if (targets.none { !it.paused && it.lists.isNotEmpty() }) return true
        val keys = logins().associateBy { it.id }
        val issues = conflicts.toMutableList()
        val skipped = skippedLists.toMutableList()
        var error = 0
        var reloadBoard = false
        var attempted = false
        val failures = mutableSetOf<String>()
        val finished = mutableSetOf<String>()
        try {
            for (account in targets) {
                val login = keys[account.id] ?: continue
                if (account.lists.isEmpty() || !login.canSyncWith(registeredDavEndpoint)) continue
                attempted = true
                syncAccountLists(repo, login, account.lists, ::open, starting = { activeListId = it.listId }) { list, result, failure ->
                    if (result != null) {
                        finished += list.listId
                        if (result.downloaded > 0) reloadBoard = true
                        issues.removeAll { it.list.listId == list.listId }
                        issues += result.conflicts.map { TaskConflict(account.id, list, it) }
                        skipped.removeAll { it.list.listId == list.listId }
                        if (result.skipped > 0) skipped += DavSkippedList(account.id,list,result.skipped)
                    } else if (failure != null) {
                        failures += list.listId
                        reloadBoard = true // A previous download in this list may already have committed.
                        error = if (account.managed && failure is DavFailure && failure.kind == DavFailureKind.AUTHENTICATION)
                            R.string.dav_cloud_check else errorLabel(failure)
                    }
                }
            }
            conflicts = issues
            skippedLists = skipped
            message = when {
                error != 0 -> error
                issues.isNotEmpty() -> R.string.dav_needs_review
                skipped.isNotEmpty() -> R.string.dav_some_unsupported
                else -> R.string.dav_synced
            }
            if (attempted && error == 0) lastSync = System.currentTimeMillis()
        } finally {
            failedLists.removeAll(finished); failedLists.addAll(failures)
            activeListId = null; if (reloadBoard) changed()
        }
        return error == 0
    }

    /** Only the visible Activity owns this loop. A connected account has one persistent HTTPS
     * reader while visible; an unchanged home does not start a task sync or refresh the board. */
    suspend fun watchCloudChanges() = snapshotFlow {
        entries.filter { it.managed && !it.paused && it.lists.isNotEmpty() }.map { it.id }
    }.collectLatest { connected ->
        coroutineScope { for (id in connected) launch { watchAccount(id) } }
    }

    private suspend fun watchAccount(id: String) {
        var interval = 5_000L
        while (currentCoroutineContext().isActive) {
            delay(interval)
            try {
                val login = logins().singleOrNull { it.id == id } ?: return
                useClient(login) { client ->
                    val home = client.verifyManagedHome()
                    val observed = repo.davCollectionTokens(id).toMutableMap()
                    var examinedUrls: Set<String>? = null
                    while (currentCoroutineContext().isActive) {
                        // Setup and manual sync take priority, including while the home request is in flight.
                        if (!working && draft == null) {
                            val remote = client.managedCollections().associateBy { it.url }
                            val account = entries.singleOrNull { it.id == id } ?: return@useClient
                            val selected = account.lists.filter { list ->
                                list.listId in failedLists || remote[list.href]?.changeHint?.let { observed[list.href] != it } == true
                            }
                            val newListing = remote.keys != examinedUrls
                            if (!working && draft == null && (newListing || selected.isNotEmpty())) {
                                working = true
                                try {
                                    val added = if (!newListing) emptyList() else davAccountChanges.withLock {
                                        requireCurrentCloudLogin(login)
                                        repo.adoptNewCloudCalendars(id,home,remote.values.toList()).also {
                                            if (it.isNotEmpty()) { reloadLocked(); changed() }
                                        }
                                    }
                                    examinedUrls = remote.keys
                                    val targets = selected + added
                                    val ok = syncEntries(listOf(account.copy(lists = targets)))
                                    for (list in targets) if (list.listId !in failedLists)
                                        remote[list.href]?.changeHint?.let { observed[list.href] = it }
                                    interval = if (ok) 5_000L else minOf(60_000L,interval * 2)
                                } finally { finishWork() }
                            } else interval = 5_000L
                        }
                        delay(interval)
                    }
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { interval = minOf(60_000L,interval * 2) }
        }
    }
    fun clearDiscovery() {
        discoverySession++; draft = null; found = null; subscribed = emptySet()
        resumesDefaultPublication = false
        calendarHome = null; publishable = emptyList(); offerEmpty = false; suggested = emptySet(); blockedPublication = null
        if (needsSync && !working) { needsSync = false; queueSync() }
    }
    fun clearMessage() { message = 0 }
    fun discover(server: String, user: String, password: String) {
        val login = try { DavLogin.fromInput(server, user, password) }
            catch (_: IllegalArgumentException) { message = R.string.dav_input_error; return }
            catch (_: URISyntaxException) { message = R.string.dav_input_error; return }
        discover(login)
    }
    fun chooseMore(id: String) = operation {
        val login = logins().single { it.id == id }
        findCalendars(login, discoverySession)
    }
    private fun discover(login: DavLogin) = operation { findCalendars(login, discoverySession) }
    private suspend fun findCalendars(login: DavLogin, session: Int) {
        val discovery = useClient(login) { it.discoverHome() }
        val existing = repo.davCollections(login.id).map { it.href }.toSet()
        val local = if (discovery.home != null) repo.publishableDavLists() else emptyList()
        val pending = discovery.home?.let { repo.pendingDavPublications(login.id,it) }.orEmpty()
        // An interrupted publication belongs to a specific local list. Never let a normal
        // download create a competing binding solely because its new URL appears in discovery.
        val reserved = pending.filter { p -> p.source.isEmpty() || local.any { it.id == p.source } }.map { it.href }.toSet()
        val calendars = discovery.calendars.filterNot { it.url in reserved }
        if (session != discoverySession) return
        resumesDefaultPublication = pending.any { p -> local.any { it.isDefault && it.id == p.source } }
        calendarHome = discovery.home; publishable = local
        offerEmpty = discovery.home != null && (calendars.isEmpty() || pending.any { it.source.isEmpty() })
        message = if (calendars.isEmpty()) {
            if (discovery.home == null) R.string.dav_no_home else R.string.dav_no_calendars
        } else 0
        draft = login; subscribed = existing; found = calendars
        suggested = if (login.managedDevice != null) calendars.mapTo(mutableSetOf()) { it.url } else emptySet()
    }

    suspend fun storedCloudLogin(endpoint: String, owner: String): DavLogin? =
        logins().singleOrNull { it.endpoint == endpoint && it.username == owner && it.managedDevice != null }
    suspend fun saveCloudLogin(login: DavLogin) = davAccountChanges.withLock {
        require(login.managedDevice != null)
        useClient(login) { it.verifyManagedHome() }
        save(readVault().filterNot { it.id == login.id } + login)
    }
    suspend fun openCloudLists(login: DavLogin, checkingAccess: Boolean = false) {
        snapshotFlow { working }.first { !it }
        working = true
        try {
            // An account with a saved device credential remains visible if the user leaves list review.
            davAccountChanges.withLock { reloadLocked() }
            // Checking an existing setup should show its access status, not restart list selection.
            if (checkingAccess && entries.any { it.id == login.id && it.lists.isNotEmpty() })
                useClient(login) { it.verifyManagedHome() }
            else reviewCloudLists(login)
        }
        catch (e: Exception) { clearDiscovery(); throw e }
        finally { finishWork() }
    }
    private suspend fun reviewCloudLists(login: DavLogin) {
        clearDiscovery()
        val session = discoverySession
        findCalendars(login,session)
        // A first empty installation needs no questions about uploading private data.
        // An existing organizer always gets the review, with remote downloads preselected.
        if (session == discoverySession && suggested.isNotEmpty()) {
            davAccountChanges.withLock {
                requireCurrentCloudLogin(login)
                if (!repo.bindPristineCloudDefault(login.id,login.username,login.endpoint,found.orEmpty())) return
                for (remote in found.orEmpty()) repo.bindDavCollection(login.id,remote.url,remote.name)
                repo.recordCloudListReview(login.id,suggested,suggested)
                reloadLocked(); changed()
            }
            clearDiscovery()
            syncEntries(entries.filter { it.id == login.id })
        }
    }
    private suspend fun requireCurrentCloudLogin(login: DavLogin) {
        if (login.managedDevice != null && readVault().none { it.id == login.id && it.managedDevice == login.managedDevice })
            throw DavFailure(DavFailureKind.AUTHENTICATION)
    }
    fun connect(selected: Set<String>, publish: Set<String>, empty: Boolean, done: () -> Unit) {
        val login = draft ?: return
        val offered = found ?: return
        val lists = offered.filter { it.url in selected }
        val sources = if (empty && offerEmpty) listOf("") else publishable.filter { it.id in publish }.map { it.id }
        if (lists.isEmpty() && sources.isEmpty()) return
        val home = calendarHome
        val joinSource = publishable.singleOrNull { it.isDefault && it.id in sources && !resumesDefaultPublication }?.id
        val canonical = canonicalTasksUrl?.let { url -> found?.single { it.url == url } }
        val session = discoverySession
        operation {
            try {
                davAccountChanges.withLock {
                    requireCurrentCloudLogin(login)
                    var saved = false
                    suspend fun keepLogin() {
                        if (!saved) { save(readVault().filterNot { it.id == login.id } + login); saved = true }
                    }
                    try {
                        if (lists.isNotEmpty() || (joinSource != null && canonical != null)) keepLogin()
                        if (login.managedDevice != null)
                            repo.recordCloudListReview(login.id,offered.mapTo(mutableSetOf()) { it.url },selected)
                        for (list in lists) repo.bindDavCollection(login.id, list.url, list.name)
                        if (joinSource != null && canonical != null) {
                            // Reviewing the private built-in list explicitly accepts this destination,
                            // even when its server row was previously unselected.
                            repo.bindDavCollection(login.id,canonical.url,canonical.name)
                            check(repo.reconcileCloudDefault(login.id,login.username,login.endpoint,joinSource)) {
                                "Default list changed while reviewing the upload"
                            }
                        }
                        val separate = if (canonical == null) sources else sources.filterNot { it == joinSource }
                        if (separate.isNotEmpty()) useClient(login) { client ->
                            for (source in separate) {
                                activeListId = source.ifEmpty { null }
                                val intent = repo.reserveDavPublication(login.id,checkNotNull(home),source)
                                try { client.createCalendar(intent) }
                                catch (e: DavPublicationCollision) { blockedPublication = intent; throw e }
                                keepLogin()
                                repo.finishDavPublication(intent)
                                if (source.isEmpty()) offerEmpty = false
                            }
                        }
                    } finally { activeListId = null; reloadLocked(); changed() }
                }
            } catch (e: Exception) {
                // A previous selection may already have succeeded. Remove it from the choices
                // before another tap; the remaining list reuses its own durable reservation.
                if (e !is CancellationException && session == discoverySession) {
                    publishable = repo.publishableDavLists()
                    subscribed = repo.davCollections(login.id).mapTo(mutableSetOf()) { it.href }
                }
                throw e
            }
            clearDiscovery(); done()
            syncEntries(entries.filter { it.id == login.id })
        }
    }
    fun chooseNewCalendarAddress() {
        val prior = blockedPublication ?: return
        val login = draft ?: return
        operation {
            repo.abandonDavPublication(prior)
            blockedPublication = null
            findCalendars(login,discoverySession)
            message = R.string.dav_publication_reset
        }
    }
    fun disconnect(id: String) = operation { forgetLogin(id) }
    fun includeInTasks(accountId: String, listId: String, included: Boolean) = operation {
        davAccountChanges.withLock {
            val login = readVault().singleOrNull { it.id == accountId && it.managedDevice != null &&
                it.canSyncWith(registeredDavEndpoint) } ?: return@withLock
            if (repo.setCloudDefaultInclusion(login.id,login.username,login.endpoint,listId,included)) {
                reloadLocked(); changed()
            }
        }
    }
    suspend fun forgetLogin(id: String, onlyDevice: String? = null) {
        val removed = davAccountChanges.withLock {
            val before = readVault()
            if (onlyDevice != null && before.none { it.id == id && it.managedDevice == onlyDevice }) return@withLock false
            val remaining = before.filterNot { it.id == id }
            repo.unbindDavAccount(id)
            save(remaining); conflicts = conflicts.filterNot { it.accountId == id }
            skippedLists = skippedLists.filterNot { it.accountId == id }
            reloadLocked(); changed(); true
        }
        if (removed) message = R.string.dav_disconnected
    }
    fun resolve(issue: TaskConflict, choice: DavChoice) = operation {
        val login = logins().single { it.id == issue.accountId }
        try {
            withContext(Dispatchers.IO) {
                open(login).use {
                    try { engine.resolve(issue.list.listId, it.collection(issue.list.href), issue.item, choice) }
                    catch (_: DavPreconditionFailed) { /* Re-read both versions; never replay a stale choice. */ }
                }
            }
        } finally { if (choice == DavChoice.REMOTE) changed() }
        syncEntries(entries.filter { it.id == login.id })
    }
    private fun errorLabel(e: Exception): Int = when (e) {
        is DavRegistrationUnavailable -> R.string.dav_cloud_registration_unavailable
        is DavFailure -> when (e.kind) {
            DavFailureKind.INVALID_ADDRESS -> R.string.dav_input_error
            DavFailureKind.AUTHENTICATION -> R.string.dav_auth_error
            DavFailureKind.ACCESS_DENIED -> R.string.dav_access_error
            DavFailureKind.CERTIFICATE -> R.string.dav_certificate_error
            DavFailureKind.NETWORK -> R.string.dav_network_error
            DavFailureKind.TEMPORARY_SERVER -> R.string.dav_server_busy_error
            DavFailureKind.STORAGE_LIMIT -> R.string.dav_storage_limit_error
            DavFailureKind.NOT_FOUND, DavFailureKind.PROTOCOL -> R.string.dav_protocol_error
        }
        is DavPreconditionFailed -> R.string.dav_changed_again
        is DavPublicationCollision -> R.string.dav_publication_collision
        is IOException, is java.security.GeneralSecurityException -> R.string.dav_vault_error
        else -> R.string.dav_store_error
    }
}

private class DavRegistrationUnavailable : Exception()
