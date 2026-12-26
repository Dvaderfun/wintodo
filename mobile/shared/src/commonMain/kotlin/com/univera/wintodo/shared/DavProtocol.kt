@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
package com.univera.wintodo.shared

import kotlin.native.HiddenFromObjC

@HiddenFromObjC enum class DavFailureKind {
    INVALID_ADDRESS, AUTHENTICATION, ACCESS_DENIED, NOT_FOUND, CERTIFICATE, NETWORK, TEMPORARY_SERVER, STORAGE_LIMIT, PROTOCOL,
}
@HiddenFromObjC class DavFailure(val kind: DavFailureKind) : Exception(kind.name)
@HiddenFromObjC data class DiscoveredDavCalendar(val url: String, val name: String, val changeHint: String? = null)
@HiddenFromObjC data class DavDiscovery(val calendars: List<DiscoveredDavCalendar>, val home: String?)

/** The host supplies HTTPS, origin-constrained URL resolution and a namespace-aware XML reader. */
@HiddenFromObjC interface DavWire {
    val endpoint: String
    fun resolve(base: String, href: String): String
    fun collectionUrl(url: String): String
    fun member(collection: String, href: String): String
    fun parse(xml: String): DavMultiStatus
    suspend fun request(method: String, url: String, headers: Map<String, String>, body: String? = null,
                        discovery: Boolean = false): DavReply
}
@HiddenFromObjC data class DavReply(val status: Int, val url: String, val etag: String?, val body: String, val nextPage: String? = null)
@HiddenFromObjC data class DavMultiStatus(val items: List<DavEntry>, val token: String?, val hasMore: Boolean = false)
@HiddenFromObjC data class DavEntry(
    val href: String, val status: Int?, val etag: String?, val name: String?,
    val principal: String?, val home: String?, val calendar: Boolean, val components: Set<String>?,
    val token: String?, val ctag: String?, val data: String?, val description: String? = null,
)

private const val namespaces = """xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:s="http://calendarserver.org/ns/""""
private const val discoverProps = "<d:current-user-principal/><c:calendar-home-set/><d:resourcetype/><d:displayname/><c:supported-calendar-component-set/>"
private val pagedDepth1 = mapOf("Depth" to "1", "Wintodo-DAV-Paging" to "1")
private fun propfind(props: String) = "<d:propfind $namespaces><d:prop>$props</d:prop></d:propfind>"
private fun xmlText(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
private fun protocolError(): Nothing = throw DavFailure(DavFailureKind.PROTOCOL)
private fun strong(tag: String?): String {
    if (tag == null || tag.length !in 2..512 || tag.first() != '"' || tag.last() != '"' ||
        tag.substring(1, tag.lastIndex).any { it.code !in 0x21..0x7e || it == '"' }) protocolError()
    return tag
}
private fun DavReply.expect(vararg allowed: Int): DavReply {
    if (status !in allowed) throw DavFailure(when (status) {
        401 -> DavFailureKind.AUTHENTICATION
        403 -> DavFailureKind.ACCESS_DENIED
        404 -> DavFailureKind.NOT_FOUND
        429, 503 -> DavFailureKind.TEMPORARY_SERVER
        507 -> DavFailureKind.STORAGE_LIMIT
        else -> DavFailureKind.PROTOCOL
    })
    return this
}

@HiddenFromObjC class DavProtocol(private val wire: DavWire, managedOwner: String? = null) {
    private val managedHome = managedOwner?.let { cloudDavHome(wire.endpoint,it) ?: protocolError() }

    /** The hosted service advertises both identities at /dav/. Check them before reading any lists.
     * Its endpoints are canonical; never follow a redirect with an account-scoped request. */
    suspend fun verifyManagedHome(): String {
        val home = managedHome ?: protocolError()
        val reply = wire.request("PROPFIND",wire.endpoint,mapOf("Depth" to "0"),
            propfind("<d:current-user-principal/><c:calendar-home-set/>"))
        val entry = single(reply)
        if (wire.resolve(reply.url,entry.href) != wire.endpoint ||
            entry.principal?.let { wire.resolve(reply.url,it) } != home ||
            entry.home?.let { wire.resolve(reply.url,it) } != home) protocolError()
        return home
    }

    private fun calendarAddress(base: String, href: String): String {
        val calendar = wire.collectionUrl(wire.resolve(base,href))
        if (managedHome != null) wire.member(managedHome,calendar.trimEnd('/'))
        return calendar
    }

    /** Metadata for newly published and changed Cloud calendars, never task bodies or a deletion
     * signal. verifyManagedHome authenticates the home at the start of this foreground session. */
    suspend fun managedCollections(): List<DiscoveredDavCalendar> =
        listHome(managedHome ?: protocolError(), followRedirects = false, includeHints = true).calendars

    suspend fun discover(): List<DiscoveredDavCalendar> = discoverHome().calendars

    suspend fun discoverHome(): DavDiscovery {
        if (managedHome != null) return listHome(verifyManagedHome(), followRedirects = false)
        val depth0 = mapOf("Depth" to "0")
        val root = wire.resolve(wire.endpoint, "/")
        val firstUrl = if (wire.endpoint == root) wire.resolve(root, "/.well-known/caldav") else wire.endpoint
        var first = wire.request("PROPFIND", firstUrl, depth0, propfind(discoverProps), discovery = true)
        if (firstUrl != wire.endpoint && first.status in setOf(404, 405))
            first = wire.request("PROPFIND", wire.endpoint, depth0, propfind(discoverProps), discovery = true)
        val start = single(first)
        // Accept a task collection URL directly as well as a server or principal URL.
        if (start.calendar) return DavDiscovery(listOfNotNull(calendar(first.url, start)), null)
        val home = start.home?.let { wire.resolve(first.url, it) } ?: run {
            val principal = wire.resolve(first.url, start.principal ?: protocolError())
            val found = wire.request("PROPFIND", principal, depth0, propfind("<c:calendar-home-set/>"), discovery = true)
            wire.resolve(found.url, single(found).home ?: protocolError())
        }
        return listHome(wire.collectionUrl(home), followRedirects = true)
    }

    private fun calendar(base: String, e: DavEntry): DiscoveredDavCalendar? {
        if (!e.calendar || (e.components != null && "VTODO" !in e.components)) return null
        val url = calendarAddress(base,e.href)
        return DiscoveredDavCalendar(url, e.name?.trim()?.takeIf { it.isNotEmpty() } ?: url.trimEnd('/').substringAfterLast('/'))
    }

    private suspend fun listHome(home: String, followRedirects: Boolean, includeHints: Boolean = false): DavDiscovery {
        val body = propfind("<d:resourcetype/><d:displayname/><c:supported-calendar-component-set/>" +
            if (includeHints) "<d:sync-token/><s:getctag/>" else "")
        val response = wire.request("PROPFIND", home, pagedDepth1, body, discovery = followRedirects)
        val base = wire.collectionUrl(response.url)
        val calendars = linkedMapOf<String, DiscoveredDavCalendar>()
        val pagedMembers = mutableSetOf<String>()
        readListing("PROPFIND", body, response) { items, paged ->
            var hasMember = false
            for (item in items) {
                if (item.status != null && item.status !in 200..299) {
                    if (paged || includeHints) protocolError()
                    continue
                }
                // A paged PROPFIND repeats the directory itself, not its members.
                if (paged || includeHints) {
                    val href = wire.collectionUrl(wire.resolve(response.url, item.href))
                    if (href == base) continue
                    if (includeHints) calendarAddress(home,item.href)
                    if (!pagedMembers.add(href)) protocolError()
                    hasMember = true
                }
                val found = calendar(response.url, item) ?: continue
                if (found.url !in calendars) calendars[found.url] = if (includeHints)
                    found.copy(changeHint = item.token?.takeIf(String::isNotEmpty)?.let { "sync:$it" }
                        ?: item.ctag?.takeIf(String::isNotEmpty)?.let { "ctag:$it" }) else found
            }
            if (paged && !hasMember) protocolError()
        }
        return DavDiscovery(calendars.values.toList(), base)
    }

    private suspend fun readListing(method: String, body: String, first: DavReply,
                                    accept: (List<DavEntry>, Boolean) -> Unit): String? {
        val paged = first.nextPage != null
        val cursors = mutableSetOf<String>()
        var response = first
        while (true) {
            val next = response.nextPage
            if (next != null && (next.length !in 1..1024 || next.any {
                    it !in 'A'..'Z' && it !in 'a'..'z' && it !in '0'..'9' && it != '-' && it != '_'
                } || !cursors.add(next))) protocolError()
            val page = wire.parse(response.expect(207).body)
            // The body marker prevents a missing proxy-stripped header from looking like the last page.
            if (page.hasMore != (next != null)) protocolError()
            if (paged && (page.items.isEmpty() || next != null && page.token != null)) protocolError()
            accept(page.items, paged)
            if (next == null) return page.token
            // A cursor binds the exact read. Only discovery of the first page may redirect.
            response = wire.request(method, first.url, pagedDepth1 + ("Wintodo-DAV-Cursor" to next), body)
            if (response.url != first.url) protocolError()
            // Concurrent changes or an expired cursor invalidate the whole candidate snapshot.
            if (response.status == 409) throw DavFailure(DavFailureKind.TEMPORARY_SERVER)
        }
    }

    /** The request address and proof are reserved in SQLite before the first network write. */
    suspend fun createCalendar(publication: DavPublication) {
        val url = calendarAddress(wire.endpoint,publication.href)
        val body = "<c:mkcalendar $namespaces><d:set><d:prop><d:displayname>" +
            xmlText(publication.name) + "</d:displayname><c:calendar-description>" +
            publication.marker + "</c:calendar-description><c:supported-calendar-component-set>" +
            "<c:comp name=\"VTODO\"/></c:supported-calendar-component-set></d:prop></d:set></c:mkcalendar>"
        // PROPFIND first also handles providers that return different status codes for an
        // existing calendar. A retry may observe the collection but must never adopt a stranger's.
        val probe = wire.request("PROPFIND", url, mapOf("Depth" to "0"),
            propfind("<d:resourcetype/><c:supported-calendar-component-set/><c:calendar-description/>"))
        if (probe.status == 207) {
            val e = single(probe)
            if (wire.collectionUrl(wire.resolve(url, e.href)) != url || !e.calendar ||
                (e.components != null && "VTODO" !in e.components) || e.description != publication.marker)
                throw DavPublicationCollision()
            return
        }
        probe.expect(404)
        wire.request("MKCALENDAR", url, mapOf("If-None-Match" to "*"), body).expect(201)
    }

    private fun unpaged(response: DavReply): DavMultiStatus {
        val page = wire.parse(response.expect(207).body)
        if (page.hasMore || response.nextPage != null) protocolError()
        return page
    }

    private fun single(response: DavReply): DavEntry {
        val e = unpaged(response).items.singleOrNull() ?: protocolError()
        if (e.status != null && e.status !in 200..299) protocolError()
        return e
    }

    fun collection(url: String): DavCollectionRemote = object : DavCollectionRemote {
        private val base = calendarAddress(wire.endpoint,url)
        private val depth1 = mapOf("Depth" to "1")
        private suspend fun report(xml: String, paging: Boolean = false) =
            wire.request("REPORT", base, if (paging) pagedDepth1 else depth1, xml)

        override suspend fun list(): Map<String, String> = snapshot(null).entries
        override suspend fun snapshot(previous: DavCheckpoint?): DavCheckpoint {
            val old = previous?.token
            if (previous != null && old != null && old.startsWith("sync:")) {
                val body = "<d:sync-collection $namespaces><d:sync-token>${xmlText(old.removePrefix("sync:"))}</d:sync-token>" +
                    "<d:sync-level>1</d:sync-level><d:prop><d:getetag/></d:prop></d:sync-collection>"
                val response = report(body, paging = true)
                if (response.status == 207) {
                    val entries = previous.entries.toMutableMap()
                    val changed = mutableSetOf<String>()
                    val reportedDeleted = mutableSetOf<String>()
                    val pagedMembers = mutableSetOf<String>()
                    fun recordMember(href: String, etag: String?, data: String) {
                        when {
                            data.lineSequence().any { it.equals("BEGIN:VTODO", ignoreCase = true) } -> entries[href] = strong(etag)
                            data.lineSequence().any { it.equals("BEGIN:VCALENDAR", ignoreCase = true) } -> entries.remove(href)
                            else -> protocolError()
                        }
                    }
                    val token = readListing("REPORT", body, response) { items, paged ->
                        var hasMember = false
                        for (e in items) {
                            if (wire.resolve(base, e.href).trimEnd('/') == base.trimEnd('/')) {
                                // RFC 6578 can report 507 on the collection itself for a truncated delta.
                                if (e.status != null && e.status !in 200..299) protocolError()
                                continue
                            }
                            val href = wire.member(base, e.href)
                            if (paged && !pagedMembers.add(href)) protocolError()
                            hasMember = true
                            // Nextcloud can report a deletion even when this href was recreated
                            // before the end of the delta. Ask multiget about its *current* state.
                            // This includes hrefs the client has never seen or previously removed.
                            if (e.status == 404 || e.status == 410) {
                                changed += href
                                reportedDeleted += href
                            } else {
                                if (e.status != null && e.status !in 200..299) protocolError()
                                if (entries[href] != strong(e.etag)) changed += href
                            }
                        }
                        if (paged && !hasMember) protocolError()
                    } ?: protocolError()
                    // sync-collection includes VEVENT too. Ask about only changed members rather
                    // than interpreting events as tasks. Older servers can fall back to calendar-query.
                    if (changed.size > 64) return full("sync:$token")
                    for (batch in changed.chunked(32)) {
                        val urls = batch.joinToString("") { "<d:href>/${xmlText(it.substringAfter("://").substringAfter('/'))}</d:href>" }
                        val multiget = report("<c:calendar-multiget $namespaces><d:prop><d:getetag/>" +
                            "<c:calendar-data><c:comp name=\"VCALENDAR\"><c:comp name=\"VTODO\"><c:prop name=\"UID\"/>" +
                            "</c:comp></c:comp></c:calendar-data></d:prop>$urls</c:calendar-multiget>")
                        // A UID projection can be larger than a metadata page after XML escaping.
                        if (multiget.status in setOf(400, 403, 405, 501, 507)) return full("sync:$token")
                        val pending = batch.toMutableSet()
                        for (e in unpaged(multiget).items) {
                            val href = wire.member(base, e.href)
                            if (!pending.remove(href)) protocolError()
                            when {
                                e.status == 404 || e.status == 410 -> entries.remove(href)
                                e.status != null && e.status !in 200..299 -> protocolError()
                                e.data == null -> return full("sync:$token")
                                else -> recordMember(href,e.etag,e.data)
                            }
                        }
                        if (pending.any { it !in reportedDeleted }) protocolError()
                        // Nextcloud's multiget can omit a missing member entirely. An omitted
                        // tombstone needs a current observation before we can advance the cursor.
                        // For larger sets one filtered collection query is cheaper than repeated GETs.
                        if (pending.size > 4) return full("sync:$token")
                        for (href in pending) {
                            val current = get(href)
                            if (current == null) entries.remove(href) else recordMember(href,current.etag,current.body)
                        }
                    }
                    return DavCheckpoint("sync:$token", entries)
                }
                // Expired token or unsupported report. Never treat an error as an empty calendar.
                if (response.status !in setOf(403, 405, 409, 501)) response.expect(207)
            }
            // Capture the watermark before the full query. A concurrent write is replayed, never skipped.
            val meta = single(wire.request("PROPFIND", base, mapOf("Depth" to "0"), propfind("<d:sync-token/><s:getctag/>")))
            if (wire.collectionUrl(wire.resolve(base, meta.href)) != base) protocolError()
            val cursor = meta.token?.let { "sync:$it" } ?: meta.ctag?.let { "ctag:$it" }
            if (previous != null && cursor != null && cursor.startsWith("ctag:") && cursor == old) return previous
            return full(cursor)
        }

        private suspend fun full(cursor: String?): DavCheckpoint {
            val body = "<c:calendar-query $namespaces><d:prop><d:getetag/></d:prop><c:filter>" +
                "<c:comp-filter name=\"VCALENDAR\"><c:comp-filter name=\"VTODO\"/></c:comp-filter></c:filter></c:calendar-query>"
            val entries = mutableMapOf<String, String>()
            readListing("REPORT", body, report(body, paging = true)) { items, _ ->
                for (e in items) {
                    if (e.status != null && e.status !in 200..299) protocolError()
                    if (entries.put(wire.member(base, e.href), strong(e.etag)) != null) protocolError()
                }
            }
            return DavCheckpoint(cursor, entries)
        }

        override suspend fun get(href: String): DavObject? {
            val member = wire.member(base, href)
            val reply = wire.request("GET", member, emptyMap())
            if (reply.status == 404 || reply.status == 410) return null
            reply.expect(200)
            return DavObject(member, strong(reply.etag), reply.body)
        }

        override suspend fun put(href: String, body: String, ifMatch: String?): String {
            val member = wire.member(base, href)
            val condition = if (ifMatch == null) "If-None-Match" to "*" else "If-Match" to strong(ifMatch)
            val response = wire.request("PUT", member, mapOf(condition), body)
            if (response.status in setOf(404, 409, 412)) throw DavPreconditionFailed()
            response.expect(200, 201, 204)
            response.etag?.let { return strong(it) }
            // If a server omitted its ETag, never bind the next local write to a different client's revision.
            val read = get(member) ?: throw DavPreconditionFailed()
            if (!sameDavPayload(body,read.body)) throw DavPreconditionFailed()
            return read.etag
        }

        override suspend fun delete(href: String, ifMatch: String) {
            val reply = wire.request("DELETE", wire.member(base, href), mapOf("If-Match" to strong(ifMatch)))
            if (reply.status in setOf(409, 412)) throw DavPreconditionFailed()
            reply.expect(200, 204, 404, 410)
        }
    }
}
