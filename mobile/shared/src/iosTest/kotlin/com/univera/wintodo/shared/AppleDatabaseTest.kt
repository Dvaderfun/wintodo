package com.univera.wintodo.shared

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory

class AppleDatabaseTest {
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun bundledDriverReopensTheSameTaskOnApple() = runBlocking {
        val path = NSTemporaryDirectory() + "/wintodo-" + Uuid.random() + ".sqlite"
        try {
            val first = TaskRepository(path)
            val task = first.createTask(TaskViews.important, "Collect tickets").activeIn(TaskViews.important).single()
            first.addStep(task.id, "Reserve train")
            assertEquals(listOf(task.id),first.searchTaskIds("train"))
            first.setCompleted(task.id, true)
            val reopened = TaskRepository(path).load().completedIn(TaskViews.completed).single()
            assertEquals(task.id, reopened.id)
            assertTrue(reopened.isImportant)
            assertTrue(first.exportCalendar(task.listId).contains("RELATED-TO;RELTYPE=PARENT:" + task.id))
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(path, error = null)
        }
    }
}
