package com.univera.wintodo.shared

import kotlin.test.*

class DavPayloadTest {
    private val header = listOf("BEGIN:VCALENDAR","VERSION:2.0","PRODID:-//test//EN","X-HEADER:outside")
    private val fields = listOf("UID:task","SUMMARY:Week plan","SEQUENCE:2","DTSTAMP:20261130T110000Z",
        "X-OPAQUE;X-PARAM=\"tag:1\":one two","X-REPEATED:first","X-REPEATED:second","X-SCOPE:keep")
    private val alarm = listOf("UID:reminder","DESCRIPTION:Wake up","ACTION:DISPLAY","TRIGGER;VALUE=DATE-TIME:20261201T080000Z",
        "X-ALARM:preserve")

    private fun calendar(top: List<String> = header, task: List<String> = fields, reminder: List<String> = alarm, eol: String = "\r\n") =
        (top + "BEGIN:VTODO" + task + "BEGIN:VALARM" + reminder + listOf("END:VALARM","END:VTODO","END:VCALENDAR"))
            .joinToString(eol,postfix = eol)

    @Test fun reorderingAndFoldingOnlyWithinTheirOriginalComponentAreEquivalent() {
        val original = calendar()
        val formatted = calendar(listOf(header.first(),header.last(),header[2],header[1]),fields.sorted(),alarm.reversed(),eol = "\n")
            .replace("one two","one\n  two").replace("DESCRIPTION:Wake up","DESCRIPTION:Wa\n\tke up")
        assertNotEquals(original,formatted)
        assertTrue(sameDavPayload(original,formatted))
        assertTrue(sameDavPayload(formatted,original))
        assertTrue(sameDavPayload(null,null))
        assertFalse(sameDavPayload(null,original))
    }

    @Test fun identityParametersOpaquePropertiesMultiplicityAndComponentBoundariesAreNotFormatting() {
        val original = calendar()
        for (changed in listOf(
            original.replace("UID:task","UID:other"),
            original.replace("tag:1","tag:2"), original.replace("X-PARAM","x-param"),
            original.replace("one two","one  two"), original.replace("X-ALARM:preserve","X-ALARM:edit"),
            original.replace("X-REPEATED:first\r\n",""), original.replace("X-REPEATED:first","X-REPEATED:first\r\nX-REPEATED:first"),
            calendar(task = fields.map { if (it == "X-REPEATED:first") "X-REPEATED:second" else if (it == "X-REPEATED:second") "X-REPEATED:first" else it }),
            calendar(header + "X-SCOPE:keep",fields - "X-SCOPE:keep"),
            calendar(task = fields - "X-SCOPE:keep",reminder = alarm + "X-SCOPE:keep"),
            original.replace("END:VALARM","end:VALARM"),
            original.replace("DESCRIPTION:Wake up","DESCRIPTION:Wake\\nup")
        )) assertFalse(sameDavPayload(original,changed),changed)
    }

    @Test fun unsupportedResourcesAndExcessivePropertyCountsDoNotQualifyForNormalization() {
        for (source in listOf(calendar(task = fields + "ATTACH:https://test.invalid/file"),
            calendar(task = fields + "SUMMARY:duplicate"), calendar(task = fields + List(4100) { "X-EXTRA:$it" }))) {
            assertFalse(sameDavPayload(source,source.replace("\r\n","\n")))
        }
    }
}
