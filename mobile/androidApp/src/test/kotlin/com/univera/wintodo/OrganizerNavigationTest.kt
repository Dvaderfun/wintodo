package com.univera.wintodo

import androidx.navigation3.runtime.NavKey
import kotlin.test.Test
import kotlin.test.assertEquals

class OrganizerNavigationTest {
    private data class Route(val id: String) : NavKey
    private val home = Route("lists")
    private val list = Route("groceries")
    private val task = Route("buy milk")

    @Test fun repeatedTapsOnDepartingScreensDoNotStackDestinations() {
        val stack = mutableListOf<NavKey>(home)
        stack.openFrom(home, list)
        stack.openFrom(home, Route("settings"))
        stack.openFrom(list, task)
        stack.openFrom(list, task)
        assertEquals(listOf(home, list, task), stack.toList())
    }

    @Test fun deletingTheDisplayedTaskReturnsToItsListExactlyOnce() {
        val stack = mutableListOf<NavKey>(home, list, task)
        stack.backFrom(task) // The write succeeds and its completion callback navigates back.
        stack.backFrom(task) // The outgoing entry observes that its task no longer exists.
        assertEquals(listOf(home, list), stack.toList())
        stack.backFrom(list)
        stack.backFrom(home)
        assertEquals(listOf(home), stack.toList())
    }

    @Test fun reminderOpensItsListOnColdStartAndKeepsAnExistingEditorOnBack() {
        val stack = mutableListOf<NavKey>(home)
        stack.openReminder(home, list, task)
        stack.openReminder(home, list, task)
        assertEquals(listOf(home, list, task), stack.toList())
        val another = Route("call Pat")
        stack.openReminder(home, Route("work"), another)
        stack.backFrom(another)
        assertEquals(listOf(home, list, task), stack.toList())
    }
}
