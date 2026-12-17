package com.univera.wintodo.shared

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.*
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant

class TaskCalendarTest {
    private val root = Path.of(System.getProperty("wintodo.contract.root"))
    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private fun database(test: suspend (TaskRepository) -> Unit) {
        val path = Files.createTempFile("wintodo-exchange-", ".sqlite")
        val clock = object : Clock { override fun now() = this@TaskCalendarTest.now }
        try { runBlocking { test(TaskRepository(path.toString(), clock) { TimeZone.UTC }) } } finally { Files.deleteIfExists(path) }
    }
    @Test fun importedDesktopControlsSurviveEditsWithoutRawXmlControlsOrStaleText() {
        val source = Files.readString(root.resolve("tests/fixtures/ical/imported-note-controls.ics"))
        val task = readCalendar(source,now).tasks.single()
        assertEquals("Start\u0002end, literal ␛0002",task.notes)
        val note = "Replaced\u000b\u0000\ufffe\u007f, literal ␛0002\t\n"
        val writer = CalendarWriter(task.properties)
        writer.set("DESCRIPTION", note, text=true)
        val wire = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VTODO\r\n" + writer.render() + "END:VTODO\r\nEND:VCALENDAR\r\n"
        assertFalse(wire.any { it in "\u0002\u000b\u0000\ufffe\u007f" })
        assertEquals(note,readCalendar(wire,now).tasks.single().notes)
        assertEquals("ReplacedZ, literal ␛0002\t\n",readCalendar(wire.replace("␛000B␛0000␛FFFE␛007F","Z"),now).tasks.single().notes)
        assertTrue(readCalendar(source.replace(";X-WINTODO-CONTROLS=1",""),now).tasks.single().notes.startsWith("Start␛0002end"))
    }
    @Test fun sharedDesktopCaseSurvivesRealImportEditExportAndASecondDatabase() = database { repo ->
        val spec = Json.parseToJsonElement(Files.readString(root.resolve("contracts/cases/rename-with-step.json"))).jsonObject
        fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
        val rename = spec.getValue("rename").jsonObject
        val expected = spec.getValue("expected").jsonObject
        val vendor = expected.getValue("parentProperty").jsonObject
        val source = Files.readString(root.resolve("tests/fixtures").resolve(spec.str("fixture")))
        val imported = repo.importCalendar(source, "Imported")
        val parent = imported.task(rename.str("uid"))!!
        val child = expected.str("stepUid")
        assertEquals(expected.str("allDayDue"),parent.dueDate)
        assertEquals(child,imported.steps(parent.id).single().id)
        repo.saveDetails(parent.id,rename.str("summary"),parent.notes,parent.dueDate,DayChange.KEEP)
        val export = repo.exportCalendar(parent.listId)
        val wire = readCalendar(export,now).tasks
        val propertyLine = vendor.str("name") + ":" + vendor.str("value")
        val original = source.split('\n').single { it.removeSuffix("\r") == propertyLine }
        assertContains(export, "\n$original\n", message = "Keep the unknown line, including its original terminator")
        assertEquals(vendor.str("value"),wire.single { it.uid == parent.id }.properties.get(vendor.str("name")))
        assertEquals(parent.id,wire.single { it.uid == child }.parent)
        assertEquals(readCalendar(source,now).tasks.single { it.uid == child }.properties.raw(),
            wire.single { it.uid == child }.properties.raw(), "Renaming a parent must not rewrite its untouched step")
        database { other ->
            val next = other.importCalendar(export,"From mobile")
            assertEquals(rename.str("summary"),next.task(parent.id)!!.title)
            assertEquals(expected.str("allDayDue"),next.task(parent.id)!!.dueDate)
            assertEquals(child,next.steps(parent.id).single().id)
        }
        assertFailsWith<CalendarImportException> { repo.importCalendar(export,"Duplicate") }
        assertEquals(imported.collections.size,repo.load().collections.size)
    }

    @Test fun foldingEscapingVendorParametersAndParentFirstHandlingSurviveAMove() = database { repo ->
        val vendor = "X-ORIGINAL;X-LABEL=\"a:b;c\":ab\r\n c"
        val raw = listOf("BEGIN:VCALENDAR","VERSION:2.0","PRODID:-//Fixture//EN","X-UNKNOWN:keep","BEGIN:VTODO",
            "UID:child","SUMMARY:Train","RELATED-TO;RELTYPE=PARENT:parent","END:VTODO","BEGIN:VTODO","UID:parent",
            "SUMMARY;LANGUAGE=fr:Café","PRIORITY:3",vendor,"END:VTODO","END:VCALENDAR").joinToString("\r\n")
        database { unix ->
            val unixId = unix.importCalendar(raw.replace("\r\n","\n"),"Trip").task("parent")!!.listId
            unix.saveDetails("parent","Edited","",null,DayChange.KEEP)
            assertContains(unix.exportCalendar(unixId),"\n" + vendor.replace("\r\n","\n") + "\n")
        }
        val list = repo.importCalendar(raw,"Trip").task("parent")!!.listId
        val long = "Hiver 🥾; ".repeat(15).trim()
        repo.saveDetails("parent",long,"A, B; C\\D\nline two",null,DayChange.KEEP)
        val dest = repo.createList("New home").collections.last().id
        repo.moveTasks(listOf("parent"),dest)
        val output = repo.exportCalendar(dest)
        assertContains(output,vendor)
        assertContains(output,"SUMMARY;LANGUAGE=fr:")
        assertTrue(output.split("\r\n").all { it.encodeToByteArray().size <= 75 })
        val task = readCalendar(output,now).tasks.single { it.uid == "parent" }
        assertEquals(long,task.title)
        assertEquals("A, B; C\\D\nline two",task.notes)
        assertEquals(3,task.priority)
        assertTrue(readCalendar(repo.exportCalendar(list),now).tasks.isEmpty())
        repo.setCompleted("parent",true)
        assertEquals("100",readCalendar(repo.exportCalendar(dest),now).tasks.first { it.uid=="parent" }.properties.get("PERCENT-COMPLETE"))
        repo.deleteTasks(listOf("parent"))
        assertTrue(readCalendar(repo.exportCalendar(dest),now).tasks.isEmpty())
    }

    @Test fun desktopPaletteSurvivesImportAndCanBeResetWithoutTouchingUnknownProperties() = database { repo ->
        fun file(colorLine: String) = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\n$colorLine\r\nX-VENDOR:keep\r\nEND:VCALENDAR\r\n"
        val palette = mapOf("Blue" to ListTone.BLUE, "Red" to ListTone.CORAL, "Orange" to ListTone.ORANGE,
            "Yellow" to ListTone.YELLOW, "Green" to ListTone.GREEN, "Teal" to ListTone.TEAL, "Lime" to ListTone.LIME,
            "Purple" to ListTone.PLUM, "Pink" to ListTone.PINK, "Olive" to ListTone.OLIVE,
            "Graphite" to ListTone.GRAPHITE, "Navy" to ListTone.NAVY, "Other" to ListTone.DEFAULT)
        for ((name, tone) in palette) {
            val raw = "X-WINTODO-LIST-COLOR;X-SOURCE=Desktop:${name.uppercase()}"
            val list = repo.importCalendar(file(raw), name).collections.single { it.name == name }
            assertEquals(tone, list.tone)
            assertContains(repo.exportCalendar(list.id), raw)
            repo.configureList(list.id, name, "", ListTone.DEFAULT, null, list.sort, false, list.visibility)
            val reset = repo.exportCalendar(list.id)
            if (tone == ListTone.DEFAULT) assertContains(reset, raw)
            else assertFalse("X-WINTODO-LIST-COLOR" in reset)
            assertContains(reset, "X-VENDOR:keep")
        }
    }

    @Test fun unsupportedOrMalformedFilesNeverPartiallyImport() = database { repo ->
        val baseline = repo.load()
        for (filename in listOf("malformed.ics","apple-reminders.ics")) {
            assertFailsWith<CalendarImportException> {
                repo.importCalendar(Files.readString(root.resolve("tests/fixtures/ical/$filename")),"Bad")
            }
        }
        val dangling = "BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VTODO\nUID:c\nSUMMARY:C\nRELATED-TO;RELTYPE=PARENT:missing\nEND:VTODO\nEND:VCALENDAR"
        assertFailsWith<CalendarImportException> { repo.importCalendar(dangling,"Missing family") }
        assertEquals(baseline.collections,repo.load().collections)
        assertEquals(0,repo.load().count(TaskViews.all))
    }

    @Test fun advancingTheMasterReproducesTheWindowsReadableAlarmFixture() = database { repo ->
        val expected = Files.readAllLines(root.resolve("tests/fixtures/ical/mobile-recurring-reminder.ics")).joinToString("\r\n",postfix="\r\n")
        val initial = expected.replace("20261208","20261201").replace("20261207","20261130").replace("SEQUENCE:7","SEQUENCE:6")
        val first = repo.importCalendar(initial,"Home").task("filter-task")!!
        assertEquals("filter-alarm",first.reminderUid)
        assertEquals("2026-12-01",first.dueDate)
        val advanced = repo.setCompleted(first.id,true).task(first.id)!!
        assertEquals("2026-12-08",advanced.dueDate)
        assertEquals("FREQ=WEEKLY",advanced.repeatRule)
        assertEquals(Instant.parse("2026-12-07T09:00:00Z").toEpochMilliseconds(),advanced.reminderAtMillis)
        val export = repo.exportCalendar(first.listId)
        assertEquals(expected,export)
        database { other ->
            val reopened = other.importCalendar(export,"Handoff").task(first.id)!!
            assertEquals(advanced.reminderUid,reopened.reminderUid)
            assertEquals(advanced.reminderAtMillis,reopened.reminderAtMillis)
            assertEquals(advanced.repeatRule,reopened.repeatRule)
        }
        repo.setReminder(first.id,null)
        repo.setRepeat(first.id,null)
        val removed = repo.exportCalendar(first.listId)
        assertFalse("VALARM" in removed || "RRULE" in removed)
        repo.setReminder(first.id,Instant.parse("2026-12-10T09:00:00Z").toEpochMilliseconds())
        val replacement = repo.exportCalendar(first.listId)
        assertFalse("filter-alarm" in replacement || "X-TEST-ALARM" in replacement)
        assertContains(replacement,"DESCRIPTION:Change the water filter")
    }

    @Test fun newTaskExportsAWorkingRepeatAndReminderWithoutAnImportedTemplate() = database { repo ->
        val item = repo.createTask(TaskViews.all,"Check the boiler").activeIn(TaskViews.all).single()
        val at = Instant.parse("2026-12-09T08:30:00Z").toEpochMilliseconds()
        repo.setDueDate(item.id,"2026-12-09")
        repo.setRepeat(item.id,"FREQ=MONTHLY;INTERVAL=2")
        val saved = repo.setReminder(item.id,at).task(item.id)!!
        val export = repo.exportCalendar(item.listId)
        assertContains(export,"TRIGGER;VALUE=DATE-TIME:20261209T083000Z")
        assertContains(export,"END:VALARM\r\nEND:VTODO")
        database { other ->
            val task = other.importCalendar(export,"Heating").task(item.id)!!
            assertEquals(saved.repeatRule,task.repeatRule)
            assertEquals("2026-12-09",task.dueDate)
            assertEquals(saved.reminderUid,task.reminderUid)
            assertEquals(at,task.reminderAtMillis)
        }
    }

    @Test fun uidlessAlarmGetsOneStableIdentityAndRecurrenceCanTravelWithoutADueDate() = database { repo ->
        val raw = listOf("BEGIN:VCALENDAR","VERSION:2.0","BEGIN:VTODO","UID:root","SUMMARY:Review","RRULE:FREQ=MONTHLY",
            "BEGIN:VALARM","ACTION:DISPLAY","TRIGGER;VALUE=DATE-TIME:20261201T090000Z","END:VALARM","END:VTODO","END:VCALENDAR").joinToString("\r\n")
        val task = repo.importCalendar(raw,"My list").task("root")!!
        val alarmId = assertNotNull(task.reminderUid)
        assertNull(task.dueDate)
        val export = repo.exportCalendar(task.listId)
        assertContains(export,"UID:$alarmId\r\n")
        assertFalse("DUE" in export || "DTSTART" in export)
        database { other -> assertEquals(alarmId,other.importCalendar(export,"Next").task("root")!!.reminderUid) }
    }

    @Test fun unsupportedRulesAndAlarmSemanticsRejectTheWholeFile() = database { repo ->
        val alarm = "BEGIN:VALARM\nACTION:DISPLAY\nUID:alarm\nTRIGGER;VALUE=DATE-TIME:20261201T090000Z\nEND:VALARM"
        fun file(body: String) = "BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VTODO\nUID:ok\nSUMMARY:Before\nEND:VTODO\n" +
            "BEGIN:VTODO\nUID:other\nSUMMARY:After\n$body\nEND:VTODO\nEND:VCALENDAR"
        val before = repo.load()
        for (bad in listOf("RRULE:FREQ=DAILY;COUNT=2","RRULE;VALUE=TEXT:FREQ=DAILY","RRULE:FREQ=MONTHLY;BYMONTHDAY=-1","RRULE:FREQ=WEEKLY\nEXDATE;VALUE=DATE:20261202",
            "RRULE:FREQ=DAILY\nDTSTART;VALUE=DATE:20261201",alarm.replace("ACTION:DISPLAY","ACTION:EMAIL"),alarm.replace("VALUE=DATE-TIME:20261201T090000Z","VALUE=DURATION:-PT1H"),
            alarm.replace("VALUE=DATE-TIME:","VALUE=DATE-TIME;RELATED=END:"),alarm.replace("END:VALARM","REPEAT:4\nDURATION:PT5M\nEND:VALARM"),
            alarm.replace("VALUE=DATE-TIME:","VALUE=DATE-TIME;VALUE=DURATION:"),
            alarm.replace("UID:alarm","UID:ok"),"$alarm\n$alarm")) {
            assertFailsWith<CalendarImportException>(bad) { repo.importCalendar(file(bad),"Invalid") }
        }
        assertEquals(before.collections,repo.load().collections)
        assertNull(repo.load().task("ok"))
    }
}
