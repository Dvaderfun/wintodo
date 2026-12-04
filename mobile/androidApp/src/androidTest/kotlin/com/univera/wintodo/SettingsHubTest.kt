package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.DayOfWeek
import java.time.format.TextStyle

class SettingsHubTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()
    private val repo get() = TaskRepository(temporary.root.resolve("settings.sqlite").path)
    private fun string(id: Int) = ui.activity.getString(id)

    @Test fun choosingPreferencesUpdatesTheirLabelsAndSurvivesReopeningTheStore() {
        openSettings()
        choose(R.string.appearance, string(R.string.system_theme), string(R.string.dark_theme))
        choose(R.string.list_accent_colors, string(R.string.list_colors), string(R.string.material_you))
        choose(R.string.home_screen, string(R.string.home_chooser), string(R.string.home_classic))
        val locale = ui.activity.resources.configuration.locales[0]
        val day = DayOfWeek.FRIDAY.getDisplayName(TextStyle.FULL, locale)
        val first = java.time.temporal.WeekFields.of(locale).firstDayOfWeek.getDisplayName(TextStyle.FULL, locale)
        choose(R.string.week_start, ui.activity.getString(R.string.settings_system_week, first), day)
        val loaded = runBlocking { repo.load() }
        assertEquals(Appearance.DARK, loaded.appearance)
        assertEquals(ListColorMode.MATERIAL_YOU, loaded.listColorMode)
        assertEquals(HomeLayout.CLASSIC, loaded.homeLayout)
        assertEquals(DayOfWeek.FRIDAY.value, loaded.firstWeekday)
    }

    @Test fun completedSwitchAndAccountAndFileDestinationsHaveIndependentActions() {
        var accounts = 0
        var calendars = 0
        openSettings({ accounts++ }, { calendars++ })
        ui.onNodeWithText(string(R.string.dav_accounts)).performClick()
        val switch = row(R.string.show_completed)
        switch.assertIsOn().performClick()
        ui.waitUntil(10_000) { !runBlocking { repo.load().showCompleted } }
        switch.assertIsOff()
        row(R.string.calendar_files).performClick()
        ui.runOnIdle { assertEquals(1, accounts); assertEquals(1, calendars) }
        assertFalse(runBlocking { repo.load().showCompleted })
    }

    private fun openSettings(accounts: () -> Unit = {}, files: () -> Unit = {}) {
        val host = ui.activity
        val repository = repo
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        ui.setContent {
            MaterialExpressiveTheme {
                model.board?.let { SettingsScreen(it, model, accounts = accounts, calendarFiles = files, licenses = {}, back = {}) }
            }
        }
        ui.runOnIdle { model.refresh() }
        ui.waitUntil(10_000) { ui.onNodeWithText(string(R.string.appearance)).isDisplayed() }
    }

    private fun row(id: Int): SemanticsNodeInteraction {
        val title = hasText(string(id))
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(title)
        return ui.onNode(title and hasClickAction())
    }

    private fun choose(id: Int, initial: String, next: String) {
        val choice = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        row(id).assert(hasText(initial)).performClick()
        ui.onNode(choice and hasText(initial)).assertIsSelected()
        ui.onNode(choice and hasText(next)).performScrollTo().performClick()
        ui.waitUntil(10_000) { ui.onNode(hasText(string(id)) and hasText(next) and hasClickAction()).isDisplayed() }
    }
}
