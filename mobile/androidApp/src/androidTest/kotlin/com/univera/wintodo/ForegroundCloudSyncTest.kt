package com.univera.wintodo

import android.content.ContextWrapper
import androidx.activity.ComponentActivity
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ForegroundCloudSyncTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule(order = 0) val directory = TemporaryFolder(app.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun aPeerTaskAppearsInOpenMyDayAndALocalEditUploadsOnlyItsList() {
        assumeTrue(app.packageName == "com.univera.wintodo.syncgate")
        val origin = "https://fixture.invalid"
        val owner = "acc_" + "a".repeat(32)
        val login = DavLogin.fromInput("$origin/dav/",owner,"fixture-only","dev_" + "b".repeat(32))
        val home = "/dav/$owner/"
        val changed = home + "work/"
        val quiet = home + "quiet/"
        val published = home + "peer-list/"
        val peer = published + "peer.ics"
        val repo = TaskRepository(directory.root.resolve("open.sqlite").path)
        val local = runBlocking {
            repo.bindDavCollection(login.id,origin + quiet,"Quiet")
            repo.bindDavCollection(login.id,origin + changed,"Work")
        }
        val today = runBlocking { repo.load().today }
        val body = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//fixture//EN\r\nBEGIN:VTODO\r\n" +
            "UID:peer\r\nSUMMARY:Peer task on open phone\r\nX-WINTODO-MYDAY:$today\r\nEND:VTODO\r\nEND:VCALENDAR\r\n"
        val ctx = object : ContextWrapper(app) { override fun getNoBackupFilesDir() = directory.root }
        val vault = DavAccountVault(ctx).also { it.write(listOf(login)) }
        val remoteEdit = AtomicBoolean()
        val checks = AtomicInteger()
        val quietReads = AtomicInteger()
        val sent = AtomicReference<String>()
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
            val added = remoteEdit.get()
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("Fixture")
            val (code,payload) = when {
                request.method == "PROPFIND" && path == "/dav/" -> 207 to multi(row(path,
                    "<d:current-user-principal><d:href>$home</d:href></d:current-user-principal><c:calendar-home-set><d:href>$home</d:href></c:calendar-home-set>"))
                request.method == "PROPFIND" && path == home -> {
                    checks.incrementAndGet(); 207 to multi(row(home,"") + calendar(changed,"Work",1) + calendar(quiet,"Quiet",1) +
                        if (added) calendar(published,"New from peer",1) else "")
                }
                path == quiet || path == changed || path == published -> {
                    if (path == quiet) quietReads.incrementAndGet()
                    when {
                        request.method == "PROPFIND" -> 207 to multi(row(path,token(1)))
                        // Expired delta token exercises the engine's existing full-list fallback.
                        "sync-collection" in xml -> 409 to ""
                        "calendar-query" in xml -> 207 to multi(if (path == published && added) row(peer,"<d:getetag>&quot;1&quot;</d:getetag>") else "")
                        else -> 405 to ""
                    }
                }
                request.method == "GET" && path == peer -> { response.header("ETag","\"1\""); 200 to body }
                request.method == "PUT" && path.startsWith(changed) && request.header("If-None-Match") == "*" -> {
                    sent.set(xml); response.header("ETag","\"2\""); 201 to ""
                }
                else -> 405 to ""
            }
            response.code(code).body(payload.toResponseBody()).build()
        }.build()
        val model = TasksViewModel(repo)
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        val accounts = DavAccounts(repo,vault,scope,{},{ model.refresh() },login.endpoint) {
            AndroidDavClient(it.endpoint,it.username,it.password,http,managed = true)
        }
        try {
            ui.setContent { SyncGateTheme { model.board?.let { CollectionScreen(it,model,TaskViews.myDay,{}, {}) } } }
            ui.runOnIdle { model.refresh(); accounts.foreground() }
            ui.waitUntil(10_000) { !accounts.working && accounts.lastSync != 0L }
            val initialQuiet = quietReads.get()
            assertTrue(initialQuiet > 0)
            scope.launch { accounts.watchCloudChanges() }
            ui.waitUntil(12_000) { checks.get() > 0 }
            remoteEdit.set(true)
            ui.waitUntil(12_000) { ui.onAllNodesWithText("Peer task on open phone").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Peer task on open phone").assertIsDisplayed()
            assertEquals("New from peer",runBlocking { repo.davCollections(login.id) }.single { it.href == origin + published }.name)
            runBlocking { repo.captureTask(local,"Phone change","",null,false,true) }
            ui.runOnIdle { accounts.queueSync() }
            ui.waitUntil(8_000) { sent.get() != null }
            assertTrue(sent.get().contains("X-WINTODO-MYDAY:$today"))
            assertEquals("An untouched collection must not be synced on every wakeup",initialQuiet,quietReads.get())
        } finally { runBlocking { scope.coroutineContext.job.cancelAndJoin() } }
    }
}
