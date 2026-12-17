package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskRepository
import com.univera.wintodo.shared.TaskViews
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LicenseNavigationTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun label(id: Int) = context.getString(id)

    @Test fun settingsOpensAnOfflineNoticeAndBackReturnsThroughTheCatalog() {
        val repo = TaskRepository(temporary.root.resolve("licenses.sqlite").path)
        val deleted = runBlocking {
            val task = repo.createTask(TaskViews.all, "Deleted fixture").activeIn(TaskViews.all).single()
            repo.deleteTasks(listOf(task.id))
        }
        assertNotNull("The legacy Settings action was conditional on an available undo batch", deleted.undoToken)
        val model = TasksViewModel(repo)
        ui.setContent { MaterialExpressiveTheme { Organizer(model, null) {} } }
        ui.runOnIdle { model.refresh() }
        val workspace = ui.onNodeWithContentDescription(label(R.string.chooser_workspace_menu))
        ui.waitUntil(10_000) { workspace.isDisplayed() }
        workspace.performClick()
        ui.onNodeWithText(label(R.string.settings)).performClick()

        val catalogLabel = label(R.string.settings_licenses)
        ui.onNode(hasScrollAction()).performScrollToNode(hasText(label(R.string.week_start)))
        ui.onNodeWithText(label(R.string.week_start)).assertIsDisplayed()
        ui.onNodeWithText("Undo last deletion").assertDoesNotExist()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText(catalogLabel))
        ui.onNodeWithText(catalogLabel).performClick()

        val sqlite = label(R.string.license_sqlite)
        ui.onNode(hasScrollAction()).performScrollToNode(hasText(sqlite))
        ui.onNodeWithText(sqlite).performClick()
        val offlineTerms = ui.onNodeWithText("All of the code and documentation in SQLite", substring = true)
        ui.waitUntil(10_000) { offlineTerms.isDisplayed() }
        val source = "Source: https://sqlite.org/copyright.html"
        ui.onNode(hasScrollAction()).performScrollToNode(hasText(source))
        ui.onNodeWithText(source).assertIsDisplayed()
        ui.onNodeWithContentDescription(label(R.string.back)).performClick()
        ui.onNodeWithText(catalogLabel).assertIsDisplayed()
        ui.onNodeWithContentDescription(label(R.string.back)).performClick()
        ui.onNodeWithText(label(R.string.settings)).assertIsDisplayed()
    }

    @Test fun eachListedComponentIncludesReadableOfflineTerms() {
        val assets = context.assets
        for (id in LicenseId.entries) {
            assertTrue("No terms listed for $id", id.documents.isNotEmpty())
            for (file in id.documents) assets.open(file).bufferedReader().use {
                assertTrue("$id: empty asset $file", it.readText().isNotBlank())
            }
        }
        val mpl = assets.open(LicenseId.Wintodo.documents.single()).bufferedReader().use { it.readText() }
        assertTrue("Full MPL text must include its final exhibit", mpl.contains("Exhibit B -"))
    }
}
