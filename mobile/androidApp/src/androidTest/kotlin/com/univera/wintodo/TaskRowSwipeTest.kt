package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskItem
import com.univera.wintodo.shared.TaskRepository
import com.univera.wintodo.shared.TaskViews
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TaskRowSwipeTest {
    // Keep the isolated database alive until after the test host and its view model are closed.
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun rightSwipeAddsToMyDayAndLeftSwipeDeletesWithOnlyUndo() {
        val repository = TaskRepository(temporary.root.resolve("swipe.sqlite").path)
        val listName = "Errands"
        val title = "Pick up groceries"
        val step = "Bring a bag"
        val taskId = runBlocking {
            val list = repository.createList(listName).collections.single { it.name == listName }
            val id = repository.createTask(list.id, title).activeIn(list.id).single().id
            repository.addStep(id, step)
            id
        }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        val confirm = HapticFeedbackType.Confirm
        val threshold = HapticFeedbackType.GestureThresholdActivate
        val taskAtConfirmation = mutableListOf<TaskItem?>()
        val feedback = RecordingHaptics { if (it == confirm) taskAtConfirmation.add(model.board?.task(taskId)) }
        val progress = mutableListOf<Float>()
        val texture = SwipeTexture { progress += it }
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback, LocalSwipeTexture provides texture) {
                MaterialExpressiveTheme { Organizer(model, null) {} }
            }
        }
        ui.runOnIdle { model.refresh() }

        fun board() = runBlocking { repository.load() }
        fun exists(text: String) = ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        fun awaitText(text: String, visible: Boolean = true) = ui.waitUntil(10_000) { exists(text) == visible }
        fun drag(distanceDp: Int, durationMillis: Long = 240, fromLeftControl: Boolean = false) {
            ui.onNodeWithText(title).performTouchInput {
                val distance = distanceDp.dp.toPx()
                val start = if (fromLeftControl) 28.dp.toPx() else centerX - distance / 2
                swipe(Offset(start, centerY), Offset(start + distance, centerY), durationMillis)
            }
            ui.waitForIdle()
        }
        val undo = host.getString(R.string.undo)
        awaitText(listName)
        ui.onNodeWithText(listName).performClick()
        awaitText(title)

        drag(20)
        assertTrue(board().activeIn(TaskViews.myDay).isEmpty())
        ui.runOnIdle { assertTrue(feedback.events.isEmpty()) }
        val beforeFlick = ui.runOnIdle { progress.toList() }
        drag(40, durationMillis = 40, fromLeftControl = true)
        awaitText(host.getString(R.string.added_to_my_day))
        assertTrue(board().activeIn(TaskViews.myDay).any { it.id == taskId })
        ui.runOnIdle {
            assertEquals(listOf(confirm), feedback.events)
            assertEquals("A fast My Day flick gets only the saved confirmation", beforeFlick, progress)
            val pinned = taskAtConfirmation.single()!!
            assertTrue(pinned.belongsToDay(model.board!!.today, pinned.dueDate))
        }

        ui.onNodeWithContentDescription(host.getString(R.string.back)).performClick()
        ui.onNodeWithText(host.getString(R.string.my_day)).performClick()
        awaitText(title)
        drag(68)
        awaitText(host.getString(R.string.already_in_my_day))
        assertTrue(board().activeIn(TaskViews.myDay).any { it.id == taskId })
        ui.runOnIdle {
            assertEquals(listOf(confirm), feedback.events)
            assertEquals("An already-added task has no actionable texture", beforeFlick, progress)
        }

        drag(-112)
        awaitText(title, visible = false)
        awaitText(undo)
        awaitText(host.getString(R.string.task_deleted))
        assertFalse(exists(host.getString(R.string.delete_task_question)))
        val snackbar = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
        ui.onAllNodes(hasAnyAncestor(snackbar) and hasClickAction()).assertCountEquals(1)
        assertNull(board().task(taskId))
        ui.runOnIdle {
            assertEquals(listOf(confirm, threshold, confirm), feedback.events)
            assertNull("The row must be deleted before it confirms", taskAtConfirmation.last())
        }
        ui.onNodeWithText(undo).performClick()
        awaitText(title)
        val restored = board()
        assertTrue(restored.activeIn(TaskViews.myDay).any { it.id == taskId })
        assertEquals(listOf(step), restored.steps(taskId).map { it.title })
    }

    @Test fun armedSwipesConfirmOnlyAfterReleaseAndASuccessfulWrite() {
        val repository = TaskRepository(temporary.root.resolve("armed-swipe.sqlite").path)
        val task = runBlocking { repository.createTask(TaskViews.all, "Collect parcel").activeIn(TaskViews.all).single() }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        val feedback = RecordingHaptics()
        val texture = SwipeTexture {}
        val threshold = HapticFeedbackType.GestureThresholdActivate
        val confirm = HapticFeedbackType.Confirm
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback, LocalSwipeTexture provides texture) {
                MaterialExpressiveTheme {
                    model.board?.let { board ->
                        Box(Modifier.fillMaxWidth().testTag("row")) {
                            TaskRow(board.task(task.id)!!, task.listId, board, model, {}, 0, 1)
                        }
                    }
                }
            }
        }
        ui.runOnIdle { model.refresh() }
        ui.waitUntil(10_000) { ui.runOnIdle { model.board != null && !model.busy } }
        val row = ui.onNodeWithTag("row")
        fun arm(right: Boolean) = row.performTouchInput {
            down(center)
            moveTo(Offset(centerX + (if (right) 100.dp else (-100).dp).toPx(), centerY))
        }
        fun expect(events: List<HapticFeedbackType>) = ui.runOnIdle { assertEquals(events, feedback.events) }

        arm(right = true)
        expect(listOf(threshold))
        row.performTouchInput { cancel() }
        expect(listOf(threshold))
        assertTrue(runBlocking { repository.load().activeIn(TaskViews.myDay).isEmpty() })

        arm(right = true)
        expect(listOf(threshold, threshold))
        row.performTouchInput { up() }
        ui.waitUntil(10_000) { ui.runOnIdle { model.board!!.activeIn(TaskViews.myDay).any { it.id == task.id } && !model.busy } }
        expect(listOf(threshold, threshold, confirm))

        // The database can change before the foreground row has received its refresh.
        runBlocking { repository.deleteTasks(listOf(task.id)) }
        arm(right = false)
        expect(listOf(threshold, threshold, confirm, threshold))
        row.performTouchInput { up() }
        ui.waitUntil(10_000) { ui.runOnIdle { model.failed && !model.busy } }
        expect(listOf(threshold, threshold, confirm, threshold))
    }
}
