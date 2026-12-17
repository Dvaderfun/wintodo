package com.univera.wintodo

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import com.univera.wintodo.shared.*
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicReference
import javax.net.SocketFactory
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate

class AndroidDavClientTest {
    private class Server : AutoCloseable {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        val trusted = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val client = OkHttpClient.Builder().sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager).build()
        val server = HttpsServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        val base = "https://127.0.0.1:${server.address.port}"
        data class Request(val method: String, val path: String, val headers: Map<String, List<String>>, val body: String)
        data class Response(val code: Int, val body: String, val headers: Map<String,String>)
        val requests = mutableListOf<Request>()
        private val responses = ArrayDeque<Response>()
        init {
            val tls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
            server.httpsConfigurator = HttpsConfigurator(tls.sslContext())
            server.createContext("/") { x ->
                val response = synchronized(responses) {
                    requests += Request(x.requestMethod, x.requestURI.rawPath, x.requestHeaders.mapKeys { it.key.lowercase() },
                        x.requestBody.use { it.readBytes().decodeToString() })
                    responses.poll() ?: Response(500, "", emptyMap())
                }
                response.headers.forEach { (name, value) -> x.responseHeaders.set(name, value) }
                val bytes = response.body.encodeToByteArray()
                x.sendResponseHeaders(response.code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                x.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
            }
            server.start()
        }
        fun queue(code: Int, body: String = "", vararg headers: Pair<String,String>) {
            synchronized(responses) { responses.add(Response(code,body,headers.toMap())) }
        }
        fun open(endpoint: String = "$base/") = AndroidDavClient(endpoint, "demo", "example", client)
        override fun close() = server.stop(0)
    }
    private fun multi(vararg entries: String, token: String? = null, more: Boolean = false) =
        "<D:multistatus xmlns:D=\"DAV:\" xmlns:C=\"urn:ietf:params:xml:ns:caldav\" xmlns:S=\"http://calendarserver.org/ns/\">" +
            entries.joinToString("") + (token?.let { "<D:sync-token>$it</D:sync-token>" } ?: "") +
            (if (more) "<U:more xmlns:U=\"urn:univera:wintodo:caldav\"/>" else "") + "</D:multistatus>"
    private fun entry(href: String, props: String) = "<D:response><D:href>$href</D:href><D:propstat><D:prop>$props</D:prop>" +
        "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"

    @Test fun verifyingCloudHomeClosesItsPersistentTlsSocketOffTheCallingThread() = runBlocking {
        val uiThread = Thread.currentThread()
        val closedOn = AtomicReference<Thread>()
        val sockets = object : SocketFactory() {
            override fun createSocket(): Socket = object : Socket() {
                override fun close() {
                    closedOn.compareAndSet(null, Thread.currentThread())
                    super.close()
                }
            }
            override fun createSocket(host: String, port: Int): Socket = error("Unexpected socket overload")
            override fun createSocket(host: InetAddress, port: Int): Socket = error("Unexpected socket overload")
            override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int): Socket = error("Unexpected socket overload")
            override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket = error("Unexpected socket overload")
        }
        Server().use { s ->
            val owner = "acc_" + "a".repeat(32)
            val home = "/dav/$owner/"
            s.queue(207, multi(entry("/dav/", "<D:current-user-principal><D:href>${home}</D:href></D:current-user-principal>" +
                "<C:calendar-home-set><D:href>${home}</D:href></C:calendar-home-set>")))
            val http = s.client.newBuilder().socketFactory(sockets).build()
            withDavClient({ AndroidDavClient("${s.base}/dav/", owner, "secret", http, managed = true) }) {
                assertSame(uiThread, Thread.currentThread())
                assertEquals(s.base + home, it.verifyManagedHome())
                assertNull(closedOn.get(), "HTTP/1.1 must leave a live TLS socket for scoped cleanup")
            }
            assertNotSame(uiThread, assertNotNull(closedOn.get()), "TLS shutdown must finish off the caller's thread")
        }
    }

    @Test fun customDownloadBudgetCountsPagedMetadataButDoesNotCapManagedSync() = runBlocking {
        val owner = "acc_" + "a".repeat(32)
        val origin = "https://sync.example.invalid"
        val folder = "/dav/$owner/tasks/"
        val one = "$origin${folder}one.ics"
        val two = "$origin${folder}two.ics"
        val previous = DavCheckpoint("sync:before", mapOf(one to "\"one\"", two to "\"two\""))
        // Fifteen resource reads use 60 MiB. The first valid listing page
        // contains only metadata but consumes the rest of the custom budget.
        val responseBytes = 4 * 1024 * 1024
        val resource = ByteArray(responseBytes) { ' '.code.toByte() }
        fun member(name: String) = entry(folder + "$name.ics", "<D:getetag>&quot;$name&quot;</D:getetag>")
        val first = multi(member("one"), more = true).padEnd(responseBytes).encodeToByteArray()
        val last = multi(member("two"), token = "after").encodeToByteArray()
        for (managed in listOf(false, true)) {
            val cursors = mutableListOf<String?>()
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("test")
                if (request.method == "GET") response.code(200).header("ETag", "\"one\"").body(resource.toResponseBody())
                else {
                    assertEquals("REPORT", request.method)
                    assertEquals("1", request.header("Wintodo-DAV-Paging"))
                    val cursor = request.header("Wintodo-DAV-Cursor")
                    cursors += cursor
                    response.code(207).body((if (cursor == null) first else last).toResponseBody())
                    if (cursor == null) response.header("Wintodo-DAV-Next", "after-one")
                }
                response.build()
            }.build()
            AndroidDavClient("$origin/dav/", owner, "synthetic", http, managed).use { client ->
                val remote = client.collection(origin + folder)
                repeat(15) { assertEquals(responseBytes, remote.get(one)?.body?.length) }
                if (managed) assertEquals(previous.copy(token = "sync:after"), remote.snapshot(previous))
                else assertEquals(DavFailureKind.PROTOCOL, assertFailsWith<DavFailure> { remote.snapshot(previous) }.kind)
            }
            assertEquals(listOf(null, "after-one"), cursors)
        }
    }

    @Test fun discoversThroughWellKnownAndPrincipalAndOnlyOffersTaskCalendars() = runBlocking {
        Server().use { s ->
            s.queue(301, "", "Location" to "/dav/")
            s.queue(207,multi(entry("/dav/","<D:current-user-principal><D:href>/p/me/</D:href></D:current-user-principal>")))
            s.queue(207,multi(entry("/p/me/","<C:calendar-home-set><D:href>/home/</D:href></C:calendar-home-set>")))
            fun calendar(type: String) = "<D:resourcetype><D:collection/><C:calendar/></D:resourcetype>" +
                "<D:displayname>My calendar</D:displayname><C:supported-calendar-component-set><C:comp name=\"$type\"/></C:supported-calendar-component-set>"
            s.queue(207,multi(entry("/home/","<D:resourcetype><D:collection/></D:resourcetype>"),
                entry("/home/events/",calendar("VEVENT")),entry("/home/todos/",calendar("VTODO"))))
            s.open().use { assertEquals(listOf(DiscoveredDavCalendar("${s.base}/home/todos/","My calendar")),it.discover()) }
            assertEquals(listOf("/.well-known/caldav","/dav/","/p/me/","/home/"),s.requests.map { it.path })
            assertTrue(s.requests.all { it.method == "PROPFIND" && it.headers["authorization"]?.single()?.startsWith("Basic ") == true })
            assertEquals("1",s.requests.last().headers["depth"]?.single())
        }
    }

    @Test fun managedForegroundReadsOnlyHomeTokensAndRejectsForeignOrIncompletePages(): Unit = runBlocking {
        Server().use { s ->
            val owner = "acc_" + "a".repeat(32)
            val home = "/dav/$owner/"
            val self = entry(home,"")
            fun list(path:String, token:String, type:String = "VTODO") = entry(path,
                "<D:resourcetype><C:calendar/></D:resourcetype><D:displayname>Tasks</D:displayname>" +
                "<C:supported-calendar-component-set><C:comp name=\"$type\"/></C:supported-calendar-component-set><D:sync-token>$token</D:sync-token>")
            AndroidDavClient(s.base + "/dav/",owner,"secret",s.client,managed = true).use { client ->
                s.queue(207,multi(self,list(home + "first/","v1"),more = true),"Wintodo-DAV-Next" to "page2")
                s.queue(207,multi(self,list(home + "second/","v3"),list(home + "events/","v2","VEVENT")))
                assertEquals(listOf(DiscoveredDavCalendar(s.base + home + "first/","Tasks","sync:v1"),
                    DiscoveredDavCalendar(s.base + home + "second/","Tasks","sync:v3")),client.managedCollections())
                assertEquals(listOf(null,"page2"),s.requests.map { it.headers["wintodo-dav-cursor"]?.single() })
                assertTrue(s.requests.all { it.path == home && it.method == "PROPFIND" && it.headers["depth"] == listOf("1")
                    && it.body.contains("<d:sync-token/>") && !it.body.contains("calendar-data") })
                s.queue(207,multi(self,list("/dav/other/tasks/","x")))
                assertFailsWith<DavFailure> { client.managedCollections() }
                s.queue(207,multi(self,list(home + "first/","v1"),more = true))
                assertFailsWith<DavFailure> { client.managedCollections() }
            }
        }
    }

    @Test fun managedDiscoveryVerifiesBothOwnerPathsBeforeEnumeratingAnyLists() = runBlocking {
        Server().use { s ->
            val owner = "acc_" + "a".repeat(32)
            val home = "/dav/$owner/"
            val other = "/dav/acc_" + "b".repeat(32) + "/"
            fun root(principal: String, advertised: String) = multi(entry("/dav/",
                "<D:current-user-principal><D:href>$principal</D:href></D:current-user-principal>" +
                "<C:calendar-home-set><D:href>$advertised</D:href></C:calendar-home-set>"))
            val task = "<D:resourcetype><D:collection/><C:calendar/></D:resourcetype><D:displayname>Tasks</D:displayname>"
            AndroidDavClient(s.base + "/dav/",owner,"secret",s.client,managed = true).use { client ->
                for ((principal,advertised) in listOf(other to other,other to home,home to other,home to home.trimEnd('/'))) {
                    s.queue(207,root(principal,advertised))
                    assertEquals(DavFailureKind.PROTOCOL,assertFailsWith<DavFailure> { client.discoverHome() }.kind)
                }
                assertTrue(s.requests.all { it.path == "/dav/" && it.headers["depth"]?.single() == "0" })
                s.queue(207,root(home,home)); s.queue(302,"","Location" to other)
                assertFailsWith<DavFailure> { client.discoverHome() }
                s.queue(207,root(home,home)); s.queue(207,multi(entry(other + "foreign/",task)))
                assertFailsWith<DavFailure> { client.discoverHome() }
                assertFailsWith<DavFailure> { client.collection(s.base + other + "foreign/") }
                s.queue(207,root(home,home)); s.queue(207,multi(entry(home + "tasks/",task)))
                assertEquals(DavDiscovery(listOf(DiscoveredDavCalendar(s.base + home + "tasks/","Tasks")),s.base + home),
                    client.discoverHome())
                assertTrue(s.requests.all { it.path == "/dav/" || it.path == home })
            }
        }
    }

    @Test fun discoveryAndTaskInventoryWalkAllPagesWithTheSameRequest() = runBlocking {
        Server().use { s ->
            val home = "/dav/"
            val folder = home + "first/"
            val root = entry(home, "<D:resourcetype><D:collection/></D:resourcetype>")
            fun list(href: String, name: String) = entry(href, "<D:resourcetype><D:collection/><C:calendar/>" +
                "</D:resourcetype><D:displayname>$name</D:displayname>")
            s.queue(207, multi(entry(home, "<C:calendar-home-set><D:href>$home</D:href></C:calendar-home-set>")))
            s.queue(207, multi(root, list(folder, "First"), more = true), "Wintodo-DAV-Next" to "home-page_2")
            s.queue(207, multi(root, list(home + "second/", "Second")))
            s.queue(207, multi(entry(folder, "<D:sync-token>before</D:sync-token>")))
            s.queue(207, multi(entry(folder + "a.ics", "<D:getetag>&quot;a&quot;</D:getetag>"), more = true), "Wintodo-DAV-Next" to "query-page_2")
            s.queue(207, multi(entry(folder + "b.ics", "<D:getetag>&quot;b&quot;</D:getetag>")))
            s.open(s.base + home).use { client ->
                assertEquals(listOf("First", "Second"), client.discover().map { it.name })
                val snapshot = client.collection(s.base + folder).snapshot(null)
                assertEquals(mapOf(s.base + folder + "a.ics" to "\"a\"", s.base + folder + "b.ics" to "\"b\""), snapshot.entries)
                assertEquals("sync:before", snapshot.token)
            }
            assertEquals(listOf("PROPFIND", "PROPFIND", "PROPFIND", "PROPFIND", "REPORT", "REPORT"), s.requests.map { it.method })
            assertEquals(listOf(null, null, "home-page_2", null, null, "query-page_2"),
                s.requests.map { it.headers["wintodo-dav-cursor"]?.single() })
            for ((first, next) in listOf(1 to 2, 4 to 5)) {
                assertEquals(s.requests[first].path, s.requests[next].path)
                assertEquals(s.requests[first].body, s.requests[next].body)
                assertEquals("1", s.requests[first].headers["wintodo-dav-paging"]?.single())
                assertEquals("1", s.requests[next].headers["wintodo-dav-paging"]?.single())
            }
        }
    }

    @Test fun deltaRetriesFromTheSavedTokenWhenAContinuationIsStale() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val path = "/todo/"
            val base = s.base + path
            val previous = DavCheckpoint("sync:saved", mapOf(base + "a.ics" to "\"old\""))
            val remote = client.collection(base)
            fun member(name: String, tag: String, withData: Boolean = false) = entry(path + name + ".ics",
                "<D:getetag>&quot;$tag&quot;</D:getetag>" + if (withData)
                    "<C:calendar-data>BEGIN:VCALENDAR\nBEGIN:VTODO\nUID:$name\nEND:VTODO\nEND:VCALENDAR</C:calendar-data>" else "")
            s.queue(207, multi(member("a", "a"), more = true), "Wintodo-DAV-Next" to "stale-cursor")
            s.queue(409)
            assertEquals(DavFailureKind.TEMPORARY_SERVER, assertFailsWith<DavFailure> { remote.snapshot(previous) }.kind)
            assertEquals(2, s.requests.size) // No full refresh or resource reads from a partial delta.
            s.queue(207, multi(member("a", "a"), more = true), "Wintodo-DAV-Next" to "live-cursor")
            s.queue(207, multi(member("b", "b"), token = "final-token"))
            s.queue(207, multi(member("a", "a", true), member("b", "b", true)))
            val result = remote.snapshot(previous)
            assertEquals("sync:final-token", result.token)
            assertEquals(mapOf(base + "a.ics" to "\"a\"", base + "b.ics" to "\"b\""), result.entries)
            assertEquals(1, s.requests.take(4).map { it.body }.distinct().size)
            assertContains(s.requests.first().body, "<d:sync-token>saved</d:sync-token>")
            assertEquals(listOf(null, "stale-cursor", null, "live-cursor", null),
                s.requests.map { it.headers["wintodo-dav-cursor"]?.single() })
            assertFalse(s.requests.last().headers.containsKey("wintodo-dav-paging"))
        } }
    }

    @Test fun malformedPagesCannotProduceANewInventory() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val path = "/todo/"
            val previous = DavCheckpoint("sync:saved", emptyMap())
            val remote = client.collection(s.base + path)
            fun member(name: String) = entry(path + name + ".ics", "<D:getetag>&quot;tag&quot;</D:getetag>")
            s.queue(207, multi(member("a"), more = true), "Wintodo-DAV-Next" to "bad, header")
            assertEquals(DavFailureKind.PROTOCOL, assertFailsWith<DavFailure> { remote.snapshot(previous) }.kind)
            assertEquals(1, s.requests.size)
            s.queue(207, multi(member("a"), token = "early", more = true), "Wintodo-DAV-Next" to "first-page")
            assertEquals(DavFailureKind.PROTOCOL, assertFailsWith<DavFailure> { remote.snapshot(previous) }.kind)
            assertEquals(2, s.requests.size)
            s.queue(207, multi(member("a"), more = true), "Wintodo-DAV-Next" to "repeat")
            s.queue(207, multi(member("b"), more = true), "Wintodo-DAV-Next" to "repeat")
            assertEquals(DavFailureKind.PROTOCOL, assertFailsWith<DavFailure> { remote.snapshot(previous) }.kind)
            assertEquals(4, s.requests.size)
            s.queue(207, multi(member("a"), more = true), "Wintodo-DAV-Next" to "first-page")
            s.queue(207, multi(member("a"), token = "final"))
            assertEquals(DavFailureKind.PROTOCOL, assertFailsWith<DavFailure> { remote.snapshot(previous) }.kind)
            assertEquals(6, s.requests.size)
            s.queue(207, multi(member("a"), more = true), "Wintodo-DAV-Next" to "first-page")
            s.queue(207, "<D:multistatus xmlns:D=\"DAV:\">")
            assertEquals(DavFailureKind.PROTOCOL, assertFailsWith<DavFailure> { remote.snapshot(previous) }.kind)
            assertEquals(8, s.requests.size)
            assertTrue(s.requests.all { it.method == "REPORT" })
        } }
    }

    @Test fun incompleteInventoryCannotBeAcceptedWhenAContinuationSignalIsMissing() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val path = "/todo/"
            val remote = client.collection(s.base + path)
            val metadata = multi(entry(path, "<D:sync-token>before</D:sync-token>"))
            val member = entry(path + "a.ics", "<D:getetag>&quot;a&quot;</D:getetag>")
            s.queue(207, metadata)
            s.queue(207, multi(member, more = true)) // A proxy stripped Wintodo-DAV-Next.
            assertEquals(DavFailureKind.PROTOCOL, assertFailsWith<DavFailure> { remote.snapshot(null) }.kind)
            s.queue(207, metadata)
            s.queue(207, multi(member), "Wintodo-DAV-Next" to "missing-marker")
            assertEquals(DavFailureKind.PROTOCOL, assertFailsWith<DavFailure> { remote.snapshot(null) }.kind)
            assertEquals(listOf("PROPFIND", "REPORT", "PROPFIND", "REPORT"), s.requests.map { it.method })
            assertTrue(s.requests.none { it.headers.containsKey("wintodo-dav-cursor") })
        } }
    }

    @Test fun calendarCreationUsesTheReservedPathAndOnlyRecoversWithItsOwnProof() = runBlocking {
        Server().use { s ->
            val id = "11665235-9871-4cca-88dd-6243ca173bc8"
            val proof = "664ab380-f0b9-4749-891d-959a1b247001"
            val intent = DavPublication("a",s.base + "/home/","list",id,proof,"A & B")
            val path = "/home/$id/"
            fun existing(marker: String) = multi(entry(path,"<D:resourcetype><D:collection/><C:calendar/></D:resourcetype>" +
                "<D:displayname>A &amp; B</D:displayname><C:calendar-description>$marker</C:calendar-description>"))
            s.queue(404); s.queue(201)
            s.queue(207,existing(intent.marker))
            s.queue(207,existing("Someone else"))
            s.open().use { client ->
                client.createCalendar(intent)
                client.createCalendar(intent)
                assertFailsWith<DavPublicationCollision> { client.createCalendar(intent) }
            }
            assertEquals(listOf("PROPFIND","MKCALENDAR","PROPFIND","PROPFIND"),s.requests.map { it.method })
            assertTrue(s.requests.all { it.path == path })
            assertEquals("*",s.requests[1].headers["if-none-match"]?.single())
            assertContains(s.requests[1].body,"A &amp; B")
            assertContains(s.requests[1].body,intent.marker)
            assertContains(s.requests[1].body,"VTODO")
        }
    }

    @Test fun droppedReadCanReconnectOnceButAWriteWithALostReplyIsNeverReplayed() = runBlocking {
        Server().use { s ->
            var lostReport = false
            val transport = s.client.newBuilder().addInterceptor { chain ->
                val reply = chain.proceed(chain.request())
                when (chain.request().method) {
                    "REPORT" -> if (lostReport) return@addInterceptor reply else lostReport = true
                    "GET", "PUT", "DELETE" -> Unit
                    else -> return@addInterceptor reply
                }
                reply.close()
                throw java.net.SocketException("Fixture dropped the connection after receiving the request")
            }.build()
            val folder = s.base + "/tasks/"
            val href = folder + "one.ics"
            s.queue(207, multi(entry("/tasks/", "")))
            repeat(2) { s.queue(207, multi(entry("/tasks/one.ics", "<D:getetag>&quot;r&quot;</D:getetag>"))) }
            s.queue(201, "", "ETag" to "\"new\"")
            s.queue(204)
            repeat(2) { s.queue(200, "one", "ETag" to "\"r\"") }
            AndroidDavClient(s.base, "demo", "example", transport).use {
                val remote = it.collection(folder)
                assertEquals(mapOf(href to "\"r\""), remote.list())
                assertEquals(DavFailureKind.NETWORK, assertFailsWith<DavFailure> { remote.put(href, "task", null) }.kind)
                assertEquals(DavFailureKind.NETWORK, assertFailsWith<DavFailure> { remote.delete(href, "\"r\"") }.kind)
                assertEquals(DavFailureKind.NETWORK, assertFailsWith<DavFailure> { remote.get(href) }.kind)
            }
            assertEquals(listOf("PROPFIND","REPORT","REPORT","PUT","DELETE","GET","GET"), s.requests.map { it.method })
        }
    }

    @Test fun serverBusyAndStorageRejectionsKeepTheirMeaningWithoutReplayingWrites() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val remote = client.collection("${s.base}/todo/")
            for ((status, expected) in listOf(429 to DavFailureKind.TEMPORARY_SERVER,
                503 to DavFailureKind.TEMPORARY_SERVER, 507 to DavFailureKind.STORAGE_LIMIT)) {
                s.queue(status, "", "Retry-After" to "5")
                val failure = assertFailsWith<DavFailure> { remote.put("task.ics", "task", null) }
                assertEquals(expected, failure.kind)
            }
            assertEquals(listOf("PUT", "PUT", "PUT"), s.requests.map { it.method })
            assertTrue(s.requests.all { it.headers["if-none-match"]?.single() == "*" })
        } }
    }

    @Test fun conditionalWritesAndMissingPutEtagsNeverAcknowledgeSomeoneElsesEdit() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val c = client.collection("${s.base}/todo/")
            s.queue(201, "", "ETag" to "\"first\"")
            assertEquals("\"first\"",c.put("a.ics", "original", null))
            s.queue(412)
            assertFailsWith<DavPreconditionFailed> { c.put("a.ics","stale","\"first\"") }
            s.queue(204)
            s.queue(200,"concurrent","ETag" to "\"other\"")
            assertFailsWith<DavPreconditionFailed> { c.put("a.ics","mine","\"first\"") }
            s.queue(412)
            assertFailsWith<DavPreconditionFailed> { c.delete("a.ics","\"first\"") }
            assertEquals("*",s.requests.first().headers["if-none-match"]?.single())
            assertEquals(listOf("\"first\"","\"first\"","\"first\""),s.requests.drop(1).filter { it.method != "GET" }.map { it.headers["if-match"]?.single() })
        } }
    }

    @Test fun missingPutTagAcceptsProviderFormattingButNotAnEditToAnOpaqueProperty() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val c = client.collection("${s.base}/todo/")
            val before = listOf("BEGIN:VCALENDAR","VERSION:2.0","BEGIN:VTODO","UID:task",
                "SUMMARY:My plan","X-VENDOR:keep all","END:VTODO","END:VCALENDAR").joinToString("\r\n",postfix = "\r\n")
            val formatted = before.replace("UID:task\r\nSUMMARY:My plan","SUMMARY:My plan\r\nUID:task")
                .replace("X-VENDOR:keep all","X-VENDOR:keep\r\n  all")
            s.queue(201)
            s.queue(200,formatted,"ETag" to "\"accepted\"")
            assertEquals("\"accepted\"",c.put("a.ics",before,null))
            s.queue(204)
            s.queue(200,formatted.replace("X-VENDOR:keep","X-VENDOR:changed"),"ETag" to "\"peer\"")
            assertFailsWith<DavPreconditionFailed> { c.put("a.ics",before,"\"accepted\"") }
            assertEquals(listOf("PUT","GET","PUT","GET"),s.requests.map { it.method })
        } }
    }

    @Test fun snapshotsSurviveExpiredTokensAndExcludeEventsFromMixedCollections() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val c = client.collection("${s.base}/todo/")
            s.queue(207,multi(entry("/todo/","<D:sync-token>t1</D:sync-token>")))
            s.queue(207,multi(entry("/todo/a.ics","<D:getetag>\"A\"</D:getetag>")))
            val first = c.snapshot(null)
            assertEquals(mapOf("${s.base}/todo/a.ics" to "\"A\""),first.entries)
            s.queue(207,multi(entry("/todo/event.ics","<D:getetag>\"E\"</D:getetag>"),token="t2"))
            s.queue(207,multi(entry("/todo/event.ics","<D:getetag>\"E\"</D:getetag><C:calendar-data>BEGIN:VCALENDAR\nEND:VCALENDAR</C:calendar-data>")))
            val next = c.snapshot(first)
            assertEquals(first.entries,next.entries)
            assertEquals("sync:t2",next.token)
            assertTrue(s.requests[2].body.contains("t1"))
            s.queue(403)
            s.queue(207,multi(entry("/todo/","<S:getctag>c3</S:getctag>")))
            s.queue(207,multi())
            val refresh = c.snapshot(next)
            assertTrue(refresh.entries.isEmpty())
            s.queue(207,multi(entry("/todo/","<S:getctag>c3</S:getctag>")))
            assertEquals(refresh,c.snapshot(refresh))
        } }
    }

    @Test fun nextcloudDeletionDeltasProbeKnownAndUnseenHrefsForRecreatedTasks() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val base = s.base + "/todo/"
            val remote = client.collection(base)
            val previous = DavCheckpoint("sync:before",mapOf(base + "known.ics" to "\"old\"",base + "gone.ics" to "\"gone\""))
            fun missing(href: String) = "<D:response><D:href>$href</D:href><D:status>HTTP/1.1 404 Not Found</D:status></D:response>"
            fun member(href: String, etag: String, component: String) = entry(href,
                "<D:getetag>&quot;$etag&quot;</D:getetag><C:calendar-data>BEGIN:VCALENDAR\nBEGIN:$component\nUID:fixture\nEND:$component\nEND:VCALENDAR</C:calendar-data>")
            // Nextcloud collapses all operations since 'before' to a deletion for each href,
            // including one never in this client's inventory. A duplicate href may use another spelling.
            s.queue(207,multi(missing("/todo/known.ics"),missing(base + "known.ics"),missing("/todo/new.ics"),
                missing("/todo/gone.ics"),missing("/todo/event.ics"),token = "after"))
            s.queue(207,multi(member("/todo/known.ics","new-known","VTODO"),member("/todo/new.ics","new-unseen","VTODO"),
                missing("/todo/gone.ics"),member("/todo/event.ics","event","VEVENT")))
            val current = remote.snapshot(previous)
            assertEquals("sync:after",current.token)
            assertEquals(mapOf(base + "known.ics" to "\"new-known\"",base + "new.ics" to "\"new-unseen\""),current.entries)
            assertEquals(listOf("REPORT","REPORT"),s.requests.map { it.method })
            val probe = s.requests.last().body
            assertContains(probe,"calendar-multiget")
            for (file in listOf("known","new","gone","event")) assertEquals(1,probe.split("<d:href>/todo/$file.ics</d:href>").size - 1)
        } }
    }

    @Test fun omittedTombstonesAreCheckedIndividuallyForATaskEventOrGenuineDeletion() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val base = s.base + "/todo/"
            val previous = DavCheckpoint("sync:old",mapOf(base + "gone.ics" to "\"old\"",base + "event.ics" to "\"was-a-task\""))
            fun missing(name: String) = "<D:response><D:href>/todo/$name.ics</D:href><D:status>HTTP/1.1 404 Not Found</D:status></D:response>"
            s.queue(207,multi(missing("gone"),missing("new"),missing("event"),token = "after"))
            s.queue(207,multi())
            s.queue(404)
            s.queue(200,"BEGIN:VCALENDAR\r\nBEGIN:VTODO\r\nUID:restored\r\nEND:VTODO\r\nEND:VCALENDAR\r\n","ETag" to "\"new\"")
            s.queue(200,"BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:event\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n","ETag" to "\"other\"")
            assertEquals(DavCheckpoint("sync:after",mapOf(base + "new.ics" to "\"new\"")),client.collection(base).snapshot(previous))
            assertEquals(listOf("/todo/gone.ics","/todo/new.ics","/todo/event.ics"),s.requests.filter { it.method == "GET" }.map { it.path })
        } }
    }

    @Test fun aFailedDeletionProbeOrAnIncompleteOrdinaryMultigetCannotCommitTheNewToken() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val old = DavCheckpoint("sync:old",mapOf(s.base + "/todo/task.ics" to "\"prior\""))
            val missing = "<D:response><D:href>/todo/task.ics</D:href><D:status>HTTP/1.1 410 Gone</D:status></D:response>"
            s.queue(207,multi(missing,token = "new"))
            s.queue(207,multi()) // The server said nothing about the requested member.
            s.queue(503)
            assertEquals(DavFailureKind.TEMPORARY_SERVER,assertFailsWith<DavFailure> { client.collection(s.base + "/todo/").snapshot(old) }.kind)
            s.queue(207,multi(entry("/todo/task.ics","<D:getetag>&quot;changed&quot;</D:getetag>"),token = "new"))
            s.queue(207,multi()) // No tombstone: reject an incomplete ordinary multiget.
            assertEquals(DavFailureKind.PROTOCOL,assertFailsWith<DavFailure> { client.collection(s.base + "/todo/").snapshot(old) }.kind)
            assertEquals(listOf("REPORT","REPORT","GET","REPORT","REPORT"),s.requests.map { it.method })
        } }
    }

    @Test fun manyOmittedDeletesUseOneFreshTaskInventory() = runBlocking {
        Server().use { s -> s.open().use { client ->
            val base = s.base + "/todo/"
            val old = DavCheckpoint("sync:before",mapOf(base + "gone.ics" to "\"old\""))
            val tombstones = (1..6).map { "<D:response><D:href>/todo/$it.ics</D:href><D:status>HTTP/1.1 404 Not Found</D:status></D:response>" }
            s.queue(207,multi(*tombstones.toTypedArray(),token = "after"))
            s.queue(207,multi())
            s.queue(207,multi(entry("/todo/5.ics","<D:getetag>&quot;restored&quot;</D:getetag>")))
            assertEquals(DavCheckpoint("sync:after",mapOf(base + "5.ics" to "\"restored\"")),client.collection(base).snapshot(old))
            assertEquals(listOf("REPORT","REPORT","REPORT"),s.requests.map { it.method })
            assertContains(s.requests.last().body,"calendar-query")
        } }
    }

    @Test fun rejectsAnUntrustedCertificateAndReportsBadCredentialsWithoutExposingServerText() = runBlocking {
        Server().use { s ->
            AndroidDavClient("${s.base}/dav/", "demo", "example").use {
                assertEquals(DavFailureKind.CERTIFICATE, assertFailsWith<DavFailure> { it.discover() }.kind)
            }
            assertTrue(s.requests.isEmpty())
            s.queue(401, "Internal account details from the server")
            s.open("${s.base}/dav/").use {
                val failure = assertFailsWith<DavFailure> { it.discover() }
                assertEquals(DavFailureKind.AUTHENTICATION, failure.kind)
                assertFalse(failure.message.orEmpty().contains("account details"))
            }
        }
    }

    @Test fun failsClosedOnUntrustedRedirectsEscapingResourceNamesAndIncompleteSnapshots() = runBlocking {
        Server().use { s -> s.open().use { client ->
            s.queue(301,"","Location" to "https://other.invalid/principal")
            assertEquals(DavFailureKind.INVALID_ADDRESS,assertFailsWith<DavFailure> { client.discover() }.kind)
            val c = client.collection("${s.base}/todo/")
            assertFailsWith<DavFailure> { c.delete("../other/a.ics","\"e\"") }
            assertFailsWith<DavFailure> { c.put("/todo/a%2Fb.ics","",null) }
            assertEquals(1,s.requests.size)
            s.queue(207,multi(entry("/todo/","<D:sync-token>1</D:sync-token>")))
            s.queue(207,"<error/>")
            assertEquals(DavFailureKind.PROTOCOL,assertFailsWith<DavFailure> { c.snapshot(null) }.kind)
            s.queue(207,multi("<D:response><D:href>/todo/</D:href><D:status>HTTP/1.1 507 Insufficient Storage</D:status></D:response>",token="not-complete"))
            assertFailsWith<DavFailure> { c.snapshot(DavCheckpoint("sync:t1",emptyMap())) }
            assertFailsWith<DavFailure> { readDavMultiStatus("<!DOCTYPE DAV><DAV/>") }
            assertFailsWith<DavFailure> { readDavMultiStatus(multi("<unexpected>not an inventory</unexpected>")) }
            assertFailsWith<DavFailure> { AndroidDavClient("http://localhost", "demo", "example") }
            Unit
        } }
    }
}
