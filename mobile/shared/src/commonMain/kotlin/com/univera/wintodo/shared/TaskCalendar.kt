package com.univera.wintodo.shared

import kotlinx.datetime.LocalDate
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A deliberately bounded file exchange for standalone, one-level task lists. */
class CalendarImportException internal constructor(message: String) : Exception(message)

internal fun supported(ok: Boolean, reason: String) {
    if (!ok) throw CalendarImportException(reason)
}

private const val crlf = "\r\n"
private fun textValue(value: String): String = buildString {
    var i = 0
    while (i < value.length) {
        val c = value[i++]
        if (c != '\\' || i == value.length) append(c) else when (val e = value[i++]) {
            'n','N' -> append('\n')
            '\\',';',',' -> append(e)
            else -> { append('\\'); append(e) }
        }
    }
}

private fun escaped(v: String) = v.replace("\\","\\\\").replace("\r\n","\n").replace('\r','\n')
    .replace("\n","\\n").replace(",","\\,").replace(";","\\;")

// As in the desktop iCalendar writer, encode only a marked SUMMARY or DESCRIPTION.
// The current visible text is authoritative, including after a third-party edit.
private const val controlParameter = "X-WINTODO-CONTROLS"
private const val controlEscape = '\u241b'
private fun forbiddenText(c: Char) = c < ' ' && c !in "\r\n\t" || c == '\u007f' || c == '\ufffe' || c == '\uffff'
private fun controlField(key: String) = key == "SUMMARY" || key == "DESCRIPTION"
private fun encodeControls(text: String) = buildString {
    for (c in text) when {
        forbiddenText(c) -> { append(controlEscape); append(c.code.toString(16).uppercase().padStart(4,'0')) }
        c == controlEscape -> { append(c); append(c) }
        else -> append(c)
    }
}
private fun CalendarLine.decodedText(): String {
    val text = textValue(value)
    if (!controlField(name) || controlEscape !in text || parameter(controlParameter) != "1") return text
    return buildString {
        var i = 0
        while (i < text.length) {
            val c = text[i++]
            if (c == controlEscape && text.getOrNull(i) == controlEscape) { append(c); i++; continue }
            if (c == controlEscape && i + 4 <= text.length) {
                val hex = text.substring(i,i+4)
                val code = hex.takeIf { h -> h.all { it in "0123456789abcdefABCDEF" } }?.toInt(16)?.toChar()
                if (code != null && forbiddenText(code)) { append(code); i += 4; continue }
            }
            append(c)
        }
    }
}

// RFC 5545 folds octets, not UTF-16 units. Never split a Unicode scalar.
private fun fold(line: String) = buildString {
    var octets = 0
    var index = 0
    while (index < line.length) {
        val c = line[index]
        val pair = c.isHighSurrogate() && index + 1 < line.length && line[index + 1].isLowSurrogate()
        val width = if (pair) 4 else if (c.code < 128) 1 else if (c.code < 2048) 2 else 3
        if (octets + width > 75) { append(crlf); append(' '); octets = 1 }
        append(c); index++
        if (pair) append(line[index++])
        octets += width
    }
}

internal data class CalendarLine(val head: String, val value: String, val raw: String, val alarm: Properties? = null) {
    val name: String get() = head.substringBefore(';').uppercase()
    fun parameter(key: String): String? {
        val matches = Regex("(?:^|;)" + key + "=(?:\"([^\"]*)\"|([^;]*))(?=;|$)", RegexOption.IGNORE_CASE).findAll(head)
            .filter { m -> head.take(m.range.first).count { it == '"' } % 2 == 0 }.take(2).toList()
        supported(matches.size <= 1, "Repeated $key parameter")
        return matches.firstOrNull()?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
    }
    val isParentLink: Boolean get() = name == "RELATED-TO" && parameter("RELTYPE").let { it == null || it.equals("PARENT",true) }
}

internal class Properties(val lines: List<CalendarLine>) {
    val alarmBlock get() = lines.firstOrNull { it.alarm != null }
    fun line(key: String): CalendarLine? {
        val hits = lines.filter { if (key == "PARENT") it.isParentLink else it.name == key }
        supported(hits.size <= 1, "Repeated $key property")
        return hits.firstOrNull()
    }
    fun get(key: String) = line(key)?.value
    fun text(key: String) = line(key)?.decodedText()
    fun raw() = lines.joinToString("") { it.raw }
}

private fun lines(input: String, limit: Int = Int.MAX_VALUE): List<CalendarLine> {
    if (input.isEmpty()) return emptyList()
    val result = mutableListOf<CalendarLine>()
    val raw = StringBuilder()
    val unfolded = StringBuilder()
    fun flush() {
        if (unfolded.isEmpty()) return
        var quoted = false
        var split = -1
        for (i in unfolded.indices) when (unfolded[i]) {
            '"' -> quoted = !quoted
            ':' -> if (!quoted) { split = i; break }
        }
        supported(split > 0, "Malformed calendar property")
        supported(result.size < limit, "Too many calendar properties")
        result.add(CalendarLine(unfolded.substring(0,split), unfolded.substring(split+1), raw.toString()))
        raw.clear(); unfolded.clear()
    }
    val source = input.removePrefix("\uFEFF")
    var start = 0
    while (start < source.length) {
        val lf = source.indexOf('\n', start)
        val end = if (lf < 0) source.length else lf
        val hasCR = lf > start && source[end-1] == '\r'
        val line = source.substring(start, if (hasCR) end-1 else end)
        val ending = if (hasCR) crlf else if (lf >= 0) "\n" else ""
        supported('\r' !in line && '\u0000' !in line && line.isNotEmpty(), "Malformed calendar line")
        if (line.first() == ' ' || line.first() == '\t') {
            supported(raw.isNotEmpty(), "Unexpected folded line")
            unfolded.append(line,1,line.length)
        } else { flush(); unfolded.append(line) }
        raw.append(line).append(ending)
        start = end + 1
    }
    flush()
    return result
}

internal data class CalendarTask(val properties: Properties, val uid: String, val title: String, val notes: String, val priority: Int,
    val due: String?, val pin: String?, val parent: String?, val completed: Instant?, val created: Instant?, val modified: Instant?,
    val sequence: Long, val order: Long?, val repeatRule: String?, val reminderAt: Instant?, val reminderUid: String?)
internal data class TaskCalendar(val header: Properties, val tasks: List<CalendarTask>)

private fun date(v: String) = runCatching { LocalDate.parse(v) }.getOrNull()?.takeIf { it.year in 1..9999 && it.toString() == v }?.toString()
    ?: throw CalendarImportException("Invalid all-day date")
private fun instant(v: String): Instant {
    supported(v.matches(Regex("[0-9]{8}T[0-9]{6}Z")) && !v.startsWith("0000"), "Only UTC date-times are supported")
    return runCatching { Instant.parse(v.substring(0,4)+"-"+v.substring(4,6)+"-"+v.substring(6,11)+":"+v.substring(11,13)+":"+v.substring(13)) }
        .getOrNull()?.takeIf { stamp(it) == v } ?: throw CalendarImportException("Invalid time")
}

internal fun stamp(time: Instant): String = time.toString().substringBefore('.').removeSuffix("Z").replace("-","").replace(":","") + "Z"

// Keep the entire alarm in its original position, but scope UID, DESCRIPTION and all
// other nested properties to the alarm rather than accidentally treating them as task fields.
private fun taskProperties(body: List<CalendarLine>): Properties {
    val boundaries = body.indices.filter { body[it].name == "BEGIN" || body[it].name == "END" }
    if (boundaries.isEmpty()) return Properties(body)
    supported(boundaries.size == 2, "Only one reminder per task is supported")
    val (start, end) = boundaries
    supported(body[start].head.equals("BEGIN",true) && body[start].value.equals("VALARM",true) &&
        body[end].head.equals("END",true) && body[end].value.equals("VALARM",true), "Unsupported nested calendar component")
    val alarm = Properties(body.subList(start+1,end))
    val marker = body[start].copy(raw = body.subList(start,end+1).joinToString("") { it.raw }, alarm = alarm)
    return Properties(body.take(start) + marker + body.drop(end+1))
}

internal fun savedTaskProperties(raw: String?) = taskProperties(savedProperties(raw).lines)

internal fun renderAlarm(template: Properties?, uid: String, trigger: Instant, title: String): String {
    val contents = CalendarWriter(template ?: Properties(emptyList())).apply {
        set("UID",uid,text=true)
        if (template == null) {
            set("ACTION","DISPLAY")
            set("DESCRIPTION",title,text=true)
        }
        set("TRIGGER",stamp(trigger),"TRIGGER;VALUE=DATE-TIME")
    }.render()
    return "BEGIN:VALARM" + crlf + contents + "END:VALARM" + crlf
}

private fun model(original: Properties, now: Instant): CalendarTask {
    var p = original
    supported(p.lines.none { it.name in setOf("RDATE","EXDATE","EXRULE","RECURRENCE-ID","DURATION","DTSTART","ATTACH") },
        "Start dates, recurrence exceptions, durations and attachments are not supported")
    val rule = p.line("RRULE")?.let {
        supported(it.parameter("VALUE").let { type -> type == null || type.equals("RECUR",true) } &&
            it.parameter("TZID") == null && MobileRepeatRule.parse(it.value) != null, "Unsupported repeat rule")
        it.value
    }
    // Validate singletons that the writer may update, even if the current view does not display them.
    p.line("DTSTAMP"); p.line("PERCENT-COMPLETE")
    val uid = p.text("UID")
    val title = p.text("SUMMARY")
    supported(!uid.isNullOrBlank() && '\n' !in uid && !title.isNullOrBlank(), "Each task needs a UID and title")
    var reminderAt: Instant? = null
    var reminderUid: String? = null
    val marker = p.alarmBlock
    marker?.alarm?.let { alarm ->
        supported(alarm.get("ACTION").equals("DISPLAY",true), "Only display reminders are supported")
        supported(alarm.lines.all { it.name in setOf("UID","ACTION","TRIGGER","DESCRIPTION") ||
            (it.name.startsWith("X-") && it.name !in setOf("X-APPLE-PROXIMITY","X-APPLE-STRUCTURED-LOCATION")) },
            "Unsupported reminder property")
        alarm.line("DESCRIPTION")
        val trigger = alarm.line("TRIGGER")
        supported(trigger != null && trigger.parameter("VALUE").equals("DATE-TIME",true) &&
            trigger.parameter("RELATED") == null && trigger.parameter("TZID") == null, "Only absolute UTC reminders are supported")
        val at = instant(trigger!!.value)
        reminderAt = at
        val importedId = alarm.text("UID")
        supported(importedId == null || (importedId.isNotBlank() && '\n' !in importedId), "Invalid reminder UID")
        val id = importedId ?: Uuid.random().toString()
        reminderUid = id
        if (importedId == null) {
            // RFC 5545 files can omit the RFC 9074 UID. Assign it once on import.
            val withUid = Properties(alarm.lines + CalendarLine("UID",id,"UID:$id" + crlf))
            p = Properties(p.lines.map { if (it === marker) it.copy(alarm = withUid,
                raw = "BEGIN:VALARM" + crlf + withUid.raw() + "END:VALARM" + crlf) else it })
        }
    }
    val parent = p.text("PARENT")
    supported(parent == null || (rule == null && reminderAt == null), "Reminders and repeats on checklist steps are not supported")
    val priority = p.get("PRIORITY")?.let { it.toIntOrNull()?.takeIf { n -> n in 0..9 } ?: throw CalendarImportException("Invalid priority") } ?: 0
    val sequence = p.get("SEQUENCE")?.let { it.toLongOrNull()?.takeIf { n -> n in 0..Int.MAX_VALUE } ?: throw CalendarImportException("Invalid revision") } ?: 0
    val due = p.line("DUE")?.let {
        supported(it.parameter("VALUE").equals("DATE",true) && it.parameter("TZID") == null && it.value.matches(Regex("[0-9]{8}")),
            "Only all-day deadlines are supported")
        date(it.value.substring(0,4)+"-"+it.value.substring(4,6)+"-"+it.value.substring(6))
    }
    val status = p.get("STATUS")?.uppercase()
    supported(status == null || status in setOf("NEEDS-ACTION","COMPLETED"), "This completion state is not supported")
    val completion = p.get("COMPLETED")?.let(::instant)
    val order = p.get("X-APPLE-SORT-ORDER")?.let { it.toLongOrNull()?.takeIf { n -> n in -(1L shl 60)..(1L shl 60) }
        ?: throw CalendarImportException("Invalid task order") }
    return CalendarTask(p, uid!!, title!!, p.text("DESCRIPTION").orEmpty(), priority, due, p.get("X-WINTODO-MYDAY")?.let(::date),
        parent, completion ?: now.takeIf { status == "COMPLETED" },
        p.get("CREATED")?.let(::instant), p.get("LAST-MODIFIED")?.let(::instant), sequence, order,rule,reminderAt,reminderUid)
}

private fun calendarLines(input: String, limit: Int = Int.MAX_VALUE): List<CalendarLine> {
    supported(input.length <= 4 * 1024 * 1024 && input.encodeToByteArray().size <= 4 * 1024 * 1024, "Choose a calendar smaller than 4 MiB")
    return lines(input,limit)
}

internal fun readCalendar(input: String, now: Instant, separateResource: Boolean = false): TaskCalendar =
    readCalendar(calendarLines(input),now,separateResource)

private fun readCalendar(content: List<CalendarLine>, now: Instant, separateResource: Boolean): TaskCalendar {
    fun CalendarLine.boundary(k: String, value: String) = name == k && this.value.equals(value,true)
    supported(content.firstOrNull()?.boundary("BEGIN","VCALENDAR") == true && content.lastOrNull()?.boundary("END","VCALENDAR") == true,
        "Choose an iCalendar task list")
    val header = mutableListOf<CalendarLine>()
    val tasks = mutableListOf<CalendarTask>()
    var body: MutableList<CalendarLine>? = null
    for (line in content.drop(1).dropLast(1)) {
        if (line.boundary("BEGIN","VTODO") && body == null) body = mutableListOf()
        else if (line.boundary("END","VTODO") && body != null) { tasks.add(model(taskProperties(body),now)); body = null }
        else if (body != null) body.add(line)
        else {
            supported(line.name != "BEGIN" && line.name != "END", "Events and time-zone components are not supported")
            header.add(line)
        }
    }
    val properties = Properties(header)
    supported(body == null && properties.get("VERSION") == "2.0" && properties.get("METHOD") == null, "Choose a standalone iCalendar 2.0 list")
    properties.line("PRODID"); properties.line("X-WR-CALNAME"); properties.line("X-WINTODO-LIST-ICON")
    val byId = tasks.associateBy { it.uid }
    supported(byId.size == tasks.size, "Duplicate task UID in file")
    val alarmIds = tasks.mapNotNull { it.reminderUid }
    supported(alarmIds.toSet().size == alarmIds.size && alarmIds.none(byId::containsKey), "Duplicate reminder UID in file")
    if (separateResource) {
        supported(tasks.size == 1 && tasks.single().parent != tasks.single().uid, "Expected one VTODO per CalDAV resource")
    } else supported(tasks.all { t -> t.parent == null || byId[t.parent]?.let { it.parent == null && it.uid != t.uid } == true },
        "Only one-level checklists with a parent in this file are supported")
    return TaskCalendar(properties,tasks)
}

/** A CalDAV provider can refold or reorder distinct properties after accepting a PUT.
 * Compare all unfolded content, including unknown fields and their parameters, before
 * using a GET as proof of that particular write. Repeated properties keep their order. */
internal fun sameDavPayload(expected: String?, actual: String?): Boolean {
    if (expected == actual) return true // also covers an acknowledged DELETE
    if (expected == null || actual == null || expected.startsWith('\uFEFF') != actual.startsWith('\uFEFF')) return false
    fun signature(input: String): Map<Pair<Int,String>,List<Pair<String,String>>> {
        val content = calendarLines(input,limit = 4096)
        // This restricts the shape to one calendar, one task and at most one nested alarm.
        // Compare the original lines: modeling could assign a UID to an alarm that omitted it.
        readCalendar(content,Instant.fromEpochSeconds(0),separateResource = true)
        var depth = 0
        val properties = mutableMapOf<Pair<Int,String>,MutableList<Pair<String,String>>>()
        for (line in content) {
            val name = line.name
            if (name == "BEGIN") depth++
            properties.getOrPut(depth to name) { mutableListOf() }.add(line.head to line.value)
            if (name == "END") depth--
        }
        return properties
    }
    return try { signature(expected) == signature(actual) } catch (_: CalendarImportException) { false }
}

internal fun savedProperties(raw: String?) = Properties(raw?.takeIf { it.isNotEmpty() }?.let {
    lines(if (it.endsWith('\n')) it else it + crlf)
}.orEmpty())

/** Replace only owned fields. Unmodified properties keep all parameters, folding and ordering. */
internal class CalendarWriter(private val template: Properties) {
    private val edits = linkedMapOf<String, String?>()
    private var alarm = template.alarmBlock?.raw
    fun replaceAlarm(block: String?) { alarm = block }
    fun set(key: String, value: String?, defaultHead: String = key, text: Boolean = false) {
        val old = template.line(key)
        val controls = text && controlField(key)
        if ((if (text) old?.decodedText() else old?.value) == value &&
            !(controls && old?.value?.any(::forbiddenText) == true)) return
        edits[key] = value?.let { v ->
            var head = old?.head ?: defaultHead
            val marked = controls && old?.parameter(controlParameter) == "1"
            val needsEncoding = controls && v.any(::forbiddenText)
            if (needsEncoding && !marked) head += ";$controlParameter=1"
            val wire = if (marked || needsEncoding) encodeControls(v) else v
            fold(head + ":" + if (text) escaped(wire) else wire) + crlf
        }
    }
    fun render(): String {
        val out = mutableListOf<String>()
        val remaining = edits.toMutableMap()
        // VTODO properties precede its component children (RFC 5545 §3.6.2).
        for (line in template.lines) {
            if (line.alarm != null) continue
            val k = if (line.isParentLink) "PARENT" else line.name
            if (remaining.containsKey(k)) remaining.remove(k)?.let(out::add) else out.add(line.raw)
        }
        out.addAll(remaining.values.filterNotNull())
        alarm?.let(out::add)
        return out.joinToString("")
    }
}
