package com.univera.wintodo

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.TaskRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CalendarFilesTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()
    private val repo get() = TaskRepository(temporary.root.resolve("local.sqlite").path)
    private var request = 0
    private lateinit var intent: Intent
    private val owner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                request = requestCode
                intent = contract.createIntent(ui.activity, input)
            }
        }
    }

    @Test fun exportsOnlyTheChosenListAfterStateRestoration() {
        runBlocking {
            val local = repo.load().collections.single()
            repo.createTask(local.id, "Stay here")
            val trip = repo.createList("Trip").collections.single { it.name == "Trip" }
            repo.createTask(trip.id, "Pack passport")
        }
        val restore = mount()
        text(R.string.calendar_format_limits).assertDoesNotExist()
        text(R.string.calendar_format_title).performClick()
        text(R.string.calendar_format_limits).assertIsDisplayed()
        text(R.string.export_calendar).performClick()
        text(R.string.calendar_choose_export).assertIsDisplayed()
        ui.onNodeWithText("Trip").performClick()
        ui.runOnIdle {
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.action)
            assertEquals("text/calendar", intent.type)
            assertEquals("Trip.ics", intent.getStringExtra(Intent.EXTRA_TITLE))
        }
        restore.emulateSavedInstanceStateRestore()
        val output = temporary.newFile("export.ics")
        ui.runOnIdle { owner.activityResultRegistry.dispatchResult(request, Activity.RESULT_OK, Intent().setData(Uri.fromFile(output))) }
        ui.waitUntil(10_000) { text(R.string.export_finished).isDisplayed() }
        assertTrue("SUMMARY:Pack passport" in output.readText())
        assertFalse("Stay here" in output.readText())
    }

    @Test fun defaultListSkipsTheChooserAndImportCreatesASeparateList() {
        val source = temporary.newFile("incoming.ics")
        runBlocking {
            val remote = TaskRepository(temporary.root.resolve("sender.sqlite").path)
            val list = remote.createList("Shared").collections.single { it.name == "Shared" }
            remote.createTask(list.id, "Book seats")
            source.writeText(remote.exportCalendar(list.id))
        }
        mount()
        text(R.string.export_calendar).performClick()
        text(R.string.calendar_choose_export).assertDoesNotExist()
        ui.runOnIdle {
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.action)
            owner.activityResultRegistry.dispatchResult(request, Activity.RESULT_CANCELED, null)
        }
        text(R.string.import_calendar).performClick()
        ui.runOnIdle {
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
            assertTrue("text/calendar" in intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES).orEmpty())
            owner.activityResultRegistry.dispatchResult(request, Activity.RESULT_OK, Intent().setData(Uri.fromFile(source)))
        }
        ui.waitUntil(10_000) { text(R.string.import_finished).isDisplayed() }
        val board = runBlocking { repo.load() }
        assertEquals("Book seats", board.activeIn(board.collections.single { it.name == "Shared" }.id).single().title)
        assertTrue(board.activeIn(board.collections.single { it.isDefault }.id).isEmpty())
    }

    private fun mount(): StateRestorationTester {
        val model = TasksViewModel(repo)
        val board = runBlocking { repo.load() }
        return StateRestorationTester(ui).also { tester ->
            tester.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    MaterialExpressiveTheme { CalendarFilesScreen(board, model, {}) }
                }
            }
        }
    }
    private fun text(id: Int) = ui.onNodeWithText(ui.activity.getString(id))
}
