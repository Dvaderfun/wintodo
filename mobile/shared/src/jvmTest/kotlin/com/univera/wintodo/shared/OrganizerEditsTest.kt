package com.univera.wintodo.shared

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class OrganizerEditsTest {
    private fun database(test: suspend (String, TaskRepository) -> Unit) {
        val path = Files.createTempFile("wintodo-edits-", ".sqlite")
        try { runBlocking { test(path.toString(), TaskRepository(path.toString())) } } finally { Files.deleteIfExists(path) }
    }

    @Test fun emptyGroupAndNewListMembershipSurviveRestartWithoutMovingExistingLists() = database { path, repo ->
        val existing = repo.createList("Packing").collections.last()
        val group = repo.createGroup("Travel").groups.single()
        val empty = TaskRepository(path).load()
        assertEquals(group, empty.groups.single())
        assertTrue(empty.collections.none { it.groupId == group.id })

        val child = repo.createList(" Packing ", group.id).collections.last()
        assertNotEquals(existing.id, child.id)
        val reopened = TaskRepository(path).load()
        assertNull(reopened.collection(existing.id)!!.groupId)
        assertEquals(listOf(child), reopened.collections.filter { it.groupId == group.id })
        assertEquals("Packing", child.name)
        assertFailsWith<TaskStoreException> { repo.createList("Orphan", "missing-group") }
        assertEquals(reopened.collections, repo.load().collections)
    }

    @Test fun removingRenamedGroupKeepsListsTasksAndListUndo() = database { path, repo ->
        val group = repo.createGroup("Old name").groups.single()
        val list = repo.createList("Errands", group.id).collections.last()
        val archived = repo.createList("Later", group.id).collections.last()
        val task = repo.createTask(list.id, "Pick up keys").activeIn(list.id).single()
        assertEquals("Plans", repo.renameGroup(group.id, " Plans ").groups.single().name)
        val undo = repo.deleteList(archived.id).undoToken!!
        repo.removeGroup(group.id)
        val reopened = TaskRepository(path)
        val after = reopened.undoDelete(undo)
        assertTrue(after.groups.isEmpty())
        assertNull(after.collection(list.id)!!.groupId)
        assertNull(after.collection(archived.id)!!.groupId)
        assertEquals(task, after.task(task.id))
        assertFailsWith<TaskStoreException> { reopened.createList("Stale selection", group.id) }
    }

    @Test fun v6UpgradeKeepsExistingGroupsAndConnectedTasks() = database { path, repo ->
        val group = repo.createGroup("Work").groups.single()
        val id = repo.bindDavCollection("account", "https://dav.example.test/work/", "Projects")
        repo.configureList(id, "Projects", "", ListTone.DEFAULT, group.id, TaskSort.MANUAL, false, CompletedVisibility.DEFAULT)
        val task = repo.createTask(id, "Already on this device").activeIn(id).single()
        BundledSQLiteDriver().open(path).use { db ->
            // v7's only schema delta is the group tombstone; leave the populated v6 DAV tables in place.
            db.execSQL("ALTER TABLE list_groups DROP COLUMN removed")
            db.execSQL("DROP TABLE dav_publications")
            db.execSQL("PRAGMA user_version=6")
        }
        val upgraded = TaskRepository(path).load()
        assertEquals(listOf(group), upgraded.groups)
        assertEquals(group.id, upgraded.collection(id)!!.groupId)
        assertTrue(id in upgraded.syncedListIds)
        assertEquals(task, upgraded.task(task.id))
    }

    @Test fun v1UpgradeRetainsIdsNotesPreferencesOrderAndJournalAndBackfillsSearch() = database { path, repo ->
        // Frozen v1 shapes: never build this fixture with the current initializer.
        BundledSQLiteDriver().open(path).use { db ->
            listOf(
                "CREATE TABLE lists(uid TEXT PRIMARY KEY NOT NULL,name TEXT NOT NULL,is_default INTEGER NOT NULL DEFAULT 0)",
                "CREATE UNIQUE INDEX one_default_list ON lists(is_default) WHERE is_default=1",
                """CREATE TABLE tasks(uid TEXT PRIMARY KEY NOT NULL,list_uid TEXT NOT NULL REFERENCES lists(uid),title TEXT NOT NULL,
                    notes TEXT NOT NULL DEFAULT '',priority INTEGER NOT NULL DEFAULT 0,due_date TEXT,pinned_on TEXT,dismissed_on TEXT,
                    completed_at INTEGER,created_utc TEXT NOT NULL,modified_utc TEXT NOT NULL,sequence INTEGER NOT NULL DEFAULT 0)""",
                "CREATE INDEX tasks_list ON tasks(list_uid)",
                "CREATE TABLE settings(key TEXT PRIMARY KEY NOT NULL,value TEXT NOT NULL)",
                "CREATE TABLE change_log(id INTEGER PRIMARY KEY,entity TEXT NOT NULL,uid TEXT NOT NULL,operation TEXT NOT NULL,changed_utc TEXT NOT NULL)",
                "INSERT INTO lists VALUES('inbox','Tasks',1)",
                "INSERT INTO settings VALUES('appearance','DARK')",
                "INSERT INTO tasks(uid,list_uid,title,notes,priority,due_date,created_utc,modified_utc,sequence) VALUES('alpha','inbox','Call','Résumé',1,'2026-08-08','2026-08-01T12:00:00Z','2026-08-01T12:00:00Z',9)",
                "INSERT INTO tasks(uid,list_uid,title,created_utc,modified_utc) VALUES('bravo','inbox','Call','2026-08-02T12:00:00Z','2026-08-02T12:00:00Z')",
                "INSERT INTO change_log VALUES(33,'task','alpha','create','2026-08-01T12:00:00Z')",
                "PRAGMA user_version=1"
            ).forEach(db::execSQL)
        }
        val board = repo.load()
        assertEquals(listOf("bravo","alpha"), board.activeIn("inbox").map { it.id })
        assertEquals("2026-08-08", board.task("alpha")!!.dueDate)
        assertNull(board.task("alpha")!!.repeatRule)
        assertTrue(board.activeReminders().isEmpty())
        assertEquals(Appearance.DARK, board.appearance)
        assertEquals(listOf("alpha"), repo.searchTaskIds("resu"))
        BundledSQLiteDriver().open(path).use { db ->
            db.prepare("PRAGMA user_version").use { assertTrue(it.step()); assertEquals(8L, it.getLong(0)) }
            db.prepare("SELECT sequence FROM tasks WHERE uid='alpha'").use { assertTrue(it.step()); assertEquals(9L,it.getLong(0)) }
            db.prepare("SELECT id FROM change_log").use { assertTrue(it.step()); assertEquals(33L,it.getLong(0)); assertFalse(it.step()) }
        }
        assertEquals(board.activeIn("inbox"), TaskRepository(path).load().activeIn("inbox"))
    }

    @Test fun v4ListColorsRecoverFromHeadersWithoutUndoingExplicitColorEdits() = database { path, _ ->
        BundledSQLiteDriver().open(path).use { db ->
            // Frozen v4 columns used by the data-only migration.
            db.execSQL("CREATE TABLE lists(uid TEXT PRIMARY KEY,tone TEXT NOT NULL,calendar_header TEXT,deleted_batch TEXT)")
            db.execSQL("CREATE TABLE change_log(id INTEGER PRIMARY KEY,entity TEXT NOT NULL,uid TEXT NOT NULL)")
            db.execSQL("CREATE TABLE list_groups(uid TEXT PRIMARY KEY NOT NULL,name TEXT NOT NULL)")
            fun insert(id: String, tone: String, raw: String, deleted: String? = null) =
                db.write("INSERT INTO lists VALUES(?,?,?,?)") {
                    bindText(1,id); bindText(2,tone); bindText(3,raw); bindOptional(4,deleted)
                }
            val folded = "X-WINTODO-LIST-COLOR;X-ORIGIN=Desktop:GrA\r\n pHiTe\r\n"
            insert("recover", "DEFAULT", folded)
            insert("restore-later", "DEFAULT", "X-WINTODO-LIST-COLOR:Navy", "batch")
            insert("local-selection", "PLUM", "X-WINTODO-LIST-COLOR:Navy")
            insert("explicit-reset", "DEFAULT", "X-WINTODO-LIST-COLOR:Blue")
            insert("unknown", "DEFAULT", "X-WINTODO-LIST-COLOR:Ultraviolet")
            db.execSQL("PRAGMA user_version=4")
            db.initialize()
            db.initialize()
            val stored = db.prepare("SELECT uid,tone FROM lists").use { row ->
                buildMap { while (row.step()) put(row.getText(0),row.getText(1)) }
            }
            assertEquals(mapOf("recover" to "GRAPHITE", "restore-later" to "NAVY", "local-selection" to "PLUM",
                "explicit-reset" to "DEFAULT", "unknown" to "DEFAULT"), stored)
            db.prepare("SELECT calendar_header FROM lists WHERE uid='recover'").use { assertTrue(it.step()); assertEquals(folded,it.getText(0)) }
        }
    }

    @Test fun listColorModeIsLocalAndDoesNotReplaceSharedListColors() = database { path, repo ->
        val project = repo.createList("Studio").collections.single { !it.isDefault }
        repo.configureList(project.id, project.name, "", ListTone.TEAL, null, project.sort, false, project.visibility)
        fun journalSize() = BundledSQLiteDriver().open(path).use { db ->
            db.prepare("SELECT count(*) FROM change_log").use { it.step(); it.getLong(0) }
        }
        val before = journalSize()
        assertEquals(ListColorMode.LIST_COLORS, repo.load().listColorMode)
        repo.setListColorMode(ListColorMode.MATERIAL_YOU)
        val reopened = TaskRepository(path)
        assertEquals(ListColorMode.MATERIAL_YOU, reopened.load().listColorMode)
        assertEquals(ListTone.TEAL, reopened.load().collection(project.id)!!.tone)
        assertContains(reopened.exportCalendar(project.id), "X-WINTODO-LIST-COLOR:Teal\r\n")
        reopened.setListColorMode(ListColorMode.LIST_COLORS)
        assertEquals(ListColorMode.LIST_COLORS, repo.load().listColorMode)
        assertEquals(before, journalSize())
    }

    @Test fun captureUsesChosenOwnerAndSmartMetadataInOneWrite() = database { _, repo ->
        val board = repo.createList("Studio")
        val target = board.collections.last().id
        val defaults = board.captureDefaults(TaskViews.planned)
        assertEquals(board.collections.first().id, defaults.listId)
        assertEquals(board.today, defaults.dueDate)
        assertTrue(board.captureDefaults(TaskViews.important).important)
        assertTrue(board.captureDefaults(TaskViews.myDay).pinned)
        val next = repo.captureTask(target, "  Order paint  ", "Warm white", defaults.dueDate, true, true)
        val task = next.activeIn(TaskViews.myDay).single()
        assertEquals(task, next.activeIn(target).single())
        assertEquals(task, next.activeIn(TaskViews.important).single())
        assertEquals(task, next.activeIn(TaskViews.planned).single())
        assertEquals("Order paint", task.title)
        assertEquals("Warm white", task.notes)
        assertFailsWith<TaskStoreException> { repo.captureTask(target, "invalid", "", "2026-02-30", false, false) }
        assertEquals(1, repo.load().count(target))
    }

    @Test fun stepHitsReturnTheirParentAndMovesAndBatchUndoPreserveTheFamily() = database { path, repo ->
        val board = repo.createList("Weekend")
        val (source, dest) = board.collections.map { it.id }
        val root = repo.createTask(source,"Trip").activeIn(source).single()
        val a = repo.addStep(root.id,"Reserve tickets").steps(root.id).single()
        val b = repo.addStep(root.id,"Reserve bus").steps(root.id).last()
        assertEquals(1,repo.load().count(TaskViews.all))
        assertFailsWith<TaskStoreException> { repo.addStep(a.id,"Nested") }
        assertEquals(listOf(root.id),repo.searchTaskIds(" \"rese:* "))
        assertEquals(emptyList(),repo.searchTaskIds("-*:"))
        repo.renameStep(b.id,"Book café")
        assertEquals(listOf(root.id),repo.searchTaskIds("book cafe"))
        assertEquals(listOf(b.id,a.id),repo.reorderTask(b.id,false).steps(root.id).map { it.id })
        repo.setCompleted(b.id,true)
        val old = repo.deleteTasks(listOf(a.id)).undoToken!!
        val moved = repo.moveTasks(listOf(root.id),dest)
        assertEquals(dest,moved.steps(root.id).single().listId)
        assertTrue(moved.steps(root.id).single().isCompleted)
        val latest = repo.deleteList(dest).undoToken!!
        assertNull(repo.undoDelete(old).task(root.id))
        assertTrue(repo.searchTaskIds("book").isEmpty())
        val restored = TaskRepository(path).undoDelete(latest)
        assertEquals(dest,restored.task(root.id)!!.listId)
        assertEquals(listOf(b.id),restored.steps(root.id).map { it.id })
        assertNull(restored.task(a.id))
        assertNull(restored.undoToken)
        assertEquals(listOf(root.id),repo.searchTaskIds("cafe"))
        assertFailsWith<TaskStoreException> { repo.deleteList(source) }
        val removed = repo.deleteTasks(listOf(root.id,b.id))
        assertNull(removed.task(b.id))
        assertEquals(dest,repo.undoDelete(removed.undoToken!!).task(b.id)!!.listId)
    }

    @Test fun groupOrderingAndPerListViewsSurviveRestartAndInvalidBulkChangesRollBack() = database { path, repo ->
        val work = repo.createList("Work").collections.last()
        val other = repo.createList("Errands").collections.last()
        val group = repo.createGroup("Personal").groups.single()
        repo.configureList(work.id,"Studio","🎨",ListTone.PLUM,group.id,TaskSort.TITLE,false,CompletedVisibility.SHOW)
        repo.configureList(other.id,other.name,"",ListTone.DEFAULT,group.id,TaskSort.MANUAL,false,CompletedVisibility.HIDE)
        repo.reorderList(other.id,false)
        repo.createTask(work.id,"Amber")
        val board = repo.createTask(work.id,"Violet")
        val (a,b) = board.activeIn(work.id)
        assertEquals("Amber",a.title)
        assertFailsWith<TaskStoreException> { repo.completeTasks(listOf(a.id,"absent"),true) }
        assertFalse(repo.load().task(a.id)!!.isCompleted)
        repo.completeTasks(listOf(a.id,b.id),true)
        repo.setShowCompleted(false)
        repo.setCompletedCollapsed(work.id,true)
        repo.setFirstWeekday(7)
        val reopened = TaskRepository(path).load()
        assertEquals(listOf(other.id,work.id),reopened.collections.filter { it.groupId == group.id }.map { it.id })
        assertEquals("🎨",reopened.collection(work.id)!!.emoji)
        assertEquals(ListTone.PLUM,reopened.collection(work.id)!!.tone)
        assertEquals(2,reopened.completedIn(work.id).size)
        assertTrue(reopened.completedCollapsed(work.id))
        assertFalse(reopened.completedCollapsed(TaskViews.completed))
        assertEquals(7,reopened.firstWeekday)
        assertFalse(reopened.showsCompleted(other.id))
        assertFailsWith<TaskStoreException> { repo.moveTasks(listOf(a.id,b.id),"missing") }
        assertEquals(2,repo.load().completedIn(work.id).size)
    }
}
