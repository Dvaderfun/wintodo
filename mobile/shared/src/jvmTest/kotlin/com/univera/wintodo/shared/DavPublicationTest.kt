package com.univera.wintodo.shared

import kotlin.test.*

class DavPublicationTest : DavTestFixture() {
    private val owner = "acc_" + "3".repeat(32)
    private val endpoint = "https://cloud.invalid/dav/"
    private val canonical = DiscoveredDavCalendar(endpoint + owner + "/tasks/","Renamed on server")

    @Test fun populatedDefaultJoinsOnlyOnExplicitUploadAndKeepsTheRemoteCheckpointAndPrivateNamesake() = db { repo,path ->
        val sticky = repo.load().collections.single().id
        val local = repo.createTask(sticky,"Offline").activeIn(sticky).single()
        val step = repo.addStep(local.id,"Step").steps(local.id).single()
        val discard = repo.createTask(sticky,"Discard").activeIn(sticky).single { it.title == "Discard" }
        repo.deleteTasks(listOf(discard.id))
        val namesake = repo.createList("Tasks").collections.single { !it.isDefault }.id
        repo.createTask(namesake,"Private")
        val synced = repo.bindDavCollection("a",canonical.url,canonical.name)
        val peer = Peer()
        val remoteHref = canonical.url + "existing.ics"
        val etag = peer.edit(remoteHref,wire("peer","From peer"))
        DavSync(repo).sync(synced,peer)
        assertFalse(repo.reconcileCloudDefault("a",owner,endpoint))
        assertFalse(repo.reconcileCloudDefault("a",owner,endpoint,namesake))
        assertTrue(repo.reconcileCloudDefault("a",owner,endpoint,sticky))
        val reopened = TaskRepository(path)
        val board = reopened.load()
        assertEquals(synced,board.collections.single { it.isDefault }.id)
        assertFalse(board.collections.any { it.id == sticky })
        assertEquals("Private",board.activeIn(namesake).single().title)
        assertEquals(local.id,board.steps(local.id).single { it.id == step.id }.parentId)
        val capture = reopened.createTask(TaskViews.all,"New capture").activeIn(synced).single { it.title == "New capture" }
        val result = DavSync(reopened).sync(synced,peer)
        assertTrue(result.conflicts.isEmpty())
        assertEquals(etag,peer.rows.getValue(remoteHref).etag)
        assertEquals(setOf("peer",local.id,step.id,capture.id),peer.rows.values.map { row ->
            row.body.lineSequence().single { it.startsWith("UID:") }.substringAfter("UID:").trim()
        }.toSet())
    }

    @Test fun publishedStickyAndCanonicalShareOnePinnedViewWithSeparateCalendarsAndCanonicalQuickCapture() = db { repo,path ->
        val sticky = repo.load().collections.single().id
        val task = repo.createTask(sticky,"Already shared").activeIn(sticky).single()
        val intent = repo.reserveDavPublication("a",endpoint + owner + "/",sticky)
        repo.finishDavPublication(intent)
        val synced = repo.bindDavCollection("a",canonical.url,canonical.name)
        assertTrue(repo.reconcileCloudDefault("a",owner,endpoint))
        val reopened = TaskRepository(path)
        assertFalse(reopened.reconcileCloudDefault("a",owner,endpoint))
        assertEquals(synced,reopened.load().navigationCollections.single().id)
        assertEquals(setOf(sticky),reopened.cloudDefaultGrouping("a",owner,endpoint))
        assertEquals(1,reopened.load().count(synced))
        assertEquals(task.id,reopened.load().activeIn(synced).single().id)
        assertEquals(intent.href,reopened.davCollections("a").single { it.listId == sticky }.href)
        assertEquals(sticky,reopened.load().task(task.id)?.listId)
        val originDay = reopened.createTask(TaskViews.myDay,"Day from original device").activeIn(TaskViews.myDay).single()
        assertEquals(synced,originDay.listId)
        val oldCalendar = Peer()
        val cloudCalendar = Peer()
        assertEquals(1,DavSync(reopened).sync(sticky,oldCalendar).uploaded)
        assertEquals(1,DavSync(reopened).sync(synced,cloudCalendar).uploaded)
        db { fresh,_ ->
            assertTrue(fresh.bindPristineCloudDefault("a",owner,endpoint,listOf(canonical,DiscoveredDavCalendar(intent.href,"Tasks"))))
            val inbox = fresh.load().collections.single { it.isDefault }.id
            val old = fresh.bindDavCollection("a",intent.href,"Tasks")
            assertEquals(1,DavSync(fresh).sync(old,oldCalendar).downloaded)
            assertEquals(1,DavSync(fresh).sync(inbox,cloudCalendar).downloaded)
            assertEquals(originDay.id,fresh.load().activeIn(TaskViews.myDay).single().id)
            assertEquals(old,fresh.load().task(task.id)?.listId)
            assertEquals(2,fresh.load().navigationCollections.size)
            assertTrue(fresh.setCloudDefaultInclusion("a",owner,endpoint,old,true))
            assertEquals(listOf(inbox),fresh.load().navigationCollections.map { it.id })
            assertEquals(setOf(task.id,originDay.id),fresh.load().activeIn(inbox).map { it.id }.toSet())
            assertEquals(2,fresh.load().count(inbox))
            assertEquals(1,fresh.load().countInCollection(inbox))
            val peerDay = fresh.createTask(TaskViews.myDay,"Day from fresh device").activeIn(inbox).single { it.title == "Day from fresh device" }
            assertEquals(1,DavSync(fresh).sync(inbox,cloudCalendar).uploaded)
            assertEquals(1,DavSync(reopened).sync(synced,cloudCalendar).downloaded)
            assertEquals(setOf(originDay.id,peerDay.id),reopened.load().activeIn(TaskViews.myDay).map { it.id }.toSet())
            fresh.setCompleted(task.id,true)
            assertEquals(task.id,fresh.load().completedIn(inbox).single().id)
            assertEquals(1,DavSync(fresh).sync(old,oldCalendar).uploaded)
            assertEquals(1,DavSync(reopened).sync(sticky,oldCalendar).downloaded)
            assertEquals(sticky,reopened.load().completedIn(synced).single().listId)
            assertTrue(fresh.setCloudDefaultInclusion("a",owner,endpoint,old,false))
            assertTrue(fresh.load().completedIn(inbox).isEmpty())
            assertEquals(setOf(inbox,old),fresh.load().navigationCollections.map { it.id }.toSet())
        }
    }

    @Test fun groupingRequiresConnectedCanonicalAndExactLiveBindingInTheSameAccount() = db { repo,path ->
        val local = repo.createList("Tasks").collections.last().id
        val remote = repo.bindDavCollection("a",endpoint + owner + "/custom/","Tasks")
        val other = repo.bindDavCollection("b",endpoint + owner + "/other/","Tasks")
        val canonicalId = repo.bindDavCollection("a",canonical.url,canonical.name)
        assertNull(repo.cloudDefaultGrouping("a",owner,endpoint))
        assertFalse(repo.setCloudDefaultInclusion("a",owner,endpoint,remote,true))
        assertTrue(repo.reconcileCloudDefault("a",owner,endpoint))
        for (invalid in listOf(local,other,canonicalId)) assertFalse(repo.setCloudDefaultInclusion("a",owner,endpoint,invalid,true))
        assertTrue(repo.setCloudDefaultInclusion("a",owner,endpoint,remote,true))
        val reopened = TaskRepository(path)
        assertEquals(setOf(remote),reopened.cloudDefaultGrouping("a",owner,endpoint))
        assertTrue(reopened.load().navigationCollections.any { it.id == local })
        reopened.unbindDavAccount("a")
        assertNull(reopened.cloudDefaultGrouping("a",owner,endpoint))
        assertFalse(reopened.setCloudDefaultInclusion("a",owner,endpoint,remote,true))
        assertTrue(reopened.load().navigationCollections.any { it.id == remote })
        reopened.bindDavCollection("a",canonical.url,canonical.name)
        assertTrue(reopened.cloudDefaultGrouping("a",owner,endpoint)!!.isEmpty())
        reopened.bindDavCollection("a",endpoint + owner + "/custom/","Tasks")
        assertEquals(setOf(remote),reopened.cloudDefaultGrouping("a",owner,endpoint))
    }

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
