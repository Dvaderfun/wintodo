package com.univera.wintodo

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import com.univera.wintodo.shared.DavFailure
import com.univera.wintodo.shared.DavFailureKind
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import kotlin.test.*

class CloudPilotTest {
    private class Broker : AutoCloseable {
        private val cert = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        private val trust = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val http = OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(),trust.trustManager).followRedirects(false).build()
        private val server = HttpsServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),0)
        val origin = "https://127.0.0.1:${server.address.port}"
        val api = CloudPilotApi(CloudPilotConfig(origin,"test-mobile","CloudSync.Access",origin),http)
        val owner = "acc_" + "a".repeat(32)
        val device = "dev_" + "b".repeat(32)
        var displayName = "Тест Example"
        var listed = listOf(device)
        var access = "trial_available"
        var registered = true
        var tokenEndpoint = "$origin/token"
        var directStatus = 200
        var issueStatus = 201
        var challengeMethod = "S256"
        val requests = CopyOnWriteArrayList<String>()
        var challenge = ""
        fun parse(raw: String) = raw.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='),"UTF-8") }
        init {
            server.httpsConfigurator = HttpsConfigurator(HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext())
            server.createContext("/") { x ->
                val path = x.requestURI.rawPath
                requests += x.requestMethod + " " + path
                var status = 200
                val json = try {
                    when (path) {
                        "/.well-known/oauth-authorization-server" -> {
                            status = directStatus
                            """{"issuer":"$origin","authorization_endpoint":"$origin/authorize","token_endpoint":"$tokenEndpoint",
                                "response_types_supported":["code"],"grant_types_supported":["authorization_code"],
                                "scopes_supported":["CloudSync.Access"],"code_challenge_methods_supported":["$challengeMethod"],
                                "token_endpoint_auth_methods_supported":["none"]}"""
                        }
                        "/legacy/.well-known/openid-configuration" -> """{"issuer":"$origin/legacy","authorization_endpoint":"$origin/authorize","token_endpoint":"$origin/token"}"""
                        "/authorize" -> {
                            val f = parse(x.requestURI.rawQuery)
                            check(f["response_type"] == "code" && f["code_challenge_method"] == "S256" &&
                                f["scope"] == "CloudSync.Access" && f["redirect_uri"] == CLOUD_CALLBACK)
                            challenge = f.getValue("code_challenge")
                            x.responseHeaders.set("Location",CLOUD_CALLBACK + "?code=one-time&state=" + f.getValue("state"))
                            status = 302; ""
                        }
                        "/token" -> {
                            val f = parse(x.requestBody.use { it.readBytes().decodeToString() })
                            val actual = Base64.getUrlEncoder().withoutPadding().encodeToString(
                                MessageDigest.getInstance("SHA-256").digest(f.getValue("code_verifier").toByteArray()))
                            check(f["code"] == "one-time" && f["redirect_uri"] == CLOUD_CALLBACK && actual == challenge)
                            val name = if (displayName.isEmpty()) "" else ""","display_name":"$displayName""""
                            """{"token_type":"Bearer","access_token":"test-api-access"$name}"""
                        }
                        else -> {
                            check(x.requestHeaders.getFirst("Authorization") == "Bearer test-api-access")
                            check(x.requestBody.use { it.readBytes() }.isEmpty())
                            when (path) {
                                "/v1/account" -> """{"account_id":"$owner"}"""
                                "/v1/account/status","/v1/account/trial" -> {
                                    if (!registered) status = 404
                                    if (path.endsWith("trial")) access = "trial_active"
                                    val until = if (access.endsWith("_active")) ""","access_until":"2026-12-08T12:00:00Z"""" else ""
                                    """{"account_id":"$owner","state":"$access"$until}"""
                                }
                                "/v1/account/devices" -> if (x.requestMethod == "GET") {
                                    val rows = listed.joinToString(",") { """{"id":"$it","created_at":"2026-12-01T12:00:00Z"}""" }
                                    """{"devices":[$rows]}"""
                                }
                                    else { status = issueStatus; """{"account_id":"$owner","device_id":"$device","password":"test-device-secret"}""" }
                                "/v1/account/devices/$device" -> { status = 204; "" }
                                else -> error("Unexpected request")
                            }
                        }
                    }
                } catch (_: Exception) { status = 400; "" }
                val body = json.toByteArray()
                x.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
                x.responseBody.use { if (body.isNotEmpty()) it.write(body) }
            }
            server.start()
        }
        fun browser(flow: CloudSignIn): URI = http.newCall(Request.Builder().url(flow.browser).build()).execute().use {
            assertEquals(302,it.code); URI(it.header("Location"))
        }
        override fun close() = server.stop(0)
    }

    @Test fun nativeAuthorizationCodeActivatesOnlyOnConsentAndReusesTheDeviceCredential() = runBlocking {
        Broker().use { b ->
            var stored: DavLogin? = null
            val session = CloudPilotSession(b.api,{ _,_ -> stored },{ stored = it })
            val flow = b.api.begin()
            val redirect = b.browser(flow)
            assertNull(flow.callback(URI("$CLOUD_CALLBACK?state=other&code=one-time")))
            assertNull(flow.callback(URI(redirect.toString() + "&state=" + flow.state)))
            assertNull(flow.callback(URI(redirect.toString().replace("://oauth/","://other/"))))
            assertEquals(CloudAccess.TRIAL_AVAILABLE,session.signIn(flow,redirect).access)
            assertFalse(b.requests.any { it.endsWith("/trial") || it.endsWith("/devices") })
            assertFailsWith<IllegalStateException> { session.credential() }
            assertEquals(CloudAccess.TRIAL_ACTIVE,session.startTrial().access)
            val first = session.credential()
            assertEquals(b.displayName,first.displayName); assertEquals(b.owner,first.username); assertEquals(b.device,first.managedDevice)
            assertEquals("test-device-secret",first.password); assertEquals(b.origin + "/dav/", first.endpoint)
            assertSame(first,session.credential())
            b.access = "paid_active"
            b.displayName = "" // A legacy server sends no profile on recheck.
            val secondSignIn = b.api.begin()
            assertEquals(CloudAccess.PAID_ACTIVE,session.signIn(secondSignIn,b.browser(secondSignIn)).access)
            assertSame(first,session.credential())
            b.displayName = "Jamie Example"
            val rename = b.api.begin()
            assertEquals(b.displayName, session.signIn(rename,b.browser(rename),b.owner).displayName)
            val refreshed = session.credential()
            assertEquals(b.displayName, refreshed.displayName)
            assertEquals(first.id, refreshed.id); assertEquals(first.password, refreshed.password)
            assertEquals(1,b.requests.count { it == "POST /v1/account/trial" })
            assertEquals(1,b.requests.count { it == "POST /v1/account/devices" })
            val connected = session.devices().single()
            assertEquals(first.managedDevice,connected.id)
            assertSame(refreshed,session.revoke(connected.id))
            assertTrue(b.requests.last().startsWith("DELETE /v1/account/devices/"))
        }
    }
    @Test fun expiredAccountsCannotIssueCredentialsAndDiscoveryCannotRedirectSecrets() = runBlocking {
        Broker().use { b ->
            b.access = "expired"
            val session = CloudPilotSession(b.api,{ _,_ -> null },{ fail("must not store a device credential") })
            val flow = b.api.begin()
            assertEquals(CloudAccess.EXPIRED,session.signIn(flow,b.browser(flow)).access)
            assertFailsWith<IllegalStateException> { session.credential() }
            assertFailsWith<IllegalStateException> { session.startTrial() }
            assertFalse(b.requests.any { it.endsWith("/devices") || it.endsWith("/trial") })
            b.tokenEndpoint = "https://other.invalid/token"
            assertFailsWith<IllegalStateException> { b.api.begin() }
            assertEquals("GET /.well-known/oauth-authorization-server",b.requests.last())
        }
    }
    @Test fun directDiscoveryRequiresS256AndNeverDowngradesToAProviderOnFailure() = runBlocking {
        Broker().use { b ->
            b.challengeMethod = "plain"
            assertFailsWith<IllegalStateException> { b.api.begin() }
            b.directStatus = 404
            assertEquals(404,assertFailsWith<CloudHttpError> { b.api.begin() }.status)
            assertEquals(listOf("GET /.well-known/oauth-authorization-server","GET /.well-known/oauth-authorization-server"), b.requests)
            val legacy = CloudPilotApi(CloudPilotConfig(b.origin + "/legacy","test-mobile","api://tasks/CloudSync.Access",b.origin),b.http)
            assertEquals("/authorize",legacy.begin().browser.encodedPath)
            assertEquals("GET /legacy/.well-known/openid-configuration",b.requests.last())
        }
    }
    @Test fun editingAnExistingAccountCannotUseThePreviousSessionOrAnotherBrowserIdentity() = runBlocking {
        Broker().use { b ->
            val session = CloudPilotSession(b.api,{ _,_ -> null },{ fail("Wrong account cannot save a device") })
            val initial = b.api.begin()
            session.signIn(initial,b.browser(initial),b.owner)
            val wrong = b.api.begin()
            assertFailsWith<CloudAccountMismatch> {
                session.signIn(wrong,b.browser(wrong),"acc_" + "b".repeat(32))
            }
            assertEquals("GET /v1/account/status",b.requests.last())
            b.registered = false
            val unknown = b.api.begin()
            assertFailsWith<CloudAccountMismatch> { session.signIn(unknown,b.browser(unknown),b.owner) }
            assertNull(session.status)
            assertFails { session.startTrial() }; assertFails { session.credential() }
            assertFails { session.devices() }; assertFails { session.revoke(b.device) }
            assertEquals(listOf("GET /v1/account/status","GET /v1/account/status","GET /v1/account/status"),
                b.requests.filter { it.contains("/v1/account") })
        }
    }

    @Test fun aNewDeviceIsRevokedIfTheEncryptedVaultCannotSaveIt() = runBlocking {
        Broker().use { b ->
            b.access = "paid_active"
            val session = CloudPilotSession(b.api,{ _,_ -> null },{ throw java.io.IOException("test vault unavailable") })
            val flow = b.api.begin()
            session.signIn(flow,b.browser(flow))
            val attempt = CloudAttempt(CloudStep.SIGN_IN)
            val e = assertFailsWith<java.io.IOException> { session.credential(attempt = attempt) }
            assertEquals(CloudStep.SAVE_DEVICE,attempt.step)
            val problem = cloudProblem(attempt.step,e)
            assertEquals(R.string.dav_vault_error,problem.label)
            assertEquals("operation=SAVE_DEVICE category=LOCAL_IO",problem.diagnostic)
            assertTrue(b.requests.takeLast(2) == listOf("POST /v1/account/devices","DELETE /v1/account/devices/${b.device}"))
        }
    }
    @Test fun afterActiveStatusAnExpiredAccountSessionAndARejectedDavPasswordNeedDifferentActions() = runBlocking {
        Broker().use { b ->
            b.access = "trial_active"
            val session = CloudPilotSession(b.api,{ _,_ -> null },{ fail("The service rejected this grant") })
            val flow = b.api.begin()
            assertEquals(CloudAccess.TRIAL_ACTIVE, session.signIn(flow,b.browser(flow)).access)
            for ((status, label) in listOf(401 to R.string.cloud_session_expired, 409 to R.string.cloud_full,
                    503 to R.string.dav_server_busy_error)) {
                b.issueStatus = status
                val attempt = CloudAttempt(CloudStep.SIGN_IN)
                val e = assertFailsWith<CloudHttpError> { session.credential(attempt = attempt) }
                val problem = cloudProblem(attempt.step,e)
                assertEquals(label,problem.label)
                assertEquals("operation=ISSUE_DEVICE category=ACCOUNT_HTTP status=$status",problem.diagnostic)
            }
            assertFalse(b.requests.any { it.startsWith("DELETE") })
            assertEquals(R.string.cloud_replace_hint,
                cloudProblem(CloudStep.LISTS,DavFailure(DavFailureKind.AUTHENTICATION)).label)
        }
    }
    @Test fun failedListDiscoveryKeepsItsOwnRecoveryAndNeverLogsExceptionText() {
        val retry = cloudProblem(CloudStep.LISTS,DavFailure(DavFailureKind.NETWORK))
        assertEquals(R.string.dav_network_error,retry.label)
        assertEquals("operation=LISTS category=DAV_NETWORK",retry.diagnostic)
        assertEquals(R.string.cloud_discovery_response_error,
            cloudProblem(CloudStep.LISTS,DavFailure(DavFailureKind.PROTOCOL)).label)
        val unknown = cloudProblem(CloudStep.LISTS,IllegalStateException("sensitive request details"))
        assertEquals(R.string.cloud_lists_error,unknown.label)
        assertEquals("operation=LISTS category=UNEXPECTED",unknown.diagnostic)
    }
    @Test fun aDevicePickerCannotOfferMalformedDuplicateOrMoreThanEightDeviceIds() = runBlocking {
        Broker().use { b ->
            val session = CloudPilotSession(b.api,{ _,_ -> null },{})
            val flow = b.api.begin()
            session.signIn(flow,b.browser(flow))
            val ids = (0..8).map { "dev_" + it.toString(16).padStart(32,'0') }
            b.listed = ids.take(8)
            assertEquals(b.listed,session.devices().map { it.id })
            for (bad in listOf(listOf("not-a-device"), listOf(b.device,b.device), ids)) {
                b.listed = bad
                assertFailsWith<IllegalStateException> { session.devices() }
            }
            assertTrue(b.requests.none { it.startsWith("DELETE ") })
        }
    }
}
