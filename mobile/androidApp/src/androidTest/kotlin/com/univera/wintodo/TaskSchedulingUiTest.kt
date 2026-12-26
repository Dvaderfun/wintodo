package com.univera.wintodo

import android.content.res.Configuration
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.viewModels
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

class TaskSchedulingUiTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun invalidReminderCannotSaveOrSwitchDateUntilCorrectedEvenAfterRestore() {
        val repo = TaskRepository(temporary.root.resolve("reminder.sqlite").path)
        val task = runBlocking {
            val list = repo.load().collections.single()
            repo.createTask(list.id, "Buy train tickets").activeIn(list.id).single()
        }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repo) } } }
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
                    options: ActivityOptionsCompat?) { /* No system permission UI in this isolated test. */ }
            }
        }
        val restore = StateRestorationTester(ui)
        restore.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                MaterialExpressiveTheme { ReminderRow(task, model, 0) }
            }
        }
        fun text(id: Int) = ui.onNodeWithText(host.getString(id))
        text(R.string.remind_me).performClick()
        text(R.string.pick_date_time).performClick()
        text(R.string.pick_time).performClick()
        val tomorrow = LocalDate.now().plusDays(1)
        val date = ui.onNodeWithText(displayDate(tomorrow.toString(), full = true))
        val zero = String.format(host.resources.configuration.locales[0], "%02d", 0)
        ui.onNode(hasText(zero) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performClick()
        fun minutes() = ui.onNode(hasSetTextAction() and isFocused())
        minutes().performTextReplacement("75")
        text(R.string.save).assertIsNotEnabled()
        date.assertIsNotEnabled()
        restore.emulateSavedInstanceStateRestore()
        text(R.string.reminder_invalid_input).assertIsDisplayed()
        text(R.string.save).assertIsNotEnabled()
        date.assertIsNotEnabled()
        // Restore may not reopen the IME; explicitly focus the invalid minute field.
        ui.onNode(hasSetTextAction() and hasText("75")).performClick().performTextReplacement("17")
        date.assertIsEnabled()
        text(R.string.save).assertIsEnabled().performClick()
        val expected = tomorrow.atTime(9, 17).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        ui.waitUntil(10_000) { runBlocking { repo.load().task(task.id)?.reminderAtMillis == expected } }
    }

    @Test fun weekStartMovesTheActualCalendarColumnsAndKeepsTheSelectedDateAfterRestore() {
        val locale = Locale.CANADA_FRENCH
        val weekday = WeekFields.of(locale).firstDayOfWeek.plus(2)
        val initial = "2037-02-05"
        val next = "2037-02-19"
        val host = ui.activity
        val config = Configuration(host.resources.configuration).apply { setLocale(locale) }
        var chosen: String? = null
        val restore = StateRestorationTester(ui)
        restore.setContent {
            CompositionLocalProvider(LocalConfiguration provides config) {
                MaterialExpressiveTheme {
                    TaskDatePickerDialog(initial, initial, weekday.value, onDismiss = {}, onConfirm = { chosen = it })
                }
            }
        }
        val overridden = Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("fw",
            weekday.name.lowercase(Locale.ROOT).take(3)).build()
        if (WeekFields.of(overridden).firstDayOfWeek == weekday) {
            fun weekdayX(day: DayOfWeek) =
                ui.onNodeWithContentDescription(day.getDisplayName(TextStyle.FULL_STANDALONE, locale))
                    .fetchSemanticsNode().boundsInRoot.center.x
            val ordered = (0L..6L).map { weekdayX(weekday.plus(it)) }
            assertEquals("The chosen first day is in the first calendar column", ordered.sorted(), ordered)
            val dateLabel = requireNotNull(DatePickerDefaults.dateFormatter().formatDate(dateMillis(next), locale, forContentDescription = true))
            ui.onNode((hasText(dateLabel) or hasContentDescription(dateLabel)) and hasClickAction()).performClick()
        } else {
            // Inspect the native calendar week that starts on the requested day on older Android.
            ui.waitForIdle()
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            fun dayNode(date: LocalDate): AccessibilityNodeInfo {
                val label = String.format(host.resources.configuration.locales[0], "%d", date.dayOfMonth)
                return automation.rootInActiveWindow.findAccessibilityNodeInfosByText(label).single {
                    it.isVisibleToUser && it.isClickable && it.text?.toString() == label
                }
            }
            val start = LocalDate.parse(initial).withDayOfMonth(1).with(TemporalAdjusters.nextOrSame(weekday))
            val columns = (0L..6L).map { Rect().apply { dayNode(start.plusDays(it)).getBoundsInScreen(this) }.centerX() }
            assertEquals(columns.sorted(), columns)
            assertTrue(dayNode(LocalDate.parse(next)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        restore.emulateSavedInstanceStateRestore()
        ui.onNodeWithText(host.getString(R.string.okay)).performClick()
        ui.runOnIdle { assertEquals(next, chosen) }
    }
}
