package com.univera.wintodo.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class TaskBoardTest {
    @Test
    fun suggestionsFollowDesktopPrecedenceAndLocalCreationDayWithoutLeakingSteps() {
        val base = TaskItem("base","studio","Trip","",0,null,null,null,null, created = "2026-11-25T23:30:00Z")
        val rows = listOf(base.copy(id="future",dueDate="2026-12-03"), base.copy(id="past",dueDate="2026-11-28"),
            base.copy(id="today",dueDate="2026-11-29",dismissedOn="2026-11-29"), base.copy(id="carry",pinnedOn="2026-11-28"),
            base.copy(id="recent"), base.copy(id="older",created="2026-11-25T20:00:00Z"),
            base.copy(id="already",dueDate="2026-11-29"),base.copy(id="pinned",pinnedOn="2026-11-29"),
            base.copy(id="done",completedAt=1),base.copy(id="child",parentId="future"))
        val board = TaskBoard(emptyList(), rows,"2026-11-29",Appearance.SYSTEM,true,zone=kotlinx.datetime.TimeZone.of("Europe/Kyiv"))
        assertEquals(SuggestionPeriod.entries,board.suggestions().map { it.period })
        assertEquals(listOf("past","future","today","carry","recent","older"),board.suggestions().flatMap { it.items }.map { it.id })
    }

    @Test
    fun plannedGroupsRespectTheFirstDayOfTheWeekAndKeepTomorrowAcrossItsBoundary() {
        // Saturday ends a Sunday-start week, but a Tuesday-start week continues through Monday.
        val saturday = "2026-11-28"
        val base = TaskItem("a", "work", "Call", "", 0, saturday, null, null, null)
        val fixtures = listOf("2026-12-03", "2026-11-30", "2026-11-29", saturday, "2026-11-27")
        val board = TaskBoard(emptyList(), fixtures.map { base.copy(id = it, dueDate = it) } +
            base.copy(id = "done", completedAt = 1) + base.copy(id = "undated", dueDate = null), saturday, Appearance.SYSTEM, true)
        val sundayStart = board.plannedSections(firstWeekdayIso = 7)
        assertEquals(listOf(PlannedPeriod.OVERDUE, PlannedPeriod.TODAY, PlannedPeriod.TOMORROW, PlannedPeriod.LATER),
            sundayStart.map { it.period })
        assertEquals(listOf("2026-11-30", "2026-12-03"), sundayStart.last().items.map { it.dueDate })
        val tuesdayStart = board.plannedSections(firstWeekdayIso = 2)
        assertEquals(listOf("2026-11-30"), tuesdayStart.single { it.period == PlannedPeriod.WEEK }.items.map { it.id })
        assertEquals(5, tuesdayStart.sumOf { it.items.size })
        val override = TaskBoard(emptyList(), fixtures.map { base.copy(id = it, dueDate = it) }, saturday, Appearance.SYSTEM, true, firstWeekday = 2)
        assertEquals(tuesdayStart, override.plannedSections(firstWeekdayIso = 7))
    }

    @Test
    fun smartListsRespectMembershipAndKeepCompletedReachableWhenHidden() {
        val today = "2026-11-29"
        val due = TaskItem("a", "work", "Call", "", 4, today, null, null, null)
        val hidden = due.copy(id = "b", dismissedOn = today, priority = 5)
        val done = due.copy(id = "c", listId = "home", completedAt = 2)
        val manual = due.copy(id = "d", dueDate = null, pinnedOn = today)
        val lastStep = due.copy(id = "last", parentId = "a", position = 2)
        val firstStep = lastStep.copy(id = "first", position = 1, completedAt = 3)
        val board = TaskBoard(emptyList(), listOf(due, hidden, done, manual, lastStep, firstStep), today, Appearance.SYSTEM, false)
        assertEquals(listOf("a", "d"), board.activeIn(TaskViews.myDay).map { it.id })
        assertEquals(listOf("first", "last"), board.steps("a").map { it.id })
        assertEquals(2, board.count(TaskViews.myDay))
        assertEquals(2, board.count(TaskViews.important))
        assertEquals(2, board.count(TaskViews.planned))
        assertEquals(3, board.count(TaskViews.all))
        assertEquals(1, board.count(TaskViews.completed))
        assertEquals(3, board.count("work"))
        assertEquals(0, board.count("home"))
        assertEquals(emptyList(), board.completedIn("home"))
        assertEquals(listOf("c"), board.completedIn(TaskViews.completed).map { it.id })
    }
}
