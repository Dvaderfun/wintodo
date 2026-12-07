package com.univera.wintodo

import com.univera.wintodo.shared.*
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Credentials
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Own the transport on IO: closing a pooled TLS socket can send a final network packet.
 * The caller's list/credential workflow keeps its dispatcher, including UI progress updates. */
internal suspend fun <T> withDavClient(open: () -> AndroidDavClient, block: suspend (AndroidDavClient) -> T): T {
    val caller = currentCoroutineContext()[ContinuationInterceptor] ?: EmptyCoroutineContext
    return withContext(Dispatchers.IO) {
        open().use { client -> withContext(caller) { block(client) } }
    }
}

internal class AndroidDavClient(endpoint: String, username: String, password: String, http: OkHttpClient = OkHttpClient(),
    managed: Boolean = false) : AutoCloseable {
    private val wire = AndroidDavWire(endpoint, username, password, http, managed)
    private val protocol = DavProtocol(wire,if (managed) username else null)
    suspend fun verifyManagedHome() = withContext(Dispatchers.IO) { protocol.verifyManagedHome() }
    suspend fun managedCollections() = withContext(Dispatchers.IO) { protocol.managedCollections() }
    suspend fun discover() = withContext(Dispatchers.IO) { protocol.discover() }
    suspend fun discoverHome() = withContext(Dispatchers.IO) { protocol.discoverHome() }
    suspend fun createCalendar(publication: DavPublication) = withContext(Dispatchers.IO) { protocol.createCalendar(publication) }
    fun collection(calendarUrl: String) = protocol.collection(calendarUrl)
    override fun close() = wire.close()
}

private const val maxBody = 4L * 1024 * 1024
private const val maxCustomSessionDownload = 64L * 1024 * 1024
private fun invalid(): Nothing = throw DavFailure(DavFailureKind.INVALID_ADDRESS)
private fun malformed(): Nothing = throw DavFailure(DavFailureKind.PROTOCOL)

private class AndroidDavWire(address: String, username: String, password: String, source: OkHttpClient, managed: Boolean) : DavWire {
    // Keep the existing download budget for user-configured servers. Managed
    // Cloud listings are paged and keep only the per-response byte limit.
    private val customDownloaded = if (managed) null else AtomicLong()
    private val origin = checked(address.trim().toHttpUrlOrNull() ?: invalid())
    override val endpoint = origin.toString()
    private val authorization = if (username.isBlank() || ':' in username || password.isEmpty() ||
        username.any { it.isISOControl() }) throw DavFailure(DavFailureKind.AUTHENTICATION)
        else Credentials.basic(username, password, Charsets.UTF_8)
    private val http = source.newBuilder().dispatcher(Dispatcher()).connectionPool(ConnectionPool())
        .authenticator(Authenticator.NONE).proxyAuthenticator(Authenticator.NONE).cache(null)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).callTimeout(40, TimeUnit.SECONDS).build()

    private fun checked(url: HttpUrl): HttpUrl {
        if (url.scheme != "https" || url.encodedUsername.isNotEmpty() || url.encodedPassword.isNotEmpty() ||
            url.encodedQuery != null || url.encodedFragment != null) invalid()
        return url
    }
    private fun sameOrigin(url: HttpUrl): HttpUrl {
        checked(url)
        if (url.host != origin.host || url.port != origin.port) invalid()
        return url
    }

    override fun resolve(base: String, href: String): String {
        if (href.isBlank() || '\\' in href || href.any { it.isISOControl() }) invalid()
        val parent = sameOrigin(base.toHttpUrlOrNull() ?: invalid())
        return sameOrigin(parent.resolve(href) ?: invalid()).toString()
    }
    override fun collectionUrl(url: String): String {
        val collection = sameOrigin(url.toHttpUrlOrNull() ?: invalid())
        return if (collection.encodedPath.endsWith('/')) collection.toString() else collection.newBuilder().addPathSegment("").build().toString()
    }
    override fun member(collection: String, href: String): String {
        val parent = collectionUrl(collection)
        val child = resolve(parent, href)
        if (!child.startsWith(parent)) invalid()
        val leaf = child.removePrefix(parent)
        if (leaf.isEmpty() || '/' in leaf || leaf.contains("%2f", true) || leaf.contains("%5c", true)) invalid()
        return child
    }
    override fun parse(xml: String) = readDavMultiStatus(xml)

    override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?, discovery: Boolean): DavReply {
        var current = resolve(endpoint, url)
        val visited = mutableSetOf<String>()
        val contentType = if (method == "PUT") "text/calendar; charset=utf-8" else "application/xml; charset=utf-8"
        val payload = body?.toRequestBody(contentType.toMediaType())
        if (payload != null && payload.contentLength() > maxBody) malformed()
        while (visited.size < 5 && visited.add(current)) {
            val builder = Request.Builder().url(current).header("Authorization", authorization)
                .header("Accept", if (method == "GET") "text/calendar" else "*/*").method(method, payload)
            headers.forEach { (k, v) -> builder.header(k, v) }
            val response = execute(builder.build(), current)
            if (discovery && response.first.status in setOf(301, 302, 307, 308)) {
                current = resolve(current, response.second ?: malformed())
            } else return response.first
        }
        malformed()
    }

    private suspend fun execute(request: Request, url: String): Pair<DavReply, String?> {
        try {
            return exchange(request, url)
        } catch (first: IOException) {
            // A DAV server can close a pooled TLS connection between sync rounds. Only
            // replay reads; the sync engine reconciles ambiguous PUT/DELETE outcomes.
            val dropped = first is EOFException || (first is SocketException &&
                first !is ConnectException && first !is NoRouteToHostException)
            if (dropped && request.method in setOf("GET", "PROPFIND", "REPORT")) {
                http.connectionPool.evictAll()
                try { return exchange(request, url) }
                catch (second: IOException) { throw transportError(second) }
            }
            throw transportError(first)
        }
    }

    private fun transportError(error: IOException) = DavFailure(
        if (error is SSLException) DavFailureKind.CERTIFICATE else DavFailureKind.NETWORK)

    private suspend fun exchange(request: Request, url: String): Pair<DavReply, String?> = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                try {
                    val result = response.use {
                        // Don't expose or retain server error pages. Successful XML/calendar bodies are bounded
                        // after transparent HTTP decompression, including when there was no Content-Length.
                        val data = if (response.isSuccessful) {
                            val source = response.body.source()
                            val limit = customDownloaded?.let { minOf(maxBody, maxCustomSessionDownload - it.get()) } ?: maxBody
                            if (limit < 0 || response.body.contentLength() > limit || source.request(limit + 1)) malformed()
                            val bytes = source.readByteArray()
                            if (customDownloaded != null && customDownloaded.addAndGet(bytes.size.toLong()) > maxCustomSessionDownload)
                                malformed()
                            bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
                        } else ""
                        val cursors = if (response.code == 207 && request.header("Wintodo-DAV-Paging") == "1")
                            response.headers("Wintodo-DAV-Next") else emptyList()
                        if (cursors.size > 1) malformed()
                        DavReply(response.code, url, response.header("ETag"), data, cursors.singleOrNull()) to response.header("Location")
                    }
                    // HTTP/1.0 closes after each response unless keep-alive was negotiated.
                    // Radicale's built-in server omits Connection entirely. Don't reuse that
                    // closed TLS socket for the next request, especially a conditional write.
                    if (response.protocol == Protocol.HTTP_1_0 &&
                        !response.header("Connection").equals("keep-alive", ignoreCase = true)) {
                        http.connectionPool.evictAll()
                    }
                    continuation.resume(result)
                } catch (e: java.nio.charset.CharacterCodingException) {
                    continuation.resumeWithException(DavFailure(DavFailureKind.PROTOCOL))
                } catch (e: IOException) { continuation.resumeWithException(e) }
                catch (e: DavFailure) { continuation.resumeWithException(e) }
            }
        })
    }
    fun close() {
        http.dispatcher.cancelAll()
        http.connectionPool.evictAll()
        http.dispatcher.executorService.shutdown()
    }
}
