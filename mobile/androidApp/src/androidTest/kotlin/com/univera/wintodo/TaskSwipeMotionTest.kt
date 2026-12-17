package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TaskSwipeMotionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun addingToMyDayCommitsOnReleaseAndFinishesMovingAfterMembershipChanges() {
        var additions = 0
        ui.setContent {
            var added by remember { mutableStateOf(false) }
            MaterialExpressiveTheme {
                Box(Modifier.width(300.dp).testTag("host")) {
                    TaskRowSwipe(RectangleShape, enabled = !added,
                        myDaySwipe = if (added) MyDaySwipe.AlreadyAdded else MyDaySwipe.Add,
                        onMyDaySwipe = { additions++; added = true }, onDelete = {}) {
                        Box(Modifier.fillMaxWidth().height(64.dp).testTag("surface"))
                    }
                }
            }
        }
        ui.mainClock.autoAdvance = false
        val host = ui.onNodeWithTag("host")
        val surface = ui.onNodeWithTag("surface")
        fun translation() = surface.getUnclippedBoundsInRoot().left - host.getUnclippedBoundsInRoot().left
        host.performTouchInput {
            swipe(Offset(50.dp.toPx(), centerY), Offset(125.dp.toPx(), centerY), durationMillis = 180)
        }
        ui.runOnIdle { assertEquals(1, additions) }
        ui.mainClock.advanceTimeBy(64)
        assertTrue("The My Day affordance must still be visible during confirmation", translation() > 48.dp)
        ui.mainClock.advanceTimeBy(1200)
        assertEquals(0.dp, translation())
    }

    @Test fun deletingCommitsOnReleaseAndTheNextRowMovesIntoItsPlace() {
        fun task(id: String) = TaskItem(id, "list", id, "", 0, null, null, null, null)
        var remaining by mutableStateOf(listOf(task("first"), task("next")))
        ui.setContent {
            MaterialExpressiveTheme {
                LazyColumn(Modifier.width(300.dp).testTag("list")) {
                    taskRows(remaining) { item, _, _ ->
                        TaskRowSwipe(RectangleShape, enabled = true, myDaySwipe = MyDaySwipe.Add,
                            onMyDaySwipe = {}, onDelete = { remaining = remaining.filterNot { it.id == item.id } }) {
                            Box(Modifier.fillMaxWidth().height(64.dp).testTag(item.id))
                        }
                    }
                }
            }
        }
        val list = ui.onNodeWithTag("list")
        val next = ui.onNodeWithTag("next")
        fun nextTop() = next.getUnclippedBoundsInRoot().top - list.getUnclippedBoundsInRoot().top
        val initial = nextTop()
        ui.mainClock.autoAdvance = false
        ui.onNodeWithTag("first").performTouchInput {
            swipe(Offset(235.dp.toPx(), centerY), Offset(110.dp.toPx(), centerY), durationMillis = 180)
        }
        ui.runOnIdle { assertEquals(listOf("next"), remaining.map { it.id }) }
        ui.mainClock.advanceTimeBy(64)
        val moving = nextTop()
        assertTrue("The next row should be between its old and new positions: $moving of $initial",
            moving > 0.dp && moving < initial)
        ui.mainClock.advanceTimeBy(1200)
        assertEquals(0.dp, nextTop())
    }
}
