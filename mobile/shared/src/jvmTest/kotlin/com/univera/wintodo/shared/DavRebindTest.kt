package com.univera.wintodo.shared

import kotlin.test.*

class DavRebindTest : DavTestFixture() {
    @Test fun deletingLocalCopyAndReconnectingSameCalendarRecoversFamilyWithoutUploadingDeletes() = db { repo, path ->
        val list = repo.bindDavCollection("account", folder, "Trip")
        val peer = Peer()
        val root = folder + "task.ics"
        val child = folder + "note.ics"
        peer.edit(child, wire("step", "Buy tickets", "task"))
        peer.edit(root, wire("task", "Pack a bag", extra = "X-PRESERVE:value"))
        assertEquals(2, DavSync(repo).sync(list, peer).downloaded)
        repo.unbindDavAccount("account")
        val removed = repo.deleteList(list)
        assertNull(removed.task("task"))
        assertNull(removed.collection(list))
        peer.edit(child, wire("step", "Bring tickets", "task"))
        val expected = peer.rows.toMap()

        val reopened = TaskRepository(path)
        assertEquals(list, reopened.bindDavCollection("account", folder, "Trip"))
        val result = DavSync(reopened).sync(list, peer)
        assertEquals(DavSyncResult(0, 1, emptyList(), 0), result)
        val board = reopened.load()
        assertEquals("task", board.activeIn(list).single().id)
        assertEquals("Bring tickets", board.steps("task").single().title)
        assertNull(board.undoToken)
        assertEquals(expected, peer.rows)
        assertEquals(DavSyncResult(0, 0, emptyList(), 0), DavSync(reopened).sync(list, peer))
    }

    @Test fun reselectKeepsPreviouslyEditedAndExplicitlyDeletedResourcesButDoesNotPublishDiscardedLocalTask() = db { repo, path ->
        val list = repo.bindDavCollection("account", folder, "Trip")
        val peer = Peer()
        val kept = folder + "kept.ics"
        val gone = folder + "gone.ics"
        peer.edit(kept, wire("kept", "Original"))
        peer.edit(gone, wire("gone", "Obsolete"))
        DavSync(repo).sync(list, peer)
        repo.unbindDavAccount("account")
        repo.setTitle("kept", "Offline edit")
        repo.deleteTasks(listOf("gone"))
        val unpublished = repo.createTask(list, "Private draft").activeIn(list).single { it.id != "kept" }
        val removal = repo.deleteList(list).undoToken!!

        val reopened = TaskRepository(path)
        reopened.bindDavCollection("account", folder, "Trip")
        val result = DavSync(reopened).sync(list, peer)
        assertEquals(DavSyncResult(2, 0, emptyList(), 0), result)
        assertEquals(setOf(kept), peer.rows.keys)
        assertContains(peer.rows.getValue(kept).body, "SUMMARY:Offline edit")
        assertNull(reopened.load().task(unpublished.id))
        // Undo is a separate explicit action and only recovers the previously unpublished member.
        assertEquals(unpublished.id, reopened.undoDelete(removal).task(unpublished.id)?.id)
        assertNull(reopened.load().task("gone"))
        assertEquals(1, DavSync(reopened).sync(list, peer).uploaded)
        assertEquals(2, peer.rows.size)
    }

    @Test fun aForeignAccountOrADifferentCalendarCannotClaimAHiddenUid() = db { repo, _ ->
        val list = repo.bindDavCollection("one", folder, "Original")
        val peer = Peer().apply { edit(folder + "task.ics", wire("owned", "Original")) }
        DavSync(repo).sync(list, peer)
        repo.unbindDavAccount("one")
        repo.deleteList(list)
        for ((account, url) in listOf("two" to folder, "one" to (folder + "other/"))) {
            val foreign = repo.bindDavCollection(account, url, "Other")
            val other = Peer().apply { edit(url + "task.ics", wire("owned", "Different owner's copy")) }
            assertEquals(DavSyncResult(0, 0, emptyList(), 1), DavSync(repo).sync(foreign, other))
            assertTrue(repo.load().activeIn(foreign).isEmpty())
        }
        assertEquals(list, repo.bindDavCollection("one", folder, "Original"))
        assertEquals(DavSyncResult(0, 0, emptyList(), 0), DavSync(repo).sync(list, peer))
        assertEquals("Original", repo.load().task("owned")?.title)
    }

    @Test fun undoingDetachedListDeletionLeavesCleanRevisionsAndUnpublishedWorkIntact() = db { repo, _ ->
        val list = repo.bindDavCollection("account", folder, "Trip")
        val peer = Peer().apply { edit(folder + "task.ics", wire("task", "On server")) }
        DavSync(repo).sync(list, peer)
        repo.unbindDavAccount("account")
        val localStep = repo.addStep("task", "New step").steps("task").single()
        val token = repo.deleteList(list).undoToken!!
        val restored = repo.undoDelete(token)
        assertEquals(localStep.id, restored.steps("task").single().id)
        assertTrue(restored.syncedListIds.isEmpty())
        repo.bindDavCollection("account", folder, "Trip")
        assertEquals(DavSyncResult(1, 0, emptyList(), 0), DavSync(repo).sync(list, peer))
        assertEquals("\"v1\"", peer.rows.getValue(folder + "task.ics").etag)
    }

    @Test fun undoAfterReselectDoesNotUploadUnpublishedStepWhenItsServerParentWasRemoved() = db { repo, _ ->
        val list = repo.bindDavCollection("account", folder, "Trip")
        val peer = Peer().apply { edit(folder + "task.ics", wire("task", "On server")) }
        DavSync(repo).sync(list, peer)
        repo.unbindDavAccount("account")
        val step = repo.addStep("task", "Unpublished").steps("task").single()
        val token = repo.deleteList(list).undoToken!!
        peer.rows.clear()
        repo.bindDavCollection("account", folder, "Trip")
        assertEquals(1, DavSync(repo).sync(list, peer).downloaded)
        assertFailsWith<TaskStoreException> { repo.undoDelete(token) }
        assertEquals(token, repo.load().undoToken)
        assertNull(repo.load().task(step.id))
        assertEquals(0, DavSync(repo).sync(list, peer).uploaded)
        assertTrue(peer.rows.isEmpty())
    }

    @Test fun aPreviouslyPurgedV6BindingDoesNotAuthorizeAdoptionByUidOrListName() = db { repo, path ->
        val list = repo.bindDavCollection("account", folder, "Trip")
        val peer = Peer().apply { edit(folder + "task.ics", wire("task", "On server")) }
        DavSync(repo).sync(list, peer)
        repo.unbindDavAccount("account")
        // The old local deletion removed this row (and all resource hrefs and ETags by cascade)
        // before tombstoning the list and its members. A newer build cannot reconstruct its owner.
        repo.access { _, _, _ -> write("DELETE FROM dav_bindings WHERE list_uid=?") { bindText(1,list) } }
        val token = repo.deleteList(list).undoToken!!
        val reopened = TaskRepository(path)
        val newList = reopened.bindDavCollection("account", folder, "Trip")
        assertNotEquals(list, newList)
        val expected = peer.rows.toMap()
        assertEquals(DavSyncResult(0, 0, emptyList(), 1), DavSync(reopened).sync(newList, peer))
        assertNull(reopened.load().task("task"))
        assertEquals(list, reopened.undoDelete(token).task("task")?.listId)
        assertEquals(DavSyncResult(0, 0, emptyList(), 1), DavSync(reopened).sync(newList, peer))
        assertEquals(expected, peer.rows)
    }

    @Test fun restoringASubsetOfCredentialsDetachesOnlyMissingAccountsAndNeverAutoSubscribes() = db { repo, _ ->
        val stillConnected = repo.bindDavCollection("one", folder, "Retained")
        val alreadyPaused = repo.bindDavCollection("one", folder + "extra/", "Paused")
        repo.unbindDavAccount("one")
        repo.bindDavCollection("one", folder, "Retained")
        val transferred = repo.bindDavCollection("two", folder, "Restored offline")
        val local = repo.createTask(transferred, "On this phone").activeIn(transferred).single()
        assertTrue(repo.detachDavAccountsMissingFromVault(setOf("one")))
        assertEquals(setOf(stillConnected), repo.load().syncedListIds)
        assertEquals(local.id, repo.load().activeIn(transferred).single().id)
        assertFalse(repo.detachDavAccountsMissingFromVault(setOf("one", "two")))
        assertEquals(setOf(stillConnected), repo.load().syncedListIds)
        assertEquals(transferred, repo.bindDavCollection("two", folder, "Restored offline"))
        assertFalse(alreadyPaused in repo.load().syncedListIds)
    }
}
