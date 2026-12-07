package com.univera.wintodo

import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.*
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ManagedCloudListGate {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule(order = 0) val folder = TemporaryFolder(app.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun activePhoneConnectsExistingServerTasksWithoutPublishingItsPrivateTasks() {
        assumeTrue(app.packageName == "com.univera.wintodo.syncgate")
        val origin = "https://fixture.invalid"
        val owner = "acc_" + "a".repeat(32)
        val device = "dev_" + "b".repeat(32)
        val home = "/dav/$owner/"
        val calendar = "${home}tasks/"
        val task = "${calendar}peer.ics"
        val issued = AtomicInteger()
        val dav = "DAV:"
        val cal = "urn:ietf:params:xml:ns:caldav"
        // Managed DAV uses default XML namespaces, including DAV href nested in CalDAV home-set.
        fun multi(content: String) = """<multistatus xmlns="$dav">$content</multistatus>"""
        fun entry(path: String, props: String) = """<response><href>$path</href><propstat><prop>$props</prop><status>HTTP/1.1 200 OK</status></propstat></response>"""
        val root = entry("/dav/", """<current-user-principal><href>$home</href></current-user-principal><calendar-home-set xmlns="$cal"><href xmlns="$dav">$home</href></calendar-home-set>""")
        val list = entry(calendar, """<resourcetype><collection/><calendar xmlns="$cal"/></resourcetype><displayname>Tasks</displayname><supported-calendar-component-set xmlns="$cal"><comp name="VTODO"/></supported-calendar-component-set>""")
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            val auth = request.header("Authorization")
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("Fixture")
            val (code, body) = when {
                request.url.host != "fixture.invalid" -> 400 to ""
                path.startsWith("/dav/") && auth != Credentials.basic(owner, "fixture-password") -> 401 to ""
                path.startsWith("/v1/account") && auth != "Bearer fixture-bearer" -> 401 to ""
                else -> when (request.method to path) {
                    "POST" to "/token" -> 200 to """{"token_type":"Bearer","access_token":"fixture-bearer"}"""
                    "POST" to "/v1/account" -> 200 to """{"account_id":"$owner"}"""
                    "GET" to "/v1/account/status" -> 200 to """{"account_id":"$owner","state":"trial_active","access_until":"2030-01-01T00:00:00Z"}"""
                    "POST" to "/v1/account/devices" -> {
                        issued.incrementAndGet()
                        201 to """{"account_id":"$owner","device_id":"$device","password":"fixture-password"}"""
                    }
                    "PROPFIND" to "/dav/" -> 207 to multi(root)
                    "PROPFIND" to home -> 207 to multi(entry(home, "<resourcetype><collection/><principal/></resourcetype>") + list)
                    "PROPFIND" to calendar -> 207 to multi(entry(calendar, "<sync-token>fixture:1</sync-token>"))
                    "REPORT" to calendar -> 207 to multi(entry(task, "<getetag>&quot;1&quot;</getetag>"))
                    "GET" to task -> {
                        response.header("ETag", "\"1\"")
                        200 to "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Fixture//EN\r\nBEGIN:VTODO\r\nUID:peer\r\nDTSTAMP:20260101T000000Z\r\nSUMMARY:From the other device\r\nEND:VTODO\r\nEND:VCALENDAR\r\n"
                    }
                    else -> 405 to "" // No trial start, new calendar, or task upload is needed.
                }
            }
            response.code(code).body(body.toResponseBody()).build()
        }.build()
        val config = CloudPilotConfig(origin, "fixture-client", "CloudSync.Access", origin)
        val vaultContext = object : ContextWrapper(app) { override fun getNoBackupFilesDir() = folder.root }
        val database = folder.root.resolve("phone.sqlite").path
        val repo = TaskRepository(database)
        val privateTask = runBlocking { repo.createTask(TaskViews.all, "Phone only").activeIn(TaskViews.all).single() }
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        val accounts = DavAccounts(repo, DavAccountVault(vaultContext), scope, {}, {}, config.davEndpoint) { login ->
            AndroidDavClient(login.endpoint, login.username, login.password, http, managed = login.managedDevice != null)
        }
        try {
            val session = CloudPilotSession(CloudPilotApi(config, http), accounts::storedCloudLogin, accounts::saveCloudLogin)
            val token = "$origin/token".toHttpUrl()
            val login = runBlocking(Dispatchers.Main) {
                val flow = CloudSignIn(token, token, "fixture-state", "fixture-verifier")
                assertEquals(CloudAccess.TRIAL_ACTIVE, session.signIn(flow, URI("$CLOUD_CALLBACK?state=fixture-state&code=fixture")).access)
                session.credential()
            }
            assertEquals(device, DavAccountVault(vaultContext).read().single().managedDevice)
            runBlocking(Dispatchers.Main) { accounts.openCloudLists(login) }
            assertEquals(1, issued.get())
            ui.setContent { SyncGateTheme { DavAccountsScreen(accounts) {} } }
            fun text(id: Int) = ui.onNodeWithText(app.getString(id))
            text(R.string.dav_on_server).assertIsOn()
            text(R.string.dav_only_on_phone).assertIsOff()
            text(R.string.dav_confirm).performScrollTo().performClick()
            ui.waitUntil(15_000) { !accounts.working && accounts.message != 0 }
            assertEquals(R.string.dav_synced, accounts.message)
            runBlocking {
                val reopened = TaskRepository(database)
                val linked = reopened.davCollections(DavAccountVault(vaultContext).read().single().id).single()
                assertEquals(origin + calendar, linked.href)
                val board = reopened.load()
                assertEquals("From the other device", board.activeIn(linked.listId).single().title)
                assertEquals(privateTask.listId, board.task(privateTask.id)?.listId)
                assertFalse(privateTask.listId in board.syncedListIds)
            }
        } finally { scope.cancel() }
    }
}
