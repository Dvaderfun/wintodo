package com.univera.wintodo

import com.univera.wintodo.shared.*
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

private const val response = "d:multistatus/d:response"
private const val propstat = "$response/d:propstat"
private const val prop = "$propstat/d:prop/"
private const val moreMarker = "u:more"
private fun invalidXml(): Nothing = throw DavFailure(DavFailureKind.PROTOCOL)

// Every field stays associated with the propstat that reported its status. An empty, wrong-
// namespace or incomplete document must never become an authoritative empty task collection.
internal fun readDavMultiStatus(xml: String): DavMultiStatus {
    if ("<!DOCTYPE" in xml) invalidXml()
    val items = mutableListOf<DavEntry>()
    var token: String? = null
    var tokenSeen = false
    var hasMore = false
    var multistatus = false
    var nodes = 0
    fun status(text: String): Int = text.trim().split(' ', limit = 3).getOrNull(1)?.toIntOrNull()
        ?.takeIf { it in 100..599 } ?: invalidXml()
    val reader = object : DefaultHandler() {
        val path = mutableListOf<String>()
        var href: String? = null
        var code: Int? = null
        var ok: MutableMap<String, String> = mutableMapOf()
        var props: MutableMap<String, String> = mutableMapOf()
        var propCode: Int? = null
        var buffer = StringBuilder()
        override fun resolveEntity(publicId: String?, systemId: String?): InputSource = invalidXml()
        override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
            if (++nodes > 150_000 || path.size > 32) invalidXml()
            val prefix = when (uri) {
                "DAV:" -> "d"
                "urn:ietf:params:xml:ns:caldav" -> "c"
                "http://calendarserver.org/ns/" -> "s"
                "urn:univera:wintodo:caldav" -> "u"
                else -> "?"
            }
            val key = "$prefix:$localName"
            if (path.lastOrNull() == moreMarker) invalidXml()
            if (key == moreMarker) {
                if (path.size != 1 || path[0] != "d:multistatus" || hasMore || attributes.length != 0) invalidXml()
                hasMore = true
            }
            if (path.size == 1 && path[0] == "d:multistatus" &&
                key !in setOf("d:response", "d:sync-token", "d:responsedescription", moreMarker)) invalidXml()
            path += key
            when (path.joinToString("/")) {
                "d:multistatus" -> multistatus = true
                response -> { href = null; code = null; ok = mutableMapOf() }
                propstat -> { props = mutableMapOf(); propCode = null }
                prop + "d:resourcetype/c:calendar" -> props["calendar"] = "yes"
                prop + "c:supported-calendar-component-set" -> props["components"] = ""
                prop + "c:supported-calendar-component-set/c:comp" -> {
                    val component = attributes.getValue("name")?.uppercase() ?: invalidXml()
                    props["components"] = props["components"].orEmpty() + " " + component
                }
            }
            buffer.setLength(0)
        }
        override fun characters(ch: CharArray, start: Int, length: Int) {
            if ((path.size == 1 || path.lastOrNull() == moreMarker) &&
                (start until start + length).any { !ch[it].isWhitespace() }) invalidXml()
            buffer.append(ch, start, length)
        }
        override fun endElement(uri: String, localName: String, qName: String) {
            val name = path.joinToString("/")
            when (name) {
                "d:multistatus/d:sync-token" -> {
                    if (tokenSeen) invalidXml()
                    tokenSeen = true
                    token = buffer.toString().trim().ifEmpty { null }
                }
                "$response/d:href" -> {
                    if (href != null) invalidXml()
                    href = buffer.toString().trim().ifEmpty { invalidXml() }
                }
                "$response/d:status" -> code = status(buffer.toString())
                "$propstat/d:status" -> propCode = status(buffer.toString())
                prop + "d:current-user-principal/d:href" -> props["principal"] = buffer.toString().trim()
                prop + "c:calendar-home-set/d:href" -> props["home"] = buffer.toString().trim()
                prop + "d:getetag" -> props["etag"] = buffer.toString().trim()
                prop + "d:displayname" -> props["name"] = buffer.toString().trim()
                prop + "c:calendar-description" -> props["description"] = buffer.toString().trim()
                prop + "d:sync-token" -> props["token"] = buffer.toString().trim()
                prop + "s:getctag" -> props["ctag"] = buffer.toString().trim()
                prop + "c:calendar-data" -> props["data"] = buffer.toString()
                propstat -> {
                    val current = propCode ?: invalidXml()
                    if (current in 200..299) ok.putAll(props)
                    // A partial server listing (RFC 507 etc.) isn't a snapshot.
                    if (current >= 500) invalidXml()
                }
                response -> items += DavEntry(href ?: invalidXml(), code, ok["etag"], ok["name"],
                    ok["principal"], ok["home"], ok["calendar"] != null,
                    ok["components"]?.trim()?.split(' ')?.filter(String::isNotEmpty)?.toSet(),
                    ok["token"]?.ifEmpty { null }, ok["ctag"]?.ifEmpty { null }, ok["data"], ok["description"])
            }
            path.removeAt(path.lastIndex)
            buffer.setLength(0)
        }
    }
    try {
        val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true; isValidating = false }.newSAXParser().xmlReader
        parser.contentHandler = reader
        parser.errorHandler = reader
        parser.entityResolver = reader
        // Use the already strictly decoded UTF-8 characters, never a system identifier or URL.
        parser.parse(InputSource(StringReader(xml)))
    } catch (_: SAXException) { invalidXml() }
    catch (_: javax.xml.parsers.ParserConfigurationException) { invalidXml() }
    if (!multistatus) invalidXml()
    return DavMultiStatus(items, token, hasMore)
}
