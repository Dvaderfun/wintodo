package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskRepository
import com.univera.wintodo.shared.TaskViews
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.roundToInt

class QuickCaptureTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalTestApi::class)
    @Test fun panelMeetsKeyboardAfterThePageConsumesTheNavigationBar() {
        val repository = TaskRepository(temporary.root.resolve("capture-insets.sqlite").path)
        val board = runBlocking { repository.load() }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        val density = host.resources.displayMetrics.density
        val keyboard = (156 * density).roundToInt()
        val nav = (24 * density).roundToInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, nav))
            .setVisible(WindowInsetsCompat.Type.navigationBars(), true).build()
        ui.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                MaterialExpressiveTheme {
                    Box(Modifier.fillMaxSize().testTag("viewport")) {
                        CollectionScreen(board, model, TaskViews.myDay, back = {}, openTask = {})
                    }
                }
            }
        }
        ui.onNodeWithContentDescription(host.getString(R.string.new_task)).performClick()
        val viewport = ui.onNodeWithTag("viewport").fetchSemanticsNode().boundsInRoot
        val pane = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, host.getString(R.string.new_task)))
            .fetchSemanticsNode().boundsInRoot
        assertEquals("Panel is flush with the top of the IME", viewport.bottom - keyboard, pane.bottom, 1f)
        assertEquals("Panel spans the collection", minOf(viewport.width, 720 * density), pane.width, 1f)
    }

    @Test fun successiveTasksStayInTheCurrentListAndKeepOnlyTheirOwnOptions() {
        val repository = TaskRepository(temporary.root.resolve("capture.sqlite").path)
        val listName = "Workshop"
        val listId = runBlocking { repository.createList(listName).collections.single { it.name == listName }.id }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        val feedback = RecordingHaptics()
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                MaterialExpressiveTheme { Organizer(model, null) {} }
            }
        }
        ui.runOnIdle { model.refresh() }

        fun button(label: Int) = ui.onNodeWithContentDescription(host.getString(label))
        fun awaitText(value: String) = ui.waitUntil(10_000) { ui.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }
        val field = button(R.string.capture_title)
        val first = "Find a drill"
        val second = "Replace the hinge"
        val success = host.getString(R.string.capture_saved_in, listName)

        awaitText(listName)
        ui.onNodeWithText(listName).performClick()
        button(R.string.new_task).performClick()
        field.performImeAction()
        ui.runOnIdle { assertTrue("Opening or submitting an empty draft must stay quiet", feedback.events.isEmpty()) }
        field.assertIsFocused().performTextInput(first)
        button(R.string.important).performClick()
        field.performImeAction()
        awaitText(success)
        field.assertIsFocused()
        ui.onNodeWithText(host.getString(R.string.capture_another)).assertExists()
        button(R.string.important).assertIsOff()

        field.performTextInput(second)
        button(R.string.my_day).performClick()
        button(R.string.close_composer).performClick()
        button(R.string.new_task).performClick()
        field.assertIsFocused()
        button(R.string.my_day).assertIsOn()
        button(R.string.save_task).performClick()
        awaitText(success)
        field.assertIsFocused()

        val board = runBlocking { repository.load() }
        ui.runOnIdle {
            assertEquals(listOf(HapticFeedbackType.ToggleOn, HapticFeedbackType.Confirm,
                HapticFeedbackType.ToggleOn, HapticFeedbackType.Confirm), feedback.events)
        }
        val added = board.activeIn(listId).associateBy { it.title }
        assertEquals(setOf(first, second), added.keys)
        assertTrue(added.getValue(first).isImportant)
        assertFalse(added.getValue(second).isImportant)
        assertEquals(listOf(added.getValue(second).id), board.activeIn(TaskViews.myDay).map { it.id })
    }
}
