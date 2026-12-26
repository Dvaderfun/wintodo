package com.univera.wintodo

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskRepository
import com.univera.wintodo.shared.TaskViews
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
class CaptureDatePickerTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun dateActionsAreSeparateAndWorkOnACompactPhone() = checkDateActions(1f)
    @Test fun dateActionsAreSeparateAndWorkWithLargeText() = checkDateActions(2f)

    private fun checkDateActions(fontScale: Float) {
        val repository = TaskRepository(temporary.root.resolve("dates.sqlite").path)
        val board = runBlocking { repository.load() }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        ui.activityRule.scenario.onActivity {
            // A Dialog creates another Android window from the host view's context.
            val context = ContextThemeWrapper(host, 0).apply {
                applyOverrideConfiguration(Configuration().also { it.fontScale = fontScale })
            }
            host.setContentView(ComposeView(context).apply {
                setContent {
                    DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 800.dp))) {
                        MaterialExpressiveTheme { CollectionScreen(board, model, TaskViews.planned, back = {}, openTask = {}) }
                    }
                }
            })
        }
        ui.onNodeWithContentDescription(host.getString(R.string.new_task)).performClick()
        fun button(label: Int) = ui.onNode(hasText(host.getString(label)) and hasClickAction())
        fun draftDate(date: String?) = (date?.let(::displayDate) ?: host.getString(R.string.due_date)).let { label ->
            val description = if (date == null) label else host.getString(R.string.due_on, label)
            ui.onNode((hasText(label) or hasContentDescription(description)) and hasClickAction())
        }
        val today = LocalDate.parse(board.today)
        val newDate = today.withDayOfMonth(if (today.dayOfMonth == 2) 1 else 2).toString()
        val dayLabel = requireNotNull(DatePickerDefaults.dateFormatter().formatDate(
            dateMillis(newDate), host.resources.configuration.locales[0], forContentDescription = true))
        val day = ui.onNode((hasText(dayLabel) or hasContentDescription(dayLabel)) and hasClickAction())
        val remove = button(R.string.clear_date)
        val cancel = button(R.string.cancel)
        val ok = button(R.string.okay)

        draftDate(board.today).performClick()
        val textLayout = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(host.getString(R.string.okay), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(textLayout) }
        assertEquals("Actual dialog font scale", fontScale, textLayout.single().layoutInput.density.fontScale, .001f)
        val targets = listOf("Remove date" to remove, "Cancel" to cancel, "OK" to ok).map { (name, button) ->
            name to button.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        targets.forEachIndexed { i, (name, bounds) ->
            targets.drop(i + 1).forEach { (other, otherBounds) ->
                assertFalse("$name $bounds overlaps $other $otherBounds at font scale $fontScale", bounds.overlaps(otherBounds))
            }
        }

        day.performClick()
        cancel.performTouchInput { click() }
        draftDate(board.today).assertIsDisplayed().performClick()
        day.performClick()
        ok.performTouchInput { click() }
        draftDate(newDate).assertIsDisplayed().performClick()
        remove.performTouchInput { click() }
        draftDate(null).assertIsDisplayed().performClick()
        remove.assertDoesNotExist()
        ok.assertIsNotEnabled()
        cancel.assertIsDisplayed()
    }
}
