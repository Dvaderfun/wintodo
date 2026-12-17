package com.univera.wintodo.shared

import kotlin.test.*

class DavCloudDiscoveryTest : DavTestFixture() {
    private val home = "https://cloud.invalid/dav/acc_" + "a".repeat(32) + "/"
    private fun remote(key: String) = DiscoveredDavCalendar(home + key + "/","Tasks","sync:r1")

    @Test fun newCalendarsDownloadAfterRestartWithoutRevivingDeclinedPausedDeletedOrPendingLists() = db { repo, path ->
        val (active,paused,deleted,declined,new) = listOf("active","paused","deleted","declined","new").map(::remote)
        val local = repo.createList("Tasks").collections.single { !it.isDefault }.id
        repo.createTask(local,"Private")
        val pending = repo.reserveDavPublication("account",home,local)
        val offers = listOf(active,paused,deleted,declined)
        val ids = offers.take(3).associate { it.url to repo.bindDavCollection("account",it.url,it.name) }
        repo.recordCloudListReview("account",offers.map { it.url }.toSet(),ids.keys)
        repo.unbindDavAccount("account")
        repo.deleteList(ids.getValue(deleted.url))
        val reopened = TaskRepository(path)
        val remoteNow = offers + new + DiscoveredDavCalendar(pending.href,pending.name)
        assertTrue(reopened.adoptNewCloudCalendars("account",home,remoteNow).isEmpty())
        reopened.bindDavCollection("account",active.url,active.name)
        val added = reopened.adoptNewCloudCalendars("account",home,remoteNow).single()
        assertEquals(new.url,added.href)
        assertNotEquals(local,added.listId)
        assertTrue(reopened.adoptNewCloudCalendars("account",home,remoteNow).isEmpty())
        assertEquals(setOf(active.url,new.url),reopened.davCollections("account").map { it.href }.toSet())
        assertEquals("Private",reopened.load().activeIn(local).single().title)
        assertTrue(reopened.dirtyDavLists().isEmpty())
        assertEquals(pending,reopened.pendingDavPublications("account",home).single())
    }

    @Test fun upgradePreservesUnrecordedChoicesButAcceptsALaterPeerPublication() = db { repo,path ->
        val existing = remote("previously-skipped")
        val new = remote("published-after-upgrade")
        val active = remote("active")
        repo.bindDavCollection("account",active.url,active.name)
        assertTrue(repo.adoptNewCloudCalendars("account",home,listOf(active,existing)).isEmpty())
        val next = TaskRepository(path)
        assertEquals(new.url,next.adoptNewCloudCalendars("account",home,listOf(active,existing,new)).single().href)
    }

    @Test fun remotelyDeletedCollectionRemovesCleanListAndPreservesDirtyList() = db { repo, _ ->
        val clean = remote("clean")
        val dirty = remote("dirty")
        val cleanId = repo.bindDavCollection("account", clean.url, "Clean")
        val dirtyId = repo.bindDavCollection("account", dirty.url, "Dirty")
        repo.createTask(dirtyId, "Keep offline edit")

        assertTrue(repo.reconcileRemotelyDeletedCollection("account", cleanId, clean.url))
        assertTrue(repo.reconcileRemotelyDeletedCollection("account", dirtyId, dirty.url))

        val board = repo.load()
        assertFalse(board.collections.any { it.id == cleanId })
        assertTrue(board.collections.any { it.id == dirtyId })
        assertEquals("Keep offline edit", board.activeIn(dirtyId).single().title)
        assertTrue(repo.davCollections("account").isEmpty())
    }
}
