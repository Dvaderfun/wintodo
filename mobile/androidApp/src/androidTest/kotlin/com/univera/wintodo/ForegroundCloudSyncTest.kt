package com.univera.wintodo

import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.ConnectException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ForegroundCloudSyncTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule(order = 0) val directory = TemporaryFolder(app.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun anOpenPhoneDiscoversACustomListAndReconcilesOfflineEditsWithoutPublishingPrivateTasks() {
        assumeTrue(app.packageName == "com.univera.wintodo.syncgate")
        val origin = "https://fixture.invalid"
        val owner = "acc_" + "a".repeat(32)
        val login = DavLogin.fromInput("$origin/dav/",owner,"fixture-only","dev_" + "b".repeat(32))
        val home = "/dav/$owner/"
        val changed = home + "work/"
        val quiet = home + "quiet/"
        val published = home + "peer-list/"
        val peer = published + "peer.ics"
        val database = directory.root.resolve("open.sqlite").path
        val repo = TaskRepository(database)
        val privateName = "Unshared phone list"
        val privateTitle = "Private phone task"
        val privateTask = runBlocking {
            repo.bindDavCollection(login.id,origin + quiet,"Quiet")
            repo.bindDavCollection(login.id,origin + changed,"Work")
            val reviewed = setOf(origin + quiet,origin + changed)
            repo.recordCloudListReview(login.id,reviewed,reviewed)
            val privateList = repo.createList(privateName).collections.single { it.name == privateName }.id
            repo.createTask(privateList,privateTitle).activeIn(privateList).single()
        }
        val today = runBlocking { repo.load().today }
        fun body(title: String) = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//fixture//EN\r\nBEGIN:VTODO\r\n" +
            "UID:peer\r\nSUMMARY:$title\r\nX-WINTODO-MYDAY:$today\r\nEND:VTODO\r\nEND:VCALENDAR\r\n"
        val ctx = object : ContextWrapper(app) { override fun getNoBackupFilesDir() = directory.root }
        val vault = DavAccountVault(ctx).also { it.write(listOf(login)) }
        val remoteEdit = AtomicBoolean()
        val offline = AtomicBoolean()
        val peerRenamed = AtomicBoolean()
        val privateOutbound = AtomicBoolean()
        val checks = AtomicInteger()
        val quietReads = AtomicInteger()
        val sent = ConcurrentHashMap<String,String>()
        fun row(href: String, props: String) =
            "<d:response><d:href>$href</d:href><d:propstat><d:prop>$props</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
        fun multi(rows: String) = """<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">$rows</d:multistatus>"""
        fun token(value: Int) = "<d:sync-token>r$value</d:sync-token>"
        fun calendar(path: String, name: String, version: Int) = row(path,
            "<d:resourcetype><c:calendar/></d:resourcetype><d:displayname>$name</d:displayname>" +
            "<c:supported-calendar-component-set><c:comp name=\"VTODO\"/></c:supported-calendar-component-set>" + token(version))
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            val xml = request.body?.let { Buffer().apply { it.writeTo(this) }.readUtf8() }.orEmpty()
            if (request.method in setOf("MKCALENDAR","MKCOL") || listOf(privateName,privateTitle,privateTask.id,privateTask.listId)
                    .any { it in xml || it in path }) privateOutbound.set(true)
            if (offline.get()) throw ConnectException("Isolated fixture offline")
            val added = remoteEdit.get()
            val updated = peerRenamed.get()
            val peerTag = if (updated) 2 else 1
            val listRevision = peerTag + sent.size
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("Fixture")
            val (code,payload) = when {
                request.method == "PROPFIND" && path == "/dav/" -> 207 to multi(row(path,
                    "<d:current-user-principal><d:href>$home</d:href></d:current-user-principal><c:calendar-home-set><d:href>$home</d:href></c:calendar-home-set>"))
                request.method == "PROPFIND" && path == home -> {
                    checks.incrementAndGet(); 207 to multi(row(home,"") + calendar(changed,"Work",1) + calendar(quiet,"Quiet",1) +
                        if (added) calendar(published,"New from peer",listRevision) else "")
                }
                path == quiet || path == changed || path == published -> {
                    if (path == quiet) quietReads.incrementAndGet()
                    when {
                        request.method == "PROPFIND" -> 207 to multi(row(path,token(if (path == published) listRevision else 1)))
                        // Expired delta token exercises the engine's existing full-list fallback.
                        "sync-collection" in xml -> 409 to ""
                        "calendar-query" in xml -> 207 to multi(if (path == published && added)
                            row(peer,"<d:getetag>&quot;$peerTag&quot;</d:getetag>") +
                                sent.keys.joinToString("") { row(it,"<d:getetag>&quot;phone&quot;</d:getetag>") } else "")
                        else -> 405 to ""
                    }
                }
                request.method == "GET" && path == peer -> {
                    response.header("ETag","\"$peerTag\"")
                    200 to body(if (updated) "Peer edit while phone was offline" else "Peer task on open phone")
                }
                request.method == "GET" && path in sent.keys -> { response.header("ETag","\"phone\""); 200 to sent.getValue(path) }
                request.method == "PUT" && path.startsWith(published) && request.header("If-None-Match") == "*" -> {
                    if (sent.putIfAbsent(path,xml) == null) { response.header("ETag","\"phone\""); 201 to "" } else 412 to ""
                }
                else -> 405 to ""
            }
            response.code(code).body(payload.toResponseBody()).build()
        }.build()
        val model = TasksViewModel(repo)
        val view = mutableStateOf(TaskViews.myDay)
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        val accounts = DavAccounts(repo,vault,scope,{},{ model.refresh() },login.endpoint) {
            AndroidDavClient(it.endpoint,it.username,it.password,http,managed = true)
        }
        try {
            ui.setContent { SyncGateTheme { model.board?.let { CollectionScreen(it,model,view.value,{}, {}) } } }
            ui.runOnIdle { model.refresh(); accounts.foreground() }
            ui.waitUntil(10_000) { !accounts.working && accounts.lastSync != 0L }
            val initialQuiet = quietReads.get()
            assertTrue(initialQuiet > 0)
            scope.launch { accounts.watchCloudChanges() }
            ui.waitUntil(12_000) { checks.get() > 0 }
            remoteEdit.set(true)
            ui.waitUntil(12_000) { ui.onAllNodesWithText("Peer task on open phone").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Peer task on open phone").assertIsDisplayed()
            val shared = runBlocking { repo.davCollections(login.id) }.single { it.href == origin + published }
            assertEquals("New from peer",shared.name)
            ui.runOnIdle { view.value = shared.listId }
            ui.onNodeWithText("Peer task on open phone").assertIsDisplayed()

            offline.set(true)
            ui.runOnIdle { model.submit(onSuccess = { accounts.queueSync() }) {
                captureTask(shared.listId,"Phone change","",null,false,true)
            } }
            ui.waitUntil(12_000) { !accounts.working && accounts.message == R.string.dav_network_error }
            ui.onNodeWithText("Phone change").assertIsDisplayed()
            assertTrue(sent.isEmpty())
            val local = runBlocking {
                val reopened = TaskRepository(database)
                assertEquals(setOf(shared.listId),reopened.dirtyDavLists())
                reopened.load().activeIn(shared.listId).single { it.title == "Phone change" }
            }
            peerRenamed.set(true)
            offline.set(false) // No Sync now, navigation, resume, or extra queueSync call.
            ui.waitUntil(65_000) { sent.isNotEmpty() && !accounts.working && accounts.message == R.string.dav_synced &&
                ui.onAllNodesWithText("Peer edit while phone was offline").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Phone change").assertIsDisplayed()
            val payload = sent.values.single()
            assertTrue(payload.contains("UID:${local.id}\r\n"))
            assertTrue(payload.contains("X-WINTODO-MYDAY:$today"))
            runBlocking(Dispatchers.IO) {
                assertTrue(repo.dirtyDavLists().isEmpty())
                val board = repo.load()
                assertEquals(setOf("peer",local.id), board.activeIn(shared.listId).map { it.id }.toSet())
                assertEquals(privateTask.id,board.activeIn(privateTask.listId).single().id)
                assertFalse(privateTask.listId in board.syncedListIds)
                AndroidDavClient(login.endpoint,login.username,login.password,http,managed = true).use { reader ->
                    val fresh = TaskRepository(directory.root.resolve("peer.sqlite").path)
                    val list = fresh.bindDavCollection("second",shared.href,shared.name)
                    assertEquals(2,DavSync(fresh).sync(list,reader.collection(shared.href)).downloaded)
                    assertEquals(mapOf("peer" to "Peer edit while phone was offline",local.id to "Phone change"),
                        fresh.load().activeIn(list).associate { it.id to it.title })
                }
            }
            assertFalse("An unselected list or task was sent to the provider",privateOutbound.get())
            assertEquals("An untouched collection must not be synced on every wakeup",initialQuiet,quietReads.get())
        } finally { runBlocking { scope.coroutineContext.job.cancelAndJoin() } }
    }
}
