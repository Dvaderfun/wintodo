package com.univera.wintodo

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.*
import java.net.URI
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.*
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

/** Run only through the disposable Pixel fixture. No device-wide certificate or personal account is used. */
class PixelDavPublicationGate {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()
    @get:Rule(order = 0) val folder = TemporaryFolder(context.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    private fun requireFixture() = assumeTrue(context.packageName == "com.univera.wintodo.syncgate" &&
        args.getString("fixtureCert") != null)
    private fun client(): OkHttpClient {
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(
            Base64.getDecoder().decode(args.getString("fixtureCert")).inputStream())
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null); setCertificateEntry("fixture",cert) }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
            .trustManagers.single() as X509TrustManager
        val tls = SSLContext.getInstance("TLS").apply { init(null,arrayOf(trust),null) }
        return OkHttpClient.Builder().sslSocketFactory(tls.socketFactory,trust).build()
    }
    private fun label(id: Int) = context.getString(id)
    private fun field(id: Int) = ui.onNode(hasSetTextAction() and hasText(label(id)))
    private fun button(id: Int) = ui.onNodeWithText(label(id))
    private fun saveScreen(name: String) = context.cacheDir.resolve(name).outputStream().use { out ->
        assertTrue(ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))
    }

    @Test fun emptyServerPublishesOnlyOneReviewedPrivateListAndReceivesAPeerEdit() {
        requireFixture()
        val endpoint = "https://127.0.0.1:" + args.getString("fixturePort")!!.toInt() + "/"
        val password = args.getString("fixtureSecret")!!
        val data = folder.root.resolve("phone.db").path
        val phone = TaskRepository(data)
        val selected = runBlocking { phone.createList("Pixel trip").collections.last().id }
        val task = runBlocking { phone.createTask(selected,"Pack the bag").activeIn(selected).single() }
        val step = runBlocking { phone.addStep(task.id,"Include map").steps(task.id).single() }
        runBlocking { phone.createTask(TaskViews.all,"Only on this phone") }
        val transport = client()
        val login = DavLogin.fromInput(endpoint,"fixture",password)
        val open = { record: DavLogin -> AndroidDavClient(record.endpoint,record.username,record.password,transport) }
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        val accounts = DavAccounts(phone,DavAccountVault(context),scope,{}, {},openClient = open)
        try {
            ui.activityRule.scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            ui.setContent { SyncGateTheme { DavAccountsScreen(accounts) {} } }
            ui.waitUntil(15_000) { accounts.ready && button(R.string.dav_custom_server).isDisplayed() }
            field(R.string.dav_server).assertDoesNotExist()
            saveScreen("gate-account-chooser.png")
            button(R.string.dav_custom_server).performClick()
            ui.waitUntil(15_000) { accounts.ready && field(R.string.dav_server).isDisplayed() }
            field(R.string.dav_server).performScrollTo().performTextInput(endpoint)
            field(R.string.dav_username).performScrollTo().performTextInput("fixture")
            field(R.string.dav_password).performScrollTo().performTextInput(password)
            button(R.string.dav_find).performScrollTo().performClick()
            ui.waitUntil(25_000) { accounts.found != null || (!accounts.working && accounts.message != 0) }
            assertNotNull("Discovery: " + accounts.message.takeIf { it != 0 }?.let(::label), accounts.found)
            assertTrue(accounts.found!!.isEmpty())
            button(R.string.dav_confirm).performScrollTo().assertIsNotEnabled()
            val name = context.resources.getQuantityString(R.plurals.dav_publish_count,1,"Pixel trip",1)
            ui.onNodeWithText(name).performScrollTo().performClick()
            button(R.string.dav_review_upload).performScrollTo().performClick()
            button(R.string.dav_upload_title).assertIsDisplayed()
            button(R.string.dav_back_to_lists).performClick()
            assertTrue(runBlocking { phone.davCollections(login.id).isEmpty() })
            assertTrue(runBlocking { open(login).use { it.discover().isEmpty() } })
            button(R.string.dav_review_upload).performScrollTo().performClick()
            button(R.string.dav_upload_confirm).performClick()
            ui.waitUntil(35_000) { !accounts.working && (accounts.lastSync != 0L || accounts.message != 0) }
            assertEquals("First sync: " + accounts.message.takeIf { it != 0 }?.let(::label),
                R.string.dav_synced,accounts.message)
            saveScreen("gate-connected.png")
            assertEquals(selected,runBlocking { TaskRepository(data).davCollections(login.id).single().listId })
            val saved = DavAccountVault(context).read().single()
            assertEquals(login.id,saved.id)
            runBlocking {
                open(saved).use { remote ->
                    val calendar = remote.discover().single()
                    assertEquals("Pixel trip",calendar.name)
                    val peer = TaskRepository(folder.root.resolve("peer.db").path)
                    val list = peer.bindDavCollection("second",calendar.url,calendar.name)
                    val collection = remote.collection(calendar.url)
                    assertEquals(2,collection.list().size)
                    assertEquals(2,DavSync(peer).sync(list,collection).downloaded)
                    val copy = peer.load()
                    assertEquals(task.id,copy.activeIn(list).single().id)
                    assertEquals(step.id,copy.steps(task.id).single().id)
                    peer.setCompleted(task.id,true)
                    assertEquals(1,DavSync(peer).sync(list,collection).uploaded)
                }
            }
            val previous = accounts.lastSync
            button(R.string.dav_sync_now).performScrollTo().performClick()
            ui.waitUntil(35_000) { !accounts.working && accounts.lastSync > previous }
            val final = runBlocking { TaskRepository(data).load() }
            assertTrue(final.task(task.id)!!.isCompleted)
            assertEquals(step.id,final.steps(task.id).single().id)
            assertTrue(final.collections.any { c -> final.activeIn(c.id).any { it.title == "Only on this phone" } })
        } finally { scope.cancel() }
    }

    @Test fun packageScopedOAuthReturnResolvesOnThePhoneAndDeliversOnlyMatchingState() = runBlocking {
        requireFixture()
        val address = "https://fixture.invalid/token".toHttpUrl()
        val grant = CloudSignIn(address,address,"only-this-test-state","only-this-test-verifier")
        assertFalse(CloudRedirects.accept(URI("$CLOUD_CALLBACK?state=stale&code=unused")))
        val redirect = URI("$CLOUD_CALLBACK?state=${grant.state}&code=synthetic")
        val request = Intent(Intent.ACTION_VIEW,Uri.parse(redirect.toString()))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val component = request.resolveActivity(context.packageManager)
        if (!managedSyncAvailable) {
            assertNull("Unregistered builds must not accept browser returns",component)
            return@runBlocking
        }
        assertEquals(context.packageName,component?.packageName)
        assertEquals(CloudReturnActivity::class.java.name,component?.className)
        val response = withTimeout(15_000) { CloudRedirects.await(grant) { context.startActivity(request) } }
        assertEquals(redirect,response)
        assertFalse(CloudRedirects.accept(redirect))
    }

    @Test fun continueInBrowserBuildsAPkceRequestAndReturnsToTheTrialOffer() {
        requireFixture()
        val origin = "https://issuer.invalid"
        val owner = "acc_" + "1".repeat(32)
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val text = when (request.url.encodedPath) {
                "/.well-known/oauth-authorization-server" -> """{"issuer":"$origin","authorization_endpoint":"$origin/authorize","token_endpoint":"$origin/token",
                    "response_types_supported":["code"],"grant_types_supported":["authorization_code"],"scopes_supported":["CloudSync.Access"],
                    "code_challenge_methods_supported":["S256"],"token_endpoint_auth_methods_supported":["none"]}"""
                "/token" -> """{"access_token":"fixture-access","token_type":"Bearer"}"""
                "/v1/account" -> """{"account_id":"$owner"}"""
                "/v1/account/status" -> """{"account_id":"$owner","state":"trial_available"}"""
                else -> error("Unexpected authorization flow request")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(text.toResponseBody()).build()
        }.build()
        val api = CloudPilotApi(CloudPilotConfig(origin,"pixel-client","CloudSync.Access",origin),transport)
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        val accounts = DavAccounts(TaskRepository(folder.root.resolve("cloud.db").path),DavAccountVault(context),scope,{}, {})
        val launched = java.util.concurrent.atomic.AtomicReference<Intent>()
        val showCloud = mutableStateOf(true)
        try {
            ui.setContent { SyncGateTheme {
                if (showCloud.value) ConfiguredCloudAccount(accounts,api,rememberManagedCloudController(null),{ showCloud.value = false },launched::set)
            } }
            button(R.string.cloud_sign_in).performClick()
            ui.waitUntil(15_000) { launched.get() != null }
            button(R.string.cloud_wait_title).assertIsDisplayed()
            button(R.string.cloud_cancel).assertIsEnabled()
            val intent = launched.get()
            assertEquals(Intent.ACTION_VIEW,intent.action)
            assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
            val uri = intent.data!!
            assertEquals("https",uri.scheme); assertEquals("issuer.invalid",uri.host); assertEquals("/authorize",uri.path)
            assertEquals("pixel-client",uri.getQueryParameter("client_id"))
            assertEquals(CLOUD_CALLBACK,uri.getQueryParameter("redirect_uri"))
            assertEquals("S256",uri.getQueryParameter("code_challenge_method"))
            assertTrue(uri.getQueryParameter("code_challenge")!!.isNotBlank())
            assertFalse(CloudRedirects.accept(URI("$CLOUD_CALLBACK?state=stale&code=test")))
            assertTrue(CloudRedirects.accept(URI("$CLOUD_CALLBACK?state=" + uri.getQueryParameter("state") + "&code=test")))
            ui.waitUntil(15_000) { button(R.string.cloud_start_trial).isDisplayed() }
            button(R.string.cloud_not_now).performClick()
            button(R.string.cloud_start_trial).assertDoesNotExist()
            ui.runOnIdle { showCloud.value = true }
            button(R.string.cloud_sign_in).assertIsDisplayed()
            button(R.string.cloud_start_trial).assertDoesNotExist()
            button(R.string.cloud_manage).assertDoesNotExist()
        } finally { scope.cancel() }
    }
}
