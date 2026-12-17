package com.univera.wintodo

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.univera.wintodo.shared.DavBinding
import com.univera.wintodo.shared.DavChoice
import com.univera.wintodo.shared.DavConflict
import com.univera.wintodo.shared.DavConflictVersion
import com.univera.wintodo.shared.DavParentRestore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class DavConflictReviewTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val phone = DavConflictVersion("Phone title", "Check draft", null, false, false, null, null,
        "2026-11-29", "parent", "Trip")

    @Test fun previewShowsBothVersionsAndRequiresASeparateExplicitDeleteDecision() {
        var applied: DavChoice? = null
        val issue = TaskConflict("test", DavBinding("tasks", "https://test.invalid/tasks/", "Errands"),
            DavConflict("item.ics", phone.title, 1, null, phone, null))
        ui.setContent { MaterialExpressiveTheme { DavConflictReview(issue, true, {}, { applied = it }) } }
        val keep = ui.activity.getString(R.string.dav_keep_version)
        val deleted = ui.activity.getString(R.string.dav_deleted_version)
        val delete = ui.activity.getString(R.string.dav_keep_deletion)
        ui.onNodeWithText(keep).assertIsNotEnabled()
        ui.onNodeWithText(phone.title, useUnmergedTree = true).assertExists()
        ui.onNodeWithText("Check draft", substring = true, useUnmergedTree = true).assertExists()
        ui.onNodeWithText("Trip", substring = true, useUnmergedTree = true).assertExists()
        ui.onNodeWithText(deleted).performScrollTo().performClick()
        ui.runOnIdle { assertNull(applied) }
        ui.onNodeWithText(delete).performClick()
        ui.runOnIdle { assertEquals(DavChoice.REMOTE, applied) }
    }

    @Test fun keepingAServerStepExplainsTheParentRestoreBeforeApplyingTheChoice() {
        var applied: DavChoice? = null
        val issue = TaskConflict("test", DavBinding("tasks", "https://test.invalid/tasks/", "Errands"),
            DavConflict("step.ics", phone.title, 1, "\"step\"", null, phone, DavParentRestore("parent", "parent.ics", 2, "\"root\"")))
        ui.setContent { MaterialExpressiveTheme { DavConflictReview(issue, true, {}, { applied = it }) } }
        ui.onNodeWithText(ui.activity.getString(R.string.dav_keep_step_parent, "Trip")).performScrollTo().assertExists()
        ui.onNodeWithText(ui.activity.getString(R.string.dav_on_server)).performScrollTo().performClick()
        ui.runOnIdle { assertNull(applied) }
        ui.onNodeWithText(ui.activity.getString(R.string.dav_keep_server)).performClick()
        ui.runOnIdle { assertEquals(DavChoice.REMOTE, applied) }
    }
}
