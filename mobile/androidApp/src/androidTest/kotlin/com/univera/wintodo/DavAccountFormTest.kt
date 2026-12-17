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
import com.univera.wintodo.shared.DavBinding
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

    @Test fun sharingTheBuiltInPhoneListSelectsOnlyItsCanonicalCloudPartner() {
        val cloud = DiscoveredDavCalendar("https://fixture.invalid/dav/test/tasks/", "Inbox")
        val custom = DiscoveredDavCalendar("https://fixture.invalid/dav/test/trip/", "Tasks")
        val phone = DavLocalList("built-in", "Tasks", 2, isDefault = true)
        val uploads = mutableStateOf(emptySet<String>())
        ui.setContent { SyncGateTheme {
            DavListChoices(listOf(custom,cloud), listOf(phone), emptySet(), emptySet(), uploads.value, true, null,
                chooseServer = { _,_ -> }, choosePhone = { id,on -> uploads.value = if (on) setOf(id) else emptySet() }, canonical = cloud.url)
        } }
        text(R.string.dav_cloud_builtin).assertIsOff()
        text(R.string.dav_cloud_join_default).performClick()
        text(R.string.dav_cloud_builtin).assertIsOn().assertIsNotEnabled()
        ui.onNode(hasText("Tasks") and hasText(label(R.string.dav_on_server))).assertIsOff()
        text(R.string.dav_cloud_join_default).performClick()
        text(R.string.dav_cloud_builtin).assertIsOff().assertIsEnabled()
    }

    @Test fun connectedListsRemainInspectableDuringSyncAndDistinguishTheBuiltInTasks() {
        val endpoint = "https://fixture.invalid/dav/"; val owner = "acc_" + "1".repeat(32)
        val lists = listOf("tasks" to "Tasks", "trip" to "Tasks", "work" to "Work", "home" to "Home").map { (id,name) ->
            DavBinding(id, "$endpoint$owner/$id/", name)
        }
        val entry = AccountEntry("fixture", endpoint, "fixture.invalid", owner, lists, managed = true, displayName = "Robin Example")
        ui.setContent { SyncGateTheme { ConnectedAccountCard(entry, "work", true, {}, {}, {}, includeInTasks = { _,_ -> }) } }
        ui.onNodeWithText(ui.activity.getString(R.string.dav_syncing_named_list, "Work")).assertIsDisplayed()
        val count = ui.activity.resources.getQuantityString(R.plurals.settings_synced_lists,4,4)
        ui.onNodeWithText(count).performClick()
        text(R.string.dav_cloud_builtin).assertIsDisplayed(); text(R.string.dav_custom_list).assertIsDisplayed()
        text(R.string.dav_syncing_list).assertIsDisplayed()
    }

    @Test fun groupingAConnectedListIsExplicitReversibleAndScopedToItsRow() {
        val endpoint = "https://fixture.invalid/dav/"
        val owner = "acc_" + "1".repeat(32)
        val lists = listOf("tasks", "a", "b").map { DavBinding(it, "$endpoint$owner/$it/", "Tasks") }
        val included = mutableStateOf(emptySet<String>())
        val entry = AccountEntry("fixture", endpoint, "fixture.invalid", owner, lists, managed = true, canGroupTasks = true)
        ui.setContent { SyncGateTheme {
            ConnectedAccountCard(entry.copy(includedInTasks = included.value), null, false, {}, {}, {},
                taskCount = { if (it == "b") 3 else 0 }, includeInTasks = { uid, on ->
                    included.value = if (on) included.value + uid else included.value - uid
                })
        } }
        val chosen = ui.activity.getString(R.string.dav_named_custom, "Tasks", 2)
        val options = ui.onNodeWithContentDescription(ui.activity.getString(R.string.dav_list_display_options, chosen))
        options.performClick()
        text(R.string.cancel).performClick()
        ui.runOnIdle { assertTrue(included.value.isEmpty()) }
        options.performClick()
        text(R.string.dav_include_in_tasks).performClick()
        ui.runOnIdle { assertEquals(setOf("b"), included.value) }
        text(R.string.dav_grouped_on_phone).assertIsDisplayed()
        options.performClick()
        text(R.string.dav_show_separately).performClick()
        ui.runOnIdle { assertTrue(included.value.isEmpty()) }
    }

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
