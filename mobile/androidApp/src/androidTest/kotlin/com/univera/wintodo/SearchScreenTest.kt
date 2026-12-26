package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskRepository
import com.univera.wintodo.shared.TaskViews
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SearchScreenTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun stepMatchOpensItsParentAndClearingANonmatchReturnsToTyping() {
        val repo = TaskRepository(temporary.root.resolve("search.sqlite").path)
        val list = runBlocking { repo.createList("Errands").collections.single { it.name == "Errands" } }
        val task = runBlocking { repo.createTask(list.id, "Pick up groceries").activeIn(list.id).single() }
        val board = runBlocking { repo.addStep(task.id, "Fresh ginger") }
        var opened = ""
        val model = TasksViewModel(repo)
        ui.setContent { MaterialExpressiveTheme { SearchScreen(board, model, back = {}, openTask = { opened = it }) } }
        val field = ui.onNode(hasSetTextAction())
        field.assertIsFocused()
        text(R.string.search_hint).assertIsDisplayed()
        field.performTextInput("ginger")
        ui.waitUntil(10_000) { ui.onNodeWithText(task.title).isDisplayed() }
        ui.onNodeWithText(list.name).assertIsDisplayed()
        ui.onNodeWithText(task.title).performClick()
        assertEquals(task.id, opened)

        field.performTextReplacement("unfindable")
        ui.onNodeWithText(task.title).assertDoesNotExist()
        ui.waitUntil(10_000) { text(R.string.no_results).isDisplayed() }
        text(R.string.search_no_matches_hint).assertIsDisplayed()
        ui.onNodeWithContentDescription(ui.activity.getString(R.string.clear_search)).performClick()
        text(R.string.search_start).assertIsDisplayed()
        text(R.string.no_results).assertDoesNotExist()
        field.assertIsFocused()
        assertEquals("", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    @Test fun inaccessibleDatabaseOffersRetryAndKeepsTheQuery() {
        val seedFile = temporary.root.resolve("seed.sqlite")
        val source = TaskRepository(seedFile.path)
        val board = runBlocking { source.createTask(TaskViews.all, "Train ticket") }
        val destination = temporary.root.resolve("restored/organizer.sqlite")
        val model = TasksViewModel(TaskRepository(destination.path))
        ui.setContent { MaterialExpressiveTheme { SearchScreen(board, model, {}, {}) } }
        ui.onNode(hasSetTextAction()).performTextInput("train")
        ui.waitUntil(10_000) { text(R.string.retry).isDisplayed() }
        text(R.string.no_results).assertDoesNotExist()

        check(destination.parentFile!!.mkdirs())
        seedFile.copyTo(destination)
        text(R.string.retry).performClick()
        ui.waitUntil(10_000) { ui.onNodeWithText("Train ticket").isDisplayed() }
        ui.onNode(hasSetTextAction()).assertTextEquals("train")
    }

    private fun text(id: Int) = ui.onNodeWithText(ui.activity.getString(id))
}
