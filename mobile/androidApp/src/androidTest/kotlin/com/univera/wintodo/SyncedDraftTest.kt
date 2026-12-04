package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SyncedDraftTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()
    private val folder = "https://calendar.invalid/travel/"
    private val href = folder + "booking.ics"
    private var remoteTask: DavObject? = null
    private val remote = object : DavCollectionRemote {
        override suspend fun list() = remoteTask?.let { mapOf(href to it.etag) }.orEmpty()
        override suspend fun get(href: String) = remoteTask?.takeIf { it.href == href }
        override suspend fun put(href: String, body: String, ifMatch: String?): String = error("Unexpected upload")
        override suspend fun delete(href: String, ifMatch: String) = error("Unexpected delete")
    }

    private fun upstream(tag: Int, note: String) = DavObject(href, "\"$tag\"", listOf(
        "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//fixture//EN", "BEGIN:VTODO", "UID:booking",
        "SUMMARY:Book a room", "DESCRIPTION:$note", "END:VTODO", "END:VCALENDAR"
    ).joinToString("\r\n", postfix = "\r\n"))

    private lateinit var repo: TaskRepository
    private lateinit var model: TasksViewModel
    private lateinit var list: String
    private fun start() {
        repo = TaskRepository(temporary.root.resolve("draft.sqlite").path)
        list = runBlocking { repo.bindDavCollection("fixture", folder, "Travel") }
        remoteTask = upstream(1, "Original note")
        runBlocking { assertEquals(1, DavSync(repo).sync(list, remote).downloaded) }
        val host = ui.activity
        val vm by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repo) } } }
        model = vm
        ui.setContent { MaterialExpressiveTheme { Organizer(model, null) {} } }
        ui.runOnIdle { model.refresh() }
        awaitText("Travel").performClick()
        awaitText("Book a room").performClick()
        awaitText("Original note").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("My unsaved note")
    }

    private fun refresh(next: DavObject?) {
        val before = model.board
        remoteTask = next
        runBlocking { assertEquals(1, DavSync(repo).sync(list, remote).downloaded) }
        ui.runOnIdle { model.refresh() }
        ui.waitUntil(10_000) { !model.busy && model.board !== before }
    }

    private fun awaitText(text: String): SemanticsNodeInteraction {
        ui.waitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(text)
    }
    private fun label(id: Int) = ui.activity.getString(id)

    @Test fun deletedTaskCanBeKeptAsANewLocalTaskWithoutResurrectingIt() {
        start()
        refresh(null)
        awaitText(label(R.string.edited_task_removed)).assertIsDisplayed()
        awaitText("My unsaved note").assertIsDisplayed()
        awaitText(label(R.string.save_as_new_task)).performClick()
        ui.waitUntil(10_000) { model.board?.activeIn(TaskViews.all)?.any { it.notes == "My unsaved note" } == true }
        val after = runBlocking { repo.load() }
        assertNull(after.task("booking"))
        val copy = after.activeIn(after.collections.single { it.isDefault }.id).single()
        assertEquals("Book a room", copy.title)
        assertEquals("My unsaved note", copy.notes)
        assertTrue(copy.id != "booking")
        runBlocking { assertEquals(0, DavSync(repo).sync(list, remote).uploaded) }
    }

    @Test fun concurrentEditMustBeReviewedAgainIfTheFieldChangesTwice() {
        start()
        refresh(upstream(2, "Changed on Windows"))
        ui.onNodeWithContentDescription(label(R.string.finish_edit)).performClick()
        awaitText("Changed on Windows").assertIsDisplayed()
        refresh(upstream(3, "Changed again"))
        awaitText(label(R.string.keep_my_edit)).performClick()
        awaitText("Changed again").assertIsDisplayed()
        assertEquals("Changed again", runBlocking { repo.load().task("booking")!!.notes })
        awaitText(label(R.string.keep_my_edit)).performClick()
        ui.waitUntil(10_000) { model.board?.task("booking")?.notes == "My unsaved note" }
        assertEquals("My unsaved note", runBlocking { repo.load().task("booking")!!.notes })
    }
}
