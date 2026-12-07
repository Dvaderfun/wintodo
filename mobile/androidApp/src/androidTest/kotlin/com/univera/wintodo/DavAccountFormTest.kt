package com.univera.wintodo

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.DavLocalList
import com.univera.wintodo.shared.DiscoveredDavCalendar
import com.univera.wintodo.shared.TaskRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DavAccountFormTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun likeNamedPhoneAndServerListsHaveIndependentChoicesAndPublicationStatus() {
        val remote = DiscoveredDavCalendar("https://example.invalid/tasks/", "Tasks")
        val linked = DiscoveredDavCalendar("https://example.invalid/connected/", "Existing")
        val local = DavLocalList("phone-tasks", "Tasks", 2)
        val download = mutableStateOf(emptySet<String>())
        val upload = mutableStateOf(emptySet<String>())
        val publishing = mutableStateOf<String?>(null)
        ui.setContent { SyncGateTheme {
            DavListChoices(listOf(remote, linked), listOf(local), setOf(linked.url),
                download.value, upload.value, publishing.value == null, publishing.value,
                chooseServer = { id, on -> download.value = if (on) download.value + id else download.value - id },
                choosePhone = { id, on -> upload.value = if (on) upload.value + id else upload.value - id })
        } }
        val serverRow = text(R.string.dav_on_server)
        val phoneRow = text(R.string.dav_only_on_phone)
        text(R.string.dav_already_linked).assertIsOn().assertIsNotEnabled()
        serverRow.assertIsOff().performClick()
        phoneRow.assertIsOff()
        ui.runOnIdle { assertEquals(setOf(remote.url), download.value); assertTrue(upload.value.isEmpty()) }
        phoneRow.performClick()
        ui.runOnIdle { assertEquals(setOf(local.id), upload.value); publishing.value = local.id }
        phoneRow.assertIsOn().assertTextContains(label(R.string.dav_publishing_list))
        serverRow.assertIsOn().assertTextContains(label(R.string.dav_on_server))
    }

    @Test fun settingsRejectsAnInsecureAddressAndReturnsToSettings() {
        openWorkspaceMenu()
        text(R.string.settings).performClick()
        text(R.string.dav_accounts).performClick()
        chooseCustom()
        waitForForm()
        val find = text(R.string.dav_find)
        find.assertIsNotEnabled()
        field(R.string.dav_server).performTextInput("http://example.invalid/dav/")
        field(R.string.dav_username).performTextInput("test-user")
        field(R.string.dav_password).performTextInput("test-password")
        find.assertIsEnabled().performClick()
        text(R.string.dav_input_error).assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        field(R.string.dav_server).assertTextContains("http://example.invalid/dav/")
        ui.onNodeWithContentDescription(label(R.string.back)).performClick()
        text(R.string.dav_cloud_name).assertIsDisplayed()
        field(R.string.dav_password).assertDoesNotExist()
        ui.onNodeWithContentDescription(label(R.string.back)).performClick()
        text(R.string.dav_accounts).assertIsDisplayed()
        text(R.string.settings_sync_off).assertIsDisplayed()
        if (ui.activity.packageName == "com.univera.wintodo.syncgate") {
            ui.activity.cacheDir.resolve("gate-settings.png").outputStream().use { out ->
                assertTrue(ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))
            }
        }
    }

    @Test fun anAccountWithoutListsOffersSetupAndDoesNotClaimToBeUpToDate() {
        val host = ui.activity
        val context = object : ContextWrapper(host.applicationContext) {
            override fun getNoBackupFilesDir() = temporary.root
        }
        DavAccountVault(context).write(listOf(DavLogin.fromInput("https://example.invalid/", "test-user", "test-password")))
        openWorkspaceMenu()
        text(R.string.settings).performClick()
        text(R.string.dav_accounts).performClick()
        ui.waitUntil(10_000) { text(R.string.dav_no_links).isDisplayed() }
        text(R.string.dav_sync_now).assertDoesNotExist()
        text(R.string.dav_synced).assertDoesNotExist()
        text(R.string.dav_choose_lists).assertIsEnabled()
        ui.onNodeWithContentDescription(label(R.string.back)).performClick()
        text(R.string.settings_sync_setup).assertIsDisplayed()
    }

    @Test fun workspaceFormRestoresOnlyTheNonsecretFieldsAfterActivityRecreation() {
        openWorkspaceMenu()
        text(R.string.workspace_add_account).performClick()
        chooseCustom()
        waitForForm()
        field(R.string.dav_server).performTextInput("http://example.invalid/dav/")
        field(R.string.dav_username).performTextInput("test-user")
        field(R.string.dav_password).performTextInput("test-password")
        text(R.string.dav_find).assertIsEnabled()

        ui.activityRule.scenario.recreate()
        mount()
        waitForForm()
        field(R.string.dav_server).assertTextContains("http://example.invalid/dav/")
        field(R.string.dav_username).assertTextContains("test-user")
        val password = field(R.string.dav_password)
        assertTrue(password.fetchSemanticsNode().config[SemanticsProperties.EditableText].text.isEmpty())
        text(R.string.dav_find).assertIsNotEnabled()
        password.performTextInput("replacement")
        text(R.string.dav_find).assertIsEnabled()
    }

    @Test fun cloudChoiceShowsHowToSignInWithoutAskingForServerCredentials() {
        openWorkspaceMenu()
        text(R.string.workspace_add_account).performClick()
        ui.waitUntil(10_000) { text(R.string.dav_cloud_name).isDisplayed() }
        text(R.string.dav_custom_server).assertHasClickAction()
        text(if (managedSyncAvailable) R.string.dav_cloud_description else R.string.dav_cloud_description_unavailable)
            .assertIsDisplayed()
        text(R.string.dav_cloud_name).assertHasClickAction().performClick()
        if (managedSyncAvailable) {
            text(R.string.cloud_pilot_hint).assertIsDisplayed()
            text(R.string.cloud_sign_in).assertIsEnabled()
        } else {
            text(R.string.cloud_unavailable).assertIsDisplayed()
            text(R.string.cloud_sign_in).assertDoesNotExist()
        }
        field(R.string.dav_server).assertDoesNotExist()
        field(R.string.dav_password).assertDoesNotExist()
        ui.onNodeWithContentDescription(label(R.string.back)).performClick()
        chooseCustom()
        waitForForm()
        text(R.string.cloud_sign_in).assertDoesNotExist()
    }

    private fun chooseCustom() {
        ui.waitUntil(10_000) { text(R.string.dav_custom_server).isDisplayed() }
        field(R.string.dav_server).assertDoesNotExist()
        text(R.string.dav_cloud_name).assertHasClickAction()
        text(R.string.dav_custom_server).performClick()
    }
    private fun mount() {
        ui.activityRule.scenario.onActivity { host ->
            val model by host.viewModels<TasksViewModel> { viewModelFactory {
                initializer { TasksViewModel(TaskRepository(temporary.root.resolve("board.sqlite").path)) }
            } }
            // Use a separate, empty account vault even when instrumentation runs on a configured device.
            model.dav(object : ContextWrapper(host.applicationContext) {
                override fun getApplicationContext(): Context = this
                override fun getNoBackupFilesDir() = temporary.root
            })
            host.setContent { SyncGateTheme { Organizer(model, null) {} } }
            model.refresh()
        }
    }

    private fun openWorkspaceMenu() {
        mount()
        val menu = ui.onNodeWithContentDescription(label(R.string.chooser_workspace_menu))
        ui.waitUntil(10_000) { menu.isDisplayed() }
        menu.performClick()
    }

    private fun waitForForm() = ui.waitUntil(10_000) { field(R.string.dav_server).isDisplayed() }
    private fun label(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    private fun text(id: Int) = ui.onNodeWithText(label(id))
    private fun field(id: Int) = ui.onNode(hasSetTextAction() and hasText(label(id)))
}
