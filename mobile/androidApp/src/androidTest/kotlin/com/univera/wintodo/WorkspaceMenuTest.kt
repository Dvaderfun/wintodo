package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkspaceMenuTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun headerExpandsAndSystemBackDismissesBeforeLeavingHome() {
        openHome()
        val header = button(R.string.chooser_workspace_menu)
        header.assertHasClickAction().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(state(R.string.workspace_collapsed))
        text(R.string.workspace_add_account).assertDoesNotExist()
        header.performClick()
        header.assert(state(R.string.workspace_expanded))
        text(R.string.workspace_add_account).assertIsDisplayed().assertHasClickAction()
        text(R.string.settings).assertHasClickAction()
        text(R.string.calendar_files).assertHasClickAction()

        val backDispatcher = ui.activity.onBackPressedDispatcher
        ui.runOnIdle { backDispatcher.onBackPressed() }
        header.assertIsDisplayed().assert(state(R.string.workspace_collapsed))
        text(R.string.workspace_add_account).assertDoesNotExist()
        text(R.string.new_list).assertIsDisplayed()
    }

    @Test fun menuOpensWorkingDestinationsAndKeepsSearchIndependent() {
        openHome()
        val header = button(R.string.chooser_workspace_menu)
        header.performClick()
        text(R.string.workspace_add_account).performClick()
        text(R.string.dav_server).assertIsDisplayed()
        button(R.string.back).performClick()
        header.assert(state(R.string.workspace_collapsed)).performClick()
        text(R.string.settings).performClick()
        text(R.string.appearance).assertIsDisplayed()
        button(R.string.back).performClick()
        header.assert(state(R.string.workspace_collapsed)).performClick()
        text(R.string.calendar_files).performClick()
        text(R.string.import_calendar).assertIsDisplayed().assertIsEnabled()
        text(R.string.export_calendar).assertIsDisplayed().assertIsEnabled()
        button(R.string.back).performClick()
        header.assert(state(R.string.workspace_collapsed)).performClick()
        button(R.string.search).performClick()
        text(R.string.search_hint).assertIsDisplayed()
        button(R.string.back).performClick()
        header.assertIsDisplayed().assert(state(R.string.workspace_collapsed))
    }

    @Test fun openingMenuFromDeepInTheChooserPreservesListPosition() {
        openHome(25)
        val target = "List 24"
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(target))
        val list = ui.onNodeWithText(target)
        val originalTop = list.assertIsDisplayed().getUnclippedBoundsInRoot().top
        val header = button(R.string.chooser_workspace_menu)
        header.performClick()
        text(R.string.settings).assertIsDisplayed()
        header.performClick()
        assertEquals(originalTop, list.assertIsDisplayed().getUnclippedBoundsInRoot().top)
    }

    private fun openHome(listCount: Int = 0) {
        val repository = TaskRepository(temporary.root.resolve("workspace.sqlite").path)
        runBlocking { repeat(listCount) { repository.createList("List ${it + 1}") } }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        ui.setContent { MaterialExpressiveTheme { Organizer(model, null) {} } }
        ui.runOnIdle { model.refresh() }
        ui.waitUntil(10_000) { button(R.string.chooser_workspace_menu).isDisplayed() }
    }

    private fun button(label: Int) = ui.onNodeWithContentDescription(ui.activity.getString(label))
    private fun text(label: Int) = ui.onNodeWithText(ui.activity.getString(label))
    private fun state(label: Int) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, ui.activity.getString(label))
}
