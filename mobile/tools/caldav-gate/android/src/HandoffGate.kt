package com.univera.wintodo

import com.univera.wintodo.shared.*
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.writeText
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates

private fun env(key: String) = checkNotNull(System.getenv("WINTODO_DAV_TEST_$key")) { "Run the disposable CalDAV gate launcher." }

fun main() = runBlocking {
    val url = env("URL")
    val endpoint = URI(url)
    check(endpoint.scheme == "https" && endpoint.host == "127.0.0.1" && endpoint.port > 0)
    val dir = Path.of(env("DIR"))
    val db = dir.resolve("android.sqlite")
    check(Files.isDirectory(dir) && !Files.exists(db)) { "The handoff gate requires a fresh fixture directory." }
    val cert = Files.newInputStream(dir.resolve("cert.pem")).use {
        CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
    }
    val fingerprint = MessageDigest.getInstance("SHA-256").digest(cert.encoded).toHexString()
    check(fingerprint.equals(env("CERT_SHA256"), ignoreCase = true)) { "Fixture certificate mismatch." }
    val trust = HandshakeCertificates.Builder().addTrustedCertificate(cert).build()
    val continuations = AtomicInteger()
    val tls = OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
        .eventListener(object : okhttp3.EventListener() {
            override fun responseHeadersEnd(call: okhttp3.Call, response: okhttp3.Response) {
                if (response.code == 207 && response.request.header("Wintodo-DAV-Cursor") != null)
                    continuations.incrementAndGet()
            }
            override fun callFailed(call: okhttp3.Call, ioe: java.io.IOException) {
                System.err.println("Loopback fixture: ${call.request().method} ${call.request().url.encodedPath}: $ioe")
            }
        }).build()
    fun startWindows(action: String) = ProcessBuilder("dotnet", env("WINDOWS"), action).inheritIO().start()
    fun windows(action: String) = check(startWindows(action).waitFor() == 0) { "Windows failed: $action" }
    fun open() = AndroidDavClient(url, "fixture", env("SECRET"), tls)
    if (System.getenv("WINTODO_DAV_TEST_CAPACITY") == "1") {
        open().use { checkCapacity(dir, db, it, ::windows, continuations::get) }
        return@runBlocking
    }
    windows("setup")
    val chosen = open().use { client ->
        val available = client.discover()
        check(available.none { it.name == "Only on Windows" }) { "An unselected local list was published." }
        available.single { it.name == "Handoff" }
    }
    val local = TaskRepository(db.toString())
    // The phone has unrelated private content before any of its lists are connected.
    val publishName = "Published from phone"
    val privateName = "Only on phone"
    local.createList(privateName)
    local.createList(publishName)
    val selected = local.publishableDavLists().single { it.name == publishName }
    val privateList = local.publishableDavLists().single { it.name == privateName }
    local.createTask(privateList.id, "Private")
    val phoneBoard = local.captureTask(selected.id, "Existing phone task", "", null, false, true)
    val upload = phoneBoard.activeIn(selected.id).single()
    check(phoneBoard.activeIn(TaskViews.myDay).single().id == upload.id)
    val uploadStep = local.addStep(upload.id, "Existing phone step").steps(upload.id).single()
    val publishedHref = open().use { client ->
        val home = checkNotNull(client.discoverHome().home)
        val intent = local.reserveDavPublication("fixture", home, selected.id)
        client.createCalendar(intent)
        // As if a response was lost before the binding committed: reopen and prove that exact calendar.
        val resumed = TaskRepository(db.toString())
        val retry = resumed.reserveDavPublication("fixture", home, selected.id)
        check(retry == intent)
        client.createCalendar(retry)
        check(resumed.finishDavPublication(retry) == selected.id)
        check(DavSync(resumed).sync(selected.id, client.collection(retry.href)).let {
            it.uploaded == 2 && it.conflicts.isEmpty() && it.skipped == 0
        })
        val available = client.discover()
        check(available.count { it.name == publishName } == 1 && available.none { it.name == privateName })
        retry.href
    }
    dir.resolve("published-parent.txt").writeText(upload.id)
    dir.resolve("published-step.txt").writeText(uploadStep.id)
    dir.resolve("published-day.txt").writeText(phoneBoard.today)
    windows("verify-android-publication")
    open().use { client ->
        val result = DavSync(local).sync(selected.id, client.collection(publishedHref))
        check(result.downloaded == 1 && result.uploaded == 0 && result.skipped == 0 && result.conflicts.isEmpty())
    }
    val received = local.load()
    val fromWindows = Files.readString(dir.resolve("windows-day-uid.txt"))
    val windowsDay = Files.readString(dir.resolve("windows-day.txt"))
    check(received.activeIn(selected.id).any { it.id == fromWindows })
    check(received.activeIn(TaskViews.myDay).any { it.id == fromWindows } == (received.today == windowsDay))
    println("The two clients kept each other's task UID, custom list and My Day date.")
    val list = local.bindDavCollection("fixture", chosen.url, chosen.name)
    // No transport exists while the user edits or the offline repository is reopened.
    val parent = local.createTask(list,"Offline on phone").activeIn(list).single()
    val child = local.addStep(parent.id,"Offline step").steps(parent.id).single()
    dir.resolve("uid.txt").writeText(parent.id)
    dir.resolve("child.txt").writeText(child.id)
    val reopened = TaskRepository(db.toString())
    check(reopened.load().steps(parent.id).single().id == child.id)
    val engine = DavSync(reopened)
    open().use { client ->
        val remote = client.collection(chosen.url)
        // This installation goes offline before the first upload and misses both
        // a deletion and a recreation at the same URLs before its next sync.
        val lateReader = TaskRepository(dir.resolve("late-reader.sqlite").toString())
        val lateList = lateReader.bindDavCollection("fixture", chosen.url, chosen.name)
        val lateSync = DavSync(lateReader)
        check(lateSync.sync(lateList,remote).let { it.uploaded == 0 && it.downloaded == 0 && it.skipped == 0 })
        suspend fun converge() {
            val result = engine.sync(list, remote)
            check(result.conflicts.isEmpty() && result.skipped == 0) { "Unexpected conflict or unsupported resource." }
        }
        converge()
        windows("complete")
        converge()
        val done = reopened.load()
        check(done.task(parent.id)?.isCompleted == true) { "Android did not receive Windows completion." }
        check(done.steps(parent.id).single().id == child.id) { "Step identity changed during completion." }
        reopened.setTitle(parent.id, "Phone revision")
        windows("edit")
        val conflict = engine.sync(list,remote).conflicts.single()
        check(reopened.load().task(parent.id)?.title == "Phone revision")
        check(remote.get(conflict.href)?.body?.contains("SUMMARY:Windows revision") == true)
        engine.resolve(list,remote,conflict,DavChoice.LOCAL)
        converge()
        windows("verify")

        reopened.deleteTasks(listOf(parent.id))
        windows("edit-step")
        val reviewed = engine.sync(list, remote).conflicts.single()
        check(reviewed.remoteVersion?.title == "Step edited on Windows")
        // A separate client can still open both resources before we choose a version.
        windows("verify-family")
        val restarted = TaskRepository(db.toString())
        val afterRestart = DavSync(restarted)
        val pending = afterRestart.sync(list, remote).conflicts.single()
        afterRestart.resolve(list, remote, pending, DavChoice.REMOTE)
        val resolved = afterRestart.sync(list, remote)
        check(resolved.conflicts.isEmpty() && resolved.skipped == 0)
        check(restarted.load().steps(parent.id).single().let { it.id == child.id && it.title == "Step edited on Windows" })
        windows("verify-family")

        restarted.unbindDavAccount("fixture")
        restarted.deleteList(list)
        val resubscribed = TaskRepository(db.toString())
        val sameCalendar = resubscribed.bindDavCollection("fixture", chosen.url, chosen.name)
        val restoredEngine = DavSync(resubscribed)
        repeat(2) {
            val result = restoredEngine.sync(sameCalendar, remote)
            check(result.conflicts.isEmpty() && result.skipped == 0)
        }
        val restored = resubscribed.load()
        check(restored.task(parent.id)?.let { it.listId == sameCalendar && it.isCompleted } == true)
        check(restored.steps(parent.id).single().let { it.id == child.id && it.title == "Step edited on Windows" })
        windows("verify-family")

        resubscribed.renameStep(child.id, "Step retained on phone")
        windows("delete-family")
        val onPhone = restoredEngine.sync(sameCalendar,remote).conflicts.single()
        check(onPhone.requiredParent?.uid == parent.id && onPhone.remoteVersion == null)
        check(remote.list().isEmpty())
        val resumed = DavSync(TaskRepository(db.toString()))
        resumed.resolve(sameCalendar,remote,onPhone,DavChoice.LOCAL)
        val kept = resumed.sync(sameCalendar,remote)
        check(kept.conflicts.isEmpty() && kept.skipped == 0)
        // An independently enumerated calendar and its GETs distinguish a missing
        // server resource from a client losing a delete/recreate delta.
        val restoredOnServer = remote.list()
        check(restoredOnServer.size == 2)
        val restoredBodies = restoredOnServer.keys.map { requireNotNull(remote.get(it)).body }
        check(listOf(parent.id,child.id).all { uid -> restoredBodies.any { body ->
            body.lineSequence().any { it == "UID:$uid" }
        } })
        windows("verify-phone-family")
        check(lateSync.sync(lateList,remote).let { it.uploaded == 0 && it.conflicts.isEmpty() && it.skipped == 0 })
        val caughtUp = lateReader.load()
        check(caughtUp.task(parent.id)?.isCompleted == true &&
            caughtUp.steps(parent.id).single().let { it.id == child.id && it.title == "Step retained on phone" })

        val staleDelete = startWindows("delete-with-step-race")
        val published = try {
            withTimeout(60_000) {
                while (!Files.exists(dir.resolve("step-delete-ready"))) {
                    check(staleDelete.isAlive) { "Windows exited before sending the step DELETE" }
                    delay(50)
                }
            }
            resubscribed.renameStep(child.id,"Published during Windows deletion")
            val updated = restoredEngine.sync(sameCalendar,remote)
            check(updated.uploaded == 1 && updated.skipped == 0 && updated.conflicts.isEmpty())
            val snapshot = remote.list()
            check(snapshot.size == 2)
            dir.resolve("phone-step-published").writeText("")
            check(staleDelete.waitFor() == 0) { "Windows did not hold the rejected step deletion" }
            snapshot
        } finally { if (staleDelete.isAlive) staleDelete.destroyForcibly() }
        check(remote.list() == published) { "Windows removed or changed a resource before review" }
        windows("review-step") // New process and database connection; no choice yet.
        check(remote.list() == published) { "Windows removed or changed a resource after restart" }
        windows("keep-server-step")
        val recovered = restoredEngine.sync(sameCalendar,remote)
        check(recovered.uploaded == 0 && recovered.skipped == 0 && recovered.conflicts.isEmpty())
        val family = resubscribed.load()
        check(family.task(parent.id)?.let { it.isCompleted && it.title == "Phone revision" } == true)
        check(family.steps(parent.id).single().let { it.id == child.id && it.title == "Published during Windows deletion" })
        println("Windows stale step DELETE: provider returned 412; both resources survived restart and Keep theirs.")

        resubscribed.deleteTasks(listOf(parent.id))
        windows("edit-step-again")
        val confirmDelete = restoredEngine.sync(sameCalendar, remote).conflicts.single()
        check(confirmDelete.remoteVersion?.title == "Another checklist revision")
        restoredEngine.resolve(sameCalendar, remote, confirmDelete, DavChoice.LOCAL)
        repeat(2) {
            val drained = restoredEngine.sync(sameCalendar, remote)
            check(drained.conflicts.isEmpty() && drained.skipped == 0)
        }
        check(remote.list().isEmpty())
        windows("verify-removed-family")
        checkInterruptedCreates(db,chosen,remote)
    }
    println("Passed: selected-list discovery, offline restart, Windows completion, explicit ETag and task/step conflict recovery in both directions, resubscription and interrupted first creates.")
}

private suspend fun checkCapacity(dir: Path, db: Path, client: AndroidDavClient, windows: (String) -> Unit,
                                  continuationCount: () -> Int) {
    windows("setup-capacity")
    val calendar = client.discover().single { it.name == "Capacity list" }
    val checkUids = Files.readAllLines(dir.resolve("capacity-uids.txt"))
    check(checkUids.size == 360 && checkUids.toSet().size == 360) { "Missing expected fixture identities." }
    val tasks = checkUids.dropLast(2)
    val step = checkUids[358]
    val privateTask = checkUids[359]
    val notes = "x".repeat(6000)
    val remote = client.collection(calendar.url)
    val readOnly = object : DavCollectionRemote by remote {
        var requestedCheckpoint: DavCheckpoint? = null
        override suspend fun snapshot(previous: DavCheckpoint?): DavCheckpoint {
            requestedCheckpoint = previous
            return remote.snapshot(previous)
        }
        override suspend fun put(href: String, body: String, ifMatch: String?): String = error("Unexpected capacity PUT")
        override suspend fun delete(href: String, ifMatch: String): Unit = error("Unexpected capacity DELETE")
    }

    val local = TaskRepository(db.toString())
    val list = local.bindDavCollection("fixture", calendar.url, calendar.name)
    check(DavSync(local).sync(list, readOnly) == DavSyncResult(0, 0, emptyList(), 0))
    windows("publish-capacity")
    windows("read-capacity")
    check(client.discover().none { it.name == "Capacity private" }) { "The private Windows list appeared on the server." }
    check(remote.list().size == tasks.size + 1) { "The server did not retain exactly the selected tasks and step." }

    suspend fun verify(reader: TaskRepository, listId: String, catchUp: Boolean) {
        val engine = DavSync(reader)
        val before = continuationCount()
        check(engine.sync(listId, readOnly) == DavSyncResult(0, tasks.size + 1, emptyList(), 0)) {
            "Android did not download every task and step without skips or conflicts."
        }
        check(continuationCount() > before) { "Android did not follow a real DAV continuation." }
        val checkpoint = readOnly.requestedCheckpoint
        if (catchUp) {
            check(checkpoint != null && checkpoint.token?.startsWith("sync:") == true && checkpoint.entries.isEmpty()) {
                "Android did not reuse its saved empty sync checkpoint."
            }
        } else {
            check(checkpoint == null) { "The fresh Android store already had a checkpoint." }
        }
        val board = reader.load()
        check(board.activeIn(listId).map { it.id }.toSet() == tasks.toSet()) { "The shared task UIDs changed." }
        tasks.forEachIndexed { index, uid ->
            check(board.task(uid)?.let { it.title == "Capacity task ${index + 1}" && it.notes == notes } == true) {
                "Task ${index + 1} lost its content."
            }
        }
        check(board.steps(tasks.first()).single().let { it.id == step && it.title == "Capacity step" })
        check(board.task(privateTask) == null) { "A task from the private Windows list reached Android." }
        check(engine.sync(listId, readOnly) == DavSyncResult(0, 0, emptyList(), 0)) { "The follow-up sync was not clean." }
    }

    // Exercise both an existing device's stored checkpoint and a fresh connection.
    verify(TaskRepository(db.toString()), list, catchUp = true)
    val fresh = TaskRepository(dir.resolve("capacity-fresh.sqlite").toString())
    verify(fresh, fresh.bindDavCollection("fixture", calendar.url, calendar.name), catchUp = false)
    println("Passed: Windows published ${tasks.size} tasks and a step; fresh Windows and both Android stores retained all UIDs and notes. The unselected list stayed private.")
}

private enum class InterruptedCreate { UNSENT, ACCEPTED, EDITED }

private suspend fun checkInterruptedCreates(db: Path, calendar: DiscoveredDavCalendar, remote: DavCollectionRemote) {
    for (outcome in InterruptedCreate.entries) {
        val repo = TaskRepository(db.toString())
        val list = repo.bindDavCollection("fixture",calendar.url,calendar.name)
        val title = when (outcome) {
            InterruptedCreate.UNSENT -> "Private draft"
            InterruptedCreate.ACCEPTED -> "Accepted before the response was lost"
            InterruptedCreate.EDITED -> "Changed after the response was lost"
        }
        val uid = repo.createTask(list,title).activeIn(list).single { it.title == title }.id
        var member = ""
        val interrupted = object : DavCollectionRemote by remote {
            override suspend fun put(href: String, body: String, ifMatch: String?): String {
                check(ifMatch == null && member.isEmpty())
                member = href
                if (outcome != InterruptedCreate.UNSENT) remote.put(href,body,null)
                throw IOException("Fixture interrupted this create")
            }
        }
        check(runCatching { DavSync(repo).sync(list,interrupted) }.exceptionOrNull() is IOException && member.isNotEmpty())
        val accepted = remote.get(member)
        check((accepted != null) == (outcome != InterruptedCreate.UNSENT))
        if (outcome == InterruptedCreate.EDITED) {
            // Same UID and visible title; even a property Wintodo doesn't display is a real edit.
            val changed = accepted!!.body.replace("END:VTODO","X-PEER-EDITED:preserve\r\nEND:VTODO")
            check(changed != accepted.body)
            remote.put(member,changed,accepted.etag)
        }
        val observed = remote.get(member)
        repo.unbindDavAccount("fixture")
        repo.deleteList(list)
        val restarted = TaskRepository(db.toString())
        check(restarted.bindDavCollection("fixture",calendar.url,calendar.name) == list)
        val readOnly = object : DavCollectionRemote by remote {
            override suspend fun put(href: String, body: String, ifMatch: String?): String = error("Unexpected reconnect PUT")
            override suspend fun delete(href: String, ifMatch: String): Unit = error("Unexpected reconnect DELETE")
        }
        repeat(2) { pass ->
            val verified = DavSync(restarted).sync(list,readOnly)
            check(verified.conflicts.isEmpty() && verified.uploaded == 0 &&
                verified.skipped == (if (outcome == InterruptedCreate.EDITED) 1 else 0) &&
                verified.downloaded == (if (outcome == InterruptedCreate.ACCEPTED && pass == 0) 1 else 0))
        }
        check(restarted.load().task(uid)?.title == title.takeIf { outcome == InterruptedCreate.ACCEPTED })
        check(remote.get(member) == observed)
        println("Interrupted create: " + when (outcome) {
            InterruptedCreate.UNSENT -> "not sent; draft stayed private"
            InterruptedCreate.ACCEPTED -> "accepted; restored under its original UID without another write"
            InterruptedCreate.EDITED -> "a peer changed an opaque property; Android left the server copy untouched"
        })
    }
}
