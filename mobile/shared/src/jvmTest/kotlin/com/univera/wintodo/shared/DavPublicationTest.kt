package com.univera.wintodo.shared

import kotlin.test.*

class DavPublicationTest : DavTestFixture() {
    private val owner = "acc_" + "3".repeat(32)
    private val endpoint = "https://cloud.invalid/dav/"
    private val canonical = DiscoveredDavCalendar(endpoint + owner + "/tasks/","Renamed on server")

    @Test fun onlyTheCanonicalManagedCalendarCanUseThePristineDefaultAndFutureQuickCaptures() = db { repo, path ->
        val defaultId = repo.load().collections.single().id
        assertFalse(repo.bindPristineCloudDefault("a",owner,endpoint,listOf(DiscoveredDavCalendar(endpoint + owner + "/other/","Tasks"))))
        assertFalse(repo.bindPristineCloudDefault("a",owner,endpoint,listOf(DiscoveredDavCalendar(endpoint + "another/tasks/","Tasks"))))
        assertTrue(repo.bindPristineCloudDefault("a",owner,endpoint,listOf(canonical)))
        val reopened = TaskRepository(path)
        assertEquals(defaultId,reopened.bindDavCollection("a",canonical.url,canonical.name))
        assertEquals(1,reopened.load().collections.size)
        val captured = reopened.createTask(TaskViews.all,"First quick capture").activeIn(defaultId).single()
        val peer = Peer()
        assertEquals(1,DavSync(reopened).sync(defaultId,peer).uploaded)
        assertContains(peer.rows.values.single().body,"UID:${captured.id}")
    }

    @Test fun anyExistingWorkIncludingAnEditDuringDiscoveryRequiresExplicitUploadConsent() {
        val edits: List<suspend (TaskRepository) -> Unit> = listOf(
            { it.createTask(TaskViews.all,"Captured while waiting for discovery") },
            { r -> val other = r.createList("Private").collections.last().id; r.createTask(other,"Secret") },
            { it.createList("A deliberately empty list") },
            { it.createGroup("An existing organizer") },
            { r -> val t = r.createTask(TaskViews.all,"Discarded").collections.first().id
                r.deleteTasks(listOf(r.load().activeIn(t).single().id)) },
            { r -> r.bindDavCollection("old",folder,"Already linked"); r.unbindDavAccount("old") },
            { r -> r.reserveDavPublication("old",folder,r.load().collections.single().id) },
        )
        for (edit in edits) db { repo, _ ->
            val selectedBeforeNetwork = listOf(canonical)
            edit(repo)
            assertFalse(repo.bindPristineCloudDefault("a",owner,endpoint,selectedBeforeNetwork))
            assertTrue(repo.davCollections("a").isEmpty())
        }
    }

    @Test fun publishOneOfTwoSameNameListsWithoutChangingTaskOrStepIdentityAfterRestart() = db { repo, path ->
        val one = repo.createList("Trip").collections.last().id
        val two = repo.createList("Trip").collections.last().id
        val task = repo.createTask(one,"Pack").activeIn(one).single()
        val step = repo.addStep(task.id,"Bring map").steps(task.id).single()
        repo.createTask(two,"Surprise gift")
        repo.createTask(TaskViews.all,"Private capture")
        val downloaded = repo.bindDavCollection("a",folder + "existing/","Trip")
        assertTrue(repo.publishableDavLists().none { it.id == downloaded })
        assertEquals(1L,repo.publishableDavLists().single { it.id == one }.taskCount)
        val first = repo.reserveDavPublication("a",folder,one)
        val restarted = TaskRepository(path)
        assertEquals(first,restarted.reserveDavPublication("a",folder,one))
        assertEquals(listOf(downloaded),restarted.davCollections("a").map { it.listId })
        assertEquals(one,restarted.finishDavPublication(first))
        assertTrue(restarted.pendingDavPublications("a",folder).isEmpty())
        val peer = Peer()
        assertEquals(2,DavSync(restarted).sync(one,peer).uploaded)
        assertEquals(0,DavSync(restarted).sync(one,peer).uploaded)
        assertTrue(peer.rows.keys.all { it.startsWith(first.href) })
        val bodies = peer.rows.values.joinToString { it.body }
        assertContains(bodies,"UID:${task.id}"); assertContains(bodies,"UID:${step.id}")
        assertContains(bodies,"RELATED-TO;RELTYPE=PARENT:${task.id}")
        assertFalse("Surprise gift" in bodies || "Private capture" in bodies)
        assertTrue(restarted.publishableDavLists().any { it.id == two })
        restarted.unbindDavAccount("a")
        assertTrue(restarted.publishableDavLists().none { it.id == one || it.id == downloaded })
    }

    @Test fun newEmptyServerListLeavesTheExistingDefaultAndItsTasksPrivate() = db { repo, path ->
        val privateList = repo.createTask(TaskViews.all,"Local only").collections.first().id
        val reserved = repo.reserveDavPublication("a",folder,"")
        assertTrue(repo.davCollections("a").isEmpty())
        val restarted = TaskRepository(path)
        val listed = restarted.finishDavPublication(restarted.reserveDavPublication("a",folder,""))
        assertNotEquals(privateList,listed)
        assertEquals(reserved.href,restarted.davCollections("a").single().href)
        assertEquals(0,DavSync(restarted).sync(listed,Peer()).uploaded)
        assertEquals("Local only",restarted.load().activeIn(privateList).single().title)
    }

    @Test fun oldImportedRowsUploadWithoutInventingASequenceOrDroppingTheirCalendarHeader() = db { repo, _ ->
        val imported = wire("trip-id","Tickets",extra="X-UNKNOWN:keep")
        val list = repo.importCalendar(imported,"Travel").collections.last().id
        repo.access { _, _, _ -> write("DELETE FROM change_log WHERE entity='task' AND uid='trip-id'") }
        repo.finishDavPublication(repo.reserveDavPublication("a",folder,list))
        val peer = Peer()
        assertEquals(1,DavSync(repo).sync(list,peer).uploaded)
        val body = peer.rows.values.single().body
        assertContains(body,"X-HEADER:preserve\r\nBEGIN:VTODO")
        assertContains(body,"SEQUENCE:3\r\n")
        assertContains(body,"X-UNKNOWN:keep\r\n")
    }

    @Test fun abandoningAnUnverifiedAddressCannotBindAnyTaskOrCancelALaterRetry() = db { repo, _ ->
        val privateList = repo.createList("Private").collections.last().id
        val old = repo.reserveDavPublication("a",folder,privateList)
        repo.abandonDavPublication(old)
        val retry = repo.reserveDavPublication("a",folder,privateList)
        repo.abandonDavPublication(old)
        assertNotEquals(old.href,retry.href)
        assertEquals(listOf(retry),repo.pendingDavPublications("a",folder))
        assertTrue(repo.davCollections("a").isEmpty())
    }
}
