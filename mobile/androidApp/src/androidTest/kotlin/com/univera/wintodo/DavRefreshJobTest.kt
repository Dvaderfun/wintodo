package com.univera.wintodo

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Parcel
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.DavFailure
import com.univera.wintodo.shared.DavFailureKind
import com.univera.wintodo.shared.TaskRepository
import com.univera.wintodo.shared.TaskViews
import com.univera.wintodo.shared.bindDavCollection
import com.univera.wintodo.shared.davCollections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

@android.annotation.TargetApi(34)
class DavRefreshJobTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val directory = TemporaryFolder(app.cacheDir)

    // A dedicated Android job namespace and an empty vault keep the installed app's
    // scheduler, real accounts and database completely outside these tests.
    private fun isolated(): Pair<Context, JobScheduler> {
        assumeTrue(Build.VERSION.SDK_INT >= 34)
        val scheduler = app.getSystemService(JobScheduler::class.java).forNamespace("dav-test-" + UUID.randomUUID())
        val ctx = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = directory.root
            override fun getSystemService(name: String): Any? =
                if (name == Context.JOB_SCHEDULER_SERVICE) scheduler else super.getSystemService(name)
        }
        return ctx to scheduler
    }

    @Test fun connectedRefreshIsOnePersistedNetworkJobWithNoAccountOrCredentialPayload() {
        val (ctx, scheduler) = isolated()
        try {
            DavRefreshJob.schedule(ctx, true)
            val saved = scheduler.allPendingJobs.single()
            val parcel = Parcel.obtain()
            val restored = try {
                saved.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                JobInfo.CREATOR.createFromParcel(parcel)
            } finally { parcel.recycle() }
            assertEquals(DavRefreshJob.JOB_ID, restored.id)
            assertEquals(ComponentName(ctx, DavRefreshJob::class.java), restored.service)
            assertTrue(restored.isPeriodic)
            assertEquals(TimeUnit.MINUTES.toMillis(30), restored.intervalMillis)
            assertTrue(restored.isPersisted)
            val manifest = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
            assertTrue(Manifest.permission.RECEIVE_BOOT_COMPLETED in manifest.requestedPermissions.orEmpty())
            assertEquals("android.permission.BIND_JOB_SERVICE", ctx.packageManager.getServiceInfo(restored.service, 0).permission)
            val network = requireNotNull(restored.requiredNetwork)
            assertTrue(network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            assertFalse(network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
            assertTrue(restored.extras.isEmpty)
            assertTrue(restored.transientExtras.isEmpty)
            assertNull(restored.clipData)
            assertNull(restored.triggerContentUris)

            scheduler.cancel(saved.id)
            assertEquals(JobScheduler.RESULT_SUCCESS, scheduler.schedule(restored))
            DavRefreshJob.schedule(ctx, true)
            DavRefreshJob.schedule(ctx, true)
            assertEquals(listOf(saved.id), scheduler.allPendingJobs.map { it.id })
        } finally { scheduler.cancelAll() }
    }

    @Test fun reopeningWithNoAccountsCancelsTheRestoredRefreshWithoutCancellingOtherJobs() = runBlocking {
        val (ctx, scheduler) = isolated()
        try {
            DavRefreshJob.schedule(ctx, true)
            assertNotNull(scheduler.getPendingJob(DavRefreshJob.JOB_ID))
            val other = JobInfo.Builder(24, ComponentName(ctx, DavRefreshJob::class.java))
                .setMinimumLatency(TimeUnit.DAYS.toMillis(1)).build()
            assertEquals(JobScheduler.RESULT_SUCCESS, scheduler.schedule(other))
            val reloaded = CompletableDeferred<Boolean>()
            val repo = TaskRepository(directory.root.resolve("restored.sqlite").path)
            val list = repo.bindDavCollection("restored", "https://test.invalid/old/", "Old calendar")
            val task = repo.createTask(list, "Edit offline").activeIn(list).single()
            val changed = CompletableDeferred<Unit>()
            val accounts = DavAccounts(repo, DavAccountVault(ctx), this,
                { connected -> DavRefreshJob.schedule(ctx, connected); reloaded.complete(connected) }, { changed.complete(Unit) })
            accounts.foreground()
            assertFalse(withTimeout(10_000) { reloaded.await() })
            withTimeout(10_000) { changed.await() }
            assertTrue(repo.load().syncedListIds.isEmpty())
            assertEquals(task.id, repo.load().activeIn(list).single().id)
            assertEquals(list, repo.bindDavCollection("restored", "https://test.invalid/old/", "Old calendar"))
            assertNull(scheduler.getPendingJob(DavRefreshJob.JOB_ID))
            assertNotNull(scheduler.getPendingJob(other.id))
        } finally { scheduler.cancelAll() }
    }

    @Test fun savedCloudAccountRemainsVisibleWhenListDiscoveryIsInterrupted() = runBlocking {
        val (ctx, _) = isolated()
        val repo = TaskRepository(directory.root.resolve("phone.sqlite").path)
        val privateTask = repo.createTask(TaskViews.all, "Only on this phone").activeIn(TaskViews.all).single()
        val vault = DavAccountVault(ctx)
        val accounts = DavAccounts(repo, vault, this, {}, {}, registeredDavEndpoint = "https://example.invalid/dav/") {
            throw DavFailure(DavFailureKind.NETWORK)
        }
        accounts.foreground()
        withTimeout(10_000) { while (accounts.working) delay(10) }
        assertTrue(accounts.ready && accounts.entries.isEmpty())
        // The browser sign-in just issued and saved a managed device credential.
        val login = DavLogin.fromInput("https://example.invalid/dav/", "acc_" + "1".repeat(32),
            "fixture-only", "dev_" + "2".repeat(32))
        vault.write(listOf(login))
        try {
            accounts.openCloudLists(login)
            fail("Expected a discovery failure")
        } catch (failure: DavFailure) { assertEquals(DavFailureKind.NETWORK, failure.kind) }
        assertEquals(login.id, accounts.entries.single().id)
        assertTrue(accounts.entries.single().managed)
        assertTrue(accounts.entries.single().lists.isEmpty())
        assertNull(accounts.found)
        assertEquals(0L, accounts.lastSync)
        val board = repo.load()
        assertTrue(board.syncedListIds.isEmpty())
        assertEquals(privateTask.id, board.activeIn(TaskViews.all).single().id)
    }

    @Test fun unreadableVaultDoesNotDetachRestoredBindings() = runBlocking {
        val (ctx, _) = isolated()
        val repo = TaskRepository(directory.root.resolve("restored.sqlite").path)
        val list = repo.bindDavCollection("existing", "https://test.invalid/old/", "Important calendar")
        // Not missing: simulate failure while opening protected account data.
        File(ctx.noBackupFilesDir, "dav-accounts.v1").writeBytes(byteArrayOf(1, 2))
        val accounts = DavAccounts(repo, DavAccountVault(ctx), this, {}, {})
        accounts.foreground()
        withTimeout(10_000) { while (accounts.working) delay(10) }
        assertFalse(accounts.ready)
        assertTrue(accounts.message != 0)
        assertEquals(setOf(list), repo.load().syncedListIds)
    }

    @Test fun switchingCloudHostsPausesTheOldAccountWithoutDroppingItsLocalEdits() = runBlocking {
        val (ctx, _) = isolated()
        val repo = TaskRepository(directory.root.resolve("switch.sqlite").path)
        val staging = DavLogin.fromInput("https://stage.example/dav/", "acc_" + "1".repeat(32),
            "fixture-only", "dev_" + "2".repeat(32))
        val list = repo.bindDavCollection(staging.id, staging.endpoint + "tasks/", "Staging tasks")
        val queued = repo.createTask(list, "Queued offline").activeIn(list).single()
        val vault = DavAccountVault(ctx)
        vault.write(listOf(staging))
        var opened = false
        var scheduled = true
        val accounts = DavAccounts(repo, vault, this, { scheduled = it }, {},
            registeredDavEndpoint = "https://prod.example/dav/") {
            opened = true
            error("The staging client must not open")
        }
        accounts.foreground()
        withTimeout(10_000) { while (accounts.working) delay(10) }
        assertFalse(opened)
        assertFalse(scheduled)
        assertEquals(0L, accounts.lastSync)
        val account = accounts.entries.single()
        assertTrue(account.paused)
        assertEquals(staging.id, account.id)
        assertEquals(list, account.lists.single().listId)
        assertEquals(staging.id, vault.read().single().id)
        assertEquals(queued.id, repo.load().activeIn(list).single().id)
    }

    @Test fun remotelyDeletedCollection404RemovesCleanListAndDetachesDirtyListWithoutBlockingLiveLists() = runBlocking {
        val origin = "https://fixture.invalid"
        val owner = "acc_" + "9".repeat(32)
        val login = DavLogin.fromInput("$origin/dav/", owner, "fixture-only", "dev_" + "8".repeat(32))
        val home = "/dav/$owner/"
        val goneCleanPath = home + "gone-clean/"
        val goneDirtyPath = home + "gone-dirty/"
        val livePath = home + "live/"
        val repo = TaskRepository(directory.root.resolve("deleted404.sqlite").path)
        val cleanId = repo.bindDavCollection(login.id, origin + goneCleanPath, "Gone clean")
        val dirtyId = repo.bindDavCollection(login.id, origin + goneDirtyPath, "Gone dirty")
        val liveId = repo.bindDavCollection(login.id, origin + livePath, "Still live")
        val offlineTask = repo.createTask(dirtyId, "Keep offline edit").activeIn(dirtyId).single()
        fun row(href: String, props: String) =
            "<d:response><d:href>$href</d:href><d:propstat><d:prop>$props</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
        fun multi(rows: String) = """<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">$rows</d:multistatus>"""
        fun calendar(path: String, name: String) = row(path,
            "<d:resourcetype><c:calendar/></d:resourcetype><d:displayname>$name</d:displayname>" +
            "<c:supported-calendar-component-set><c:comp name=\"VTODO\"/></c:supported-calendar-component-set><d:sync-token>r1</d:sync-token>")
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            val xml = request.body?.let { Buffer().apply { it.writeTo(this) }.readUtf8() }.orEmpty()
            val (code, payload) = when {
                request.method == "PROPFIND" && path == "/dav/" -> 207 to multi(row(path,
                    "<d:current-user-principal><d:href>$home</d:href></d:current-user-principal><c:calendar-home-set><d:href>$home</d:href></c:calendar-home-set>"))
                request.method == "PROPFIND" && path == home -> 207 to multi(row(home, "") + calendar(home + "tasks/", "Tasks") + calendar(livePath, "Still live"))
                path == goneCleanPath || path == goneDirtyPath -> 404 to ""
                path == livePath && request.method == "PROPFIND" -> 207 to multi(row(livePath, "<d:sync-token>r1</d:sync-token>"))
                path == livePath && "calendar-query" in xml -> 207 to multi("")
                else -> 405 to ""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("Fixture")
                .code(code).body(payload.toResponseBody()).build()
        }.build()
        val failures = mutableListOf<Exception>()
        syncAccountLists(repo, login, repo.davCollections(login.id),
            open = { AndroidDavClient(it.endpoint, it.username, it.password, http, it.managedDevice != null) }) { _, _, err ->
            if (err != null) failures += err
        }
        assertTrue("Expected zero sync failures, got $failures", failures.isEmpty())
        val board = repo.load()
        assertFalse("Clean remotely deleted list should be removed", board.collections.any { it.id == cleanId })
        assertTrue("Dirty remotely deleted list should stay locally", board.collections.any { it.id == dirtyId })
        assertEquals(listOf(offlineTask.id), board.activeIn(dirtyId).map { it.id })
        assertEquals(setOf(liveId), board.syncedListIds)
        assertEquals(listOf(liveId), repo.davCollections(login.id).map { it.listId })
    }
}
