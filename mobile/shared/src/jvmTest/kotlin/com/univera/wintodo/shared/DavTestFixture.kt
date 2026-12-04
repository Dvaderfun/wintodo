package com.univera.wintodo.shared

import java.nio.file.Files
import kotlinx.coroutines.runBlocking

abstract class DavTestFixture {
    protected val folder = "https://test.invalid/alice/tasks/"
    protected fun <T> db(test: suspend (TaskRepository, String) -> T): T {
        val file = Files.createTempFile("wintodo-dav-", ".sqlite")
        try { return runBlocking { test(TaskRepository(file.toString()), file.toString()) } }
        finally { Files.deleteIfExists(file) }
    }
    protected class Peer : DavCollectionRemote {
        val rows = linkedMapOf<String,DavObject>()
        var serial = 0
        var afterPut: suspend () -> Unit = {}
        var lastSnapshot: DavCheckpoint? = null
        var beforeGet: suspend () -> Unit = {}
        fun edit(href: String, body: String): String {
            val tag = "\"v${++serial}\""
            rows[href] = DavObject(href,tag,body); return tag
        }
        override suspend fun list() = rows.mapValues { it.value.etag }
        override suspend fun snapshot(previous: DavCheckpoint?): DavCheckpoint {
            lastSnapshot = previous
            return DavCheckpoint("s$serial",list())
        }
        override suspend fun get(href:String): DavObject? {
            beforeGet(); return rows[href]
        }
        override suspend fun put(href:String,body:String,ifMatch:String?):String {
            if (rows[href]?.etag != ifMatch) throw DavPreconditionFailed()
            return edit(href,body).also { afterPut() }
        }
        override suspend fun delete(href:String,ifMatch:String) {
            if (rows[href]?.etag != ifMatch) throw DavPreconditionFailed()
            rows.remove(href); serial++
        }
    }
    protected fun wire(uid:String,title:String,parent:String? = null, extra:String? = null) =
        listOfNotNull("BEGIN:VCALENDAR","VERSION:2.0","PRODID:-//Windows fixture//EN","X-HEADER:preserve",
            "BEGIN:VTODO","UID:$uid","SUMMARY:$title","SEQUENCE:3",
            parent?.let { "RELATED-TO;RELTYPE=PARENT:$it" }, extra, "END:VTODO","END:VCALENDAR")
            .joinToString("\r\n",postfix="\r\n")
}
