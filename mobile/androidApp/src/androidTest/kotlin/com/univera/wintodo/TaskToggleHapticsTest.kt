package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskRepository
import com.univera.wintodo.shared.TaskViews
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TaskToggleHapticsTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()
    private val feedback = RecordingHaptics()
    private val expected = mutableListOf<HapticFeedbackType>()
    private val on = HapticFeedbackType.ToggleOn
    private val off = HapticFeedbackType.ToggleOff

    @Test fun rowDetailAndStepConfirmUserEditsButStayQuietOnRefreshOrWriteFailure() {
        val repo = TaskRepository(temporary.root.resolve("edits.sqlite").path)
        val task = runBlocking { repo.createTask(TaskViews.all, "Pack bag").activeIn(TaskViews.all).single() }
        val board = runBlocking { repo.addStep(task.id, "Pack socks") }
        val step = board.steps(task.id).single()
        val model = TasksViewModel(repo)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                MaterialExpressiveTheme {
                    val current = model.board ?: board
                    var detail by remember { mutableStateOf(false) }
                    if (detail) TaskDetail(current, task.id, model) { detail = false }
                    else TaskRow(current.task(task.id)!!, task.listId, current, model, { detail = true }, 0, 1)
                }
            }
        }
        fun control(id: Int, title: String) = ui.onNodeWithContentDescription(ui.activity.getString(id, title))
        val complete = control(R.string.completion_for, task.title)
        val important = control(R.string.importance_for, task.title)
        val checkStep = control(R.string.completion_for, step.title)

        // A later sync refresh can change exactly the same visible toggle.
        runBlocking { repo.setImportant(task.id, true) }
        ui.runOnIdle { model.refresh() }
        ui.waitUntil(10_000) { ui.runOnIdle { model.board?.task(task.id)?.isImportant == true && !model.busy } }
        expect(model)
        important.performClick()
        expect(model, off)
        complete.performClick()
        expect(model, on)
        ui.onNodeWithText(task.title).performClick()
        complete.performClick()
        expect(model, off)
        important.performClick()
        expect(model, on)
        checkStep.performClick()
        expect(model, on)
        checkStep.performClick()
        expect(model, off)

        // The row is still visible, but the write can no longer succeed.
        runBlocking { repo.deleteTasks(listOf(step.id)) }
        checkStep.performClick()
        ui.waitUntil(10_000) { ui.runOnIdle { model.failed } }
        expect(model)
    }

    @Test fun bulkCompleteAndReopenConfirmEachBatchOnce() {
        val repo = TaskRepository(temporary.root.resolve("batch.sqlite").path)
        val board = runBlocking {
            repo.createTask(TaskViews.all, "Phone")
            repo.createTask(TaskViews.all, "Keys")
        }
        val selected = board.activeIn(TaskViews.all).map { it.id }
        val model = TasksViewModel(repo)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                MaterialExpressiveTheme { BulkMenu(model.board ?: board, model, selected) {} }
            }
        }
        val actions = ui.onNodeWithContentDescription(ui.activity.getString(R.string.selection_actions))
        val complete = ui.onNodeWithText(ui.activity.getString(R.string.complete))
        val reopen = ui.onNodeWithText(ui.activity.getString(R.string.reopen))
        actions.performClick()
        reopen.assertIsNotEnabled()
        complete.performClick()
        expect(model, on)
        actions.performClick()
        complete.assertIsNotEnabled()
        reopen.performClick()
        expect(model, off)
    }

    @Test fun addingAndReorderingChecklistStepsConfirmOnlyChanges() {
        val repo = TaskRepository(temporary.root.resolve("checklist.sqlite").path)
        val parent = runBlocking { repo.createTask(TaskViews.all, "Laundry").activeIn(TaskViews.all).single() }
        val board = runBlocking { repo.addStep(parent.id, "Fold") }
        val model = TasksViewModel(repo)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                MaterialExpressiveTheme {
                    var adding by remember { mutableStateOf(false) }
                    StepEditor((model.board ?: board).steps(parent.id), parent.id, model, adding,
                        startAdding = { adding = true }, stopAdding = { adding = false })
                }
            }
        }
        fun assertOrder(vararg titles: String) {
            val order = runBlocking { repo.load().steps(parent.id).map { it.title } }
            assertEquals(titles.toList(), order)
        }
        ui.onNodeWithText(ui.activity.getString(R.string.add_step)).performClick()
        val draft = ui.onNode(hasSetTextAction())
        draft.performTextInput("Wash")
        draft.performImeAction()
        expect(model, HapticFeedbackType.Confirm)
        assertOrder("Fold", "Wash")

        val actions = ui.onNodeWithContentDescription(ui.activity.getString(R.string.actions_for, "Wash"))
        val up = ui.onNodeWithText(ui.activity.getString(R.string.move_up))
        val down = ui.onNodeWithText(ui.activity.getString(R.string.move_down))
        actions.performClick()
        down.assertIsNotEnabled().performTouchInput { click() }
        expect(model)
        assertOrder("Fold", "Wash")
        up.performClick()
        expect(model, HapticFeedbackType.SegmentTick)
        assertOrder("Wash", "Fold")
        actions.performClick()
        up.assertIsNotEnabled()
        down.performClick()
        expect(model, HapticFeedbackType.SegmentTick)
        assertOrder("Fold", "Wash")
    }

    private fun expect(model: TasksViewModel, event: HapticFeedbackType? = null) {
        if (event != null) expected += event
        ui.waitUntil(10_000) { ui.runOnIdle { !model.busy } }
        ui.runOnIdle { assertEquals(expected, feedback.events) }
    }
}
