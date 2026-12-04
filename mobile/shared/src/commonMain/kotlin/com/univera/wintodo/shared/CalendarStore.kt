package com.univera.wintodo.shared

import androidx.sqlite.SQLiteConnection
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal fun SQLiteConnection.importCalendarFile(source: String, fallbackName: String, now: Instant) {
    val calendar = readCalendar(source, now)
    val name = calendar.header.text("X-WR-CALNAME")?.takeIf(String::isNotBlank) ?: fallbackName.trim()
    supported(name.isNotBlank(), "List name is empty")
    val icon = calendar.header.text("X-WINTODO-LIST-ICON").orEmpty()
    supported(icon.length <= 32, "List icon is too long")
    val list = Uuid.random().toString()
    write("""INSERT INTO lists(uid,name,position,emoji,calendar_header,tone)
        SELECT ?,?,COALESCE(MAX(position),0)+1,?,?,? FROM lists""") {
        bindText(1,list); bindText(2,name); bindText(3,icon); bindText(4,calendar.header.raw())
        bindText(5,ListTone.fromCalendar(calendar.header.get("X-WINTODO-LIST-COLOR")).name)
    }
    log("list",list,"create",now)
    // Parents first, irrespective of file order. Normalize missing/duplicate sibling order only.
    val families = calendar.tasks.groupBy { it.parent }
    for ((_,family) in families.entries.sortedBy { it.key != null }) {
        val ordered = family.sortedWith(compareBy({ it.order == null }, { it.order }))
        val keepPositions = ordered.all { it.order != null } && ordered.distinctBy { it.order }.size == ordered.size
        ordered.forEachIndexed { index, task ->
            for (uid in listOfNotNull(task.uid, task.reminderUid)) prepare("SELECT 1 FROM tasks WHERE uid=? OR reminder_uid=?").use {
                it.bindText(1,uid); it.bindText(2,uid)
                supported(!it.step(), "A task or reminder with this UID already exists; nothing was imported")
            }
            write("""INSERT INTO tasks(uid,list_uid,title,notes,priority,due_date,pinned_on,parent_uid,position,completed_at,
                created_utc,modified_utc,sequence,calendar_properties,repeat_rule,reminder_at_ms,reminder_uid)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""") {
                bindText(1,task.uid); bindText(2,list); bindText(3,task.title); bindText(4,task.notes); bindLong(5,task.priority.toLong())
                bindOptional(6,task.due); bindOptional(7,task.pin); bindOptional(8,task.parent)
                bindLong(9,if (keepPositions) task.order!! else index.toLong())
                if (task.completed == null) bindNull(10) else bindLong(10,task.completed.toEpochMilliseconds())
                bindText(11,(task.created ?: now).toString()); bindText(12,(task.modified ?: task.created ?: now).toString())
                bindLong(13,task.sequence); bindText(14,task.properties.raw())
                bindOptional(15,task.repeatRule)
                if (task.reminderAt == null) bindNull(16) else bindLong(16,task.reminderAt.toEpochMilliseconds())
                bindOptional(17,task.reminderUid)
            }
            log("task",task.uid,"create",now)
        }
    }
}

internal fun SQLiteConnection.exportCalendarFile(list: String, now: Instant): String {
    val header = prepare("SELECT name,emoji,calendar_header,tone FROM lists WHERE uid=? AND deleted_batch IS NULL").use {
        it.bindText(1,list); check(it.step())
        val prior = savedProperties(if (it.isNull(2)) null else it.getText(2))
        CalendarWriter(prior).apply {
            set("VERSION","2.0")
            if (prior.get("PRODID") == null) set("PRODID","-//Wintodo//Wintodo 1.0//EN")
            set("X-WR-CALNAME",it.getText(0),text=true)
            set("X-WINTODO-LIST-ICON",it.getText(1).ifEmpty { null },text=true)
            val tone = ListTone.valueOf(it.getText(3))
            if (tone != ListTone.fromCalendar(prior.get("X-WINTODO-LIST-COLOR"))) set("X-WINTODO-LIST-COLOR",tone.calendarName)
        }.render()
    }
    return renderTasks(list, now, header, null)
}

internal fun SQLiteConnection.renderTasks(list: String, now: Instant, header: String, taskUid: String?): String =
    buildString {
        append("BEGIN:VCALENDAR\r\n"); append(header)
        prepare("""SELECT uid,title,notes,priority,due_date,pinned_on,parent_uid,position,completed_at,created_utc,modified_utc,
            sequence,calendar_properties,repeat_rule,reminder_at_ms,reminder_uid
            FROM tasks WHERE list_uid=? AND deleted_batch IS NULL ${if (taskUid == null) "" else "AND uid=?"}
            ORDER BY parent_uid IS NOT NULL,parent_uid,position,rowid""").use { row ->
            row.bindText(1,list); if (taskUid != null) row.bindText(2,taskUid)
            while (row.step()) {
                fun optional(i: Int) = if (row.isNull(i)) null else row.getText(i)
                val prior = savedTaskProperties(optional(12))
                if (!row.isNull(12) && row.getLong(11) == (prior.get("SEQUENCE")?.toLong() ?: 0L)) {
                    // An untouched imported task (including a child of a renamed task) stays verbatim.
                    append("BEGIN:VTODO\r\n"); append(prior.raw()); append("END:VTODO\r\n")
                    continue
                }
                val writer = CalendarWriter(prior)
                with(writer) {
                    set("UID",row.getText(0),text=true); set("SUMMARY",row.getText(1),text=true)
                    val notes = row.getText(2)
                    set("DESCRIPTION",notes.takeIf { it.isNotEmpty() || prior.get("DESCRIPTION") != null },text=true)
                    if (row.getLong(3) != 0L || prior.get("PRIORITY") != null) set("PRIORITY",row.getLong(3).toString())
                    set("DUE",optional(4)?.replace("-",""),"DUE;VALUE=DATE")
                    set("RRULE",optional(13))
                    val alarm = prior.alarmBlock?.alarm
                    val alarmId = optional(15)
                    if (alarmId == null) {
                        if (alarm != null) replaceAlarm(null)
                    } else {
                        val at = Instant.fromEpochMilliseconds(row.getLong(14))
                        val sameAlarm = alarm?.takeIf { it.text("UID") == alarmId }
                        if (sameAlarm == null || sameAlarm.get("TRIGGER") != stamp(at)) {
                            replaceAlarm(renderAlarm(sameAlarm,alarmId,at,row.getText(1)))
                        }
                    }
                    set("X-WINTODO-MYDAY",optional(5))
                    set("PARENT",optional(6),"RELATED-TO;RELTYPE=PARENT",text=true)
                    set("X-APPLE-SORT-ORDER",row.getLong(7).toString())
                    val completed = !row.isNull(8)
                    // Older Windows clients preserve the presence of imported fields on upload.
                    // Give a newly authored DAV resource an explicit initial completion state.
                    val newDavTask = taskUid != null && row.isNull(12)
                    if (newDavTask || completed || prior.get("STATUS") != null || prior.get("COMPLETED") != null) set("STATUS",if (completed) "COMPLETED" else "NEEDS-ACTION")
                    set("COMPLETED",if (completed) stamp(Instant.fromEpochMilliseconds(row.getLong(8))) else null)
                    if (newDavTask || completed || prior.get("STATUS").equals("COMPLETED",true) || prior.get("COMPLETED") != null) set("PERCENT-COMPLETE",if (completed) "100" else "0")
                    set("DTSTAMP",stamp(now))
                    set("CREATED",stamp(Instant.parse(row.getText(9))))
                    set("LAST-MODIFIED",stamp(Instant.parse(row.getText(10))))
                    set("SEQUENCE",row.getLong(11).toString())
                }
                append("BEGIN:VTODO\r\n"); append(writer.render()); append("END:VTODO\r\n")
            }
        }
        append("END:VCALENDAR\r\n")
    }
