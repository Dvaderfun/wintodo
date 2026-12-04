package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TaskSwipeHapticsTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private var enabled by mutableStateOf(true)
    private var dayAction by mutableStateOf(MyDaySwipe.Add)
    private val feedback = RecordingHaptics()
    private val progress = mutableListOf<Float>()
    private val texture = SwipeTexture { progress += it }
    private var dayReleases = 0
    private var deletes = 0

    private fun showRow() {
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback, LocalSwipeTexture provides texture) {
                MaterialExpressiveTheme {
                    Box(Modifier.width(300.dp).testTag("host")) {
                        TaskRowSwipe(RectangleShape, enabled, dayAction, { dayReleases++ }, { deletes++ }) {
                            Box(Modifier.fillMaxWidth().height(64.dp))
                        }
                    }
                }
            }
        }
    }

    private fun expect(tickCount: Int, days: Int = 0, deleted: Int = 0) = ui.runOnIdle {
        assertEquals(List(tickCount) { HapticFeedbackType.GestureThresholdActivate }, feedback.events)
        assertEquals(days, dayReleases)
        assertEquals(deleted, deletes)
    }

    @Test fun thresholdTicksBeforeReleaseAndReversingCanArmTheOtherAction() {
        showRow()
        val host = ui.onNodeWithTag("host")
        host.performTouchInput {
            down(center)
            moveTo(Offset(centerX + 95.dp.toPx(), centerY))
        }
        expect(1)
        ui.runOnIdle { assertTrue("A jump straight past the threshold must not replay texture pulses", progress.isEmpty()) }
        host.performTouchInput {
            moveTo(Offset(centerX + 30.dp.toPx(), centerY))
            moveTo(Offset(centerX + 95.dp.toPx(), centerY))
            moveTo(Offset(centerX - 110.dp.toPx(), centerY))
        }
        expect(2)
        host.performTouchInput { up() }
        expect(2, deleted = 1)
    }

    @Test fun slowDragBuildsAndSoftensWithDistanceAndStopsWhenTheFingerStops() {
        showRow()
        val host = ui.onNodeWithTag("host")
        fun moveThumb(distances: IntProgression) = host.performTouchInput {
            for (distance in distances) {
                moveTo(Offset(centerX + distance.dp.toPx(), centerY), delayMillis = 48)
            }
        }
        fun snapshot() = ui.runOnIdle { progress.toList() }

        host.performTouchInput { down(center) }
        moveThumb(-3 downTo -69 step 3) // Constant finger speed, still short of the delete threshold.
        val outward = snapshot()
        assertTrue("A slow drag should give more than a single readiness tick: $outward", outward.size >= 3)
        assertTrue("Texture strength should rise with the finger: $outward",
            outward.all { it > 0f && it <= 1f } && outward.zipWithNext().all { (a, b) -> b >= a } &&
                outward.last() > outward.first())
        val gaps = outward.zipWithNext { a, b -> b - a }
        val window = minOf(3, gaps.size / 2)
        assertTrue("Pulses should move closer together near the action: $outward",
            gaps.take(window).average() > gaps.takeLast(window).average())
        expect(0)

        ui.mainClock.advanceTimeBy(400)
        host.performTouchInput {
            advanceEventTime(400)
            moveTo(Offset(centerX - 69.dp.toPx(), centerY)) // Same position, new timestamp.
        }
        assertEquals("Holding the row still must not produce pulses", outward, snapshot())

        moveThumb(-66..-18 step 3)
        val inward = snapshot().drop(outward.size)
        assertTrue("Retracing the drag should soften the texture: $inward", inward.size >= 2 &&
            inward.zipWithNext().all { (a, b) -> b <= a } && inward.last() < outward.last())
        host.performTouchInput { cancel() }
        ui.mainClock.advanceTimeBy(600)
        assertEquals("The return animation must stay quiet", outward + inward, snapshot())
        expect(0)

        host.performTouchInput { down(center) }
        moveThumb(3..120 step 3)
        val atLimit = snapshot()
        assertTrue("Dragging past readiness should reach full texture strength", atLimit.last() == 1f)
        moveThumb(123..141 step 3)
        host.performTouchInput { up() }
        ui.mainClock.advanceTimeBy(600)
        assertEquals("Pulling on a fully revealed row and releasing it must not repeat pulses", atLimit, snapshot())
        expect(1, days = 1)
    }

    @Test fun velocityOnlyFlickDispatchesWithoutAnArmingTickAndInvalidSwipesStayQuiet() {
        showRow()
        val host = ui.onNodeWithTag("host")
        fun swipeBy(dp: Int, duration: Long = 220) = host.performTouchInput {
            swipe(center, Offset(centerX + dp.dp.toPx(), centerY), duration)
        }
        swipeBy(25)
        expect(0)
        host.performTouchInput {
            down(center)
            moveTo(Offset(centerX - 30.dp.toPx(), centerY))
            cancel()
        }
        expect(0)
        val before = ui.runOnIdle { progress.toList() }
        ui.runOnIdle { enabled = false }
        swipeBy(-110)
        expect(0)
        ui.runOnIdle { enabled = true; dayAction = MyDaySwipe.AlreadyAdded }
        swipeBy(95)
        expect(0, days = 1) // The row can explain existing membership without signaling a change.
        ui.runOnIdle { dayAction = MyDaySwipe.Unavailable }
        swipeBy(95)
        expect(0, days = 1)
        ui.runOnIdle { dayAction = MyDaySwipe.Add }
        swipeBy(40, duration = 40)
        expect(0, days = 2) // Only the successful write should confirm this flick.
        ui.runOnIdle { assertEquals("Ineligible drags and a short flick must not play texture", before, progress) }
    }
}
