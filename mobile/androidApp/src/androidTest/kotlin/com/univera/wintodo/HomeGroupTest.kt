package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.univera.wintodo.shared.HomeLayout
import com.univera.wintodo.shared.TaskRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HomeGroupTest {
    @get:Rule(order = 0) val temporary = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun chooserRevealsEmptyGroupAndCreatesItsFirstList() = createGroupAndList(HomeLayout.LIST)
    @Test fun classicRevealsEmptyGroupAndCreatesItsFirstList() = createGroupAndList(HomeLayout.CLASSIC)

    @Test fun renameAndRemoveAGroupWithoutDeletingItsList() {
        val repository = TaskRepository(temporary.root.resolve("manage.sqlite").path)
        val group = runBlocking { repository.createGroup("Weeknd").groups.single() }
        val list = runBlocking { repository.createList("Groceries", group.id).collections.last() }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        ui.setContent { MaterialExpressiveTheme { Organizer(model, null) {} } }
        ui.runOnIdle { model.refresh() }
        fun menu(name: String) = ui.onNodeWithContentDescription(host.getString(R.string.group_actions, name))
        fun button(label: Int) = ui.onNodeWithText(host.getString(label))
        ui.waitUntil(10_000) { menu("Weeknd").isDisplayed() }
        menu("Weeknd").performClick()
        button(R.string.rename_group).performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("Weekend")
        button(R.string.save).performClick()
        ui.waitUntil(10_000) { menu("Weekend").isDisplayed() }
        menu("Weekend").performClick()
        button(R.string.remove_group).performClick()
        button(R.string.remove_group_hint).assertIsDisplayed()
        button(R.string.remove_group).performClick()
        ui.waitUntil(10_000) { !menu("Weekend").isDisplayed() }
        ui.onNodeWithText(list.name).assertIsDisplayed()
        assertEquals(null, runBlocking { repository.load().collection(list.id)!!.groupId })
    }

    private fun createGroupAndList(layout: HomeLayout) {
        val repository = TaskRepository(temporary.root.resolve("groups.sqlite").path)
        runBlocking {
            repository.setHomeLayout(layout)
            // The new group starts well below the viewport in both layouts.
            repeat(18) { repository.createList("Existing list ${it + 1}") }
        }
        val host = ui.activity
        val model by host.viewModels<TasksViewModel> { viewModelFactory { initializer { TasksViewModel(repository) } } }
        ui.setContent { MaterialExpressiveTheme { Organizer(model, null) {} } }
        ui.runOnIdle { model.refresh() }

        val newList = ui.onNodeWithText(host.getString(R.string.new_list))
        val newGroup = ui.onNodeWithContentDescription(host.getString(R.string.new_group))
        ui.waitUntil(10_000) { newList.isDisplayed() && newGroup.isDisplayed() }
        newGroup.performClick()
        val groupName = "Trip planning"
        val listName = "Packing"
        val field = ui.onNode(hasSetTextAction())
        field.performTextInput(groupName)
        field.performImeAction()

        val addChild = ui.onNodeWithContentDescription(host.getString(R.string.add_list_to_group, groupName))
        ui.waitUntil(10_000) { addChild.isDisplayed() }
        ui.onNodeWithText(groupName).assertIsDisplayed()
        newList.assertIsDisplayed()
        newGroup.assertIsDisplayed()
        addChild.performClick()
        field.performTextInput(listName)
        ui.onNodeWithText(host.getString(R.string.create)).performClick()

        val back = ui.onNodeWithContentDescription(host.getString(R.string.back))
        ui.waitUntil(10_000) { back.isDisplayed() }
        ui.onNodeWithText(listName).assertIsDisplayed()
        val saved = runBlocking { repository.load() }
        assertEquals(saved.groups.single { it.name == groupName }.id, saved.collections.single { it.name == listName }.groupId)
    }
}
