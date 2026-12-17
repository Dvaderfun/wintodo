package com.univera.wintodo.shared

import kotlin.test.*

class DavSyncTest : DavTestFixture() {
    @Test fun twoClientsShareOnlySelectedCollectionWithOfflineRestartAndDesktopStepResources() = db { a, path ->
        val peer = Peer()
        val first = a.bindDavCollection("account",folder,"Trip")
        a.createTask(TaskViews.all,"Never publish this")
        val foreign = a.createList("Private").collections.last().id
        a.createTask(foreign,"Never publish this either")
        val task = a.createTask(first,"Buy tickets").activeIn(first).single()
        val step = a.addStep(task.id,"Check times").steps(task.id).single()
        val restarted = TaskRepository(path)
        assertEquals(first,restarted.bindDavCollection("account",folder,"Trip"))
        val pushed = DavSync(restarted).sync(first,peer)
        assertEquals(2,pushed.uploaded)
        assertEquals(2,peer.rows.size)
        val bodies = peer.rows.values.map(DavObject::body)
        assertTrue(bodies.all { "STATUS:NEEDS-ACTION\r\n" in it && "PERCENT-COMPLETE:0\r\n" in it })
        assertTrue(bodies.any { "UID:${step.id}" in it && "RELATED-TO;RELTYPE=PARENT:${task.id}" in it })
        assertTrue(bodies.none { "Never publish" in it })
        db { b, _ ->
            val second = b.bindDavCollection("account",folder,"Trip")
            // Slotted order is deliberately child first, as allowed for a WebDAV REPORT.
            val reversed = peer.rows.entries.map { it.key to it.value }.reversed()
            peer.rows.clear(); peer.rows.putAll(reversed)
            val received = DavSync(b).sync(second,peer)
            assertEquals(0,received.skipped)
            assertEquals(step.id,b.load().steps(task.id).single().id)
            b.setCompleted(task.id,true)
            assertEquals(1,DavSync(b).sync(second,peer).uploaded)
            val completedBody = peer.rows.values.single { "UID:${task.id}\r\n" in it.body }.body
            assertContains(completedBody,"STATUS:COMPLETED\r\n")
            assertContains(completedBody,"\r\nCOMPLETED:")
            assertContains(completedBody,"PERCENT-COMPLETE:100\r\n")
            assertEquals(1,DavSync(restarted).sync(first,peer).downloaded)
            assertEquals(task.id,restarted.load().completedIn(first).single().id)
        }
    }

    @Test fun conditionalConflictRequiresFreshChoiceAndPreservesOpaquePropertiesAndHeader() = db { repo, _ ->
        val peer = Peer()
        val href = folder + "vendor-name.ics"
        val original = wire("id","Old",extra="X-FOREIGN;VALUE=TEXT:preserve\r\n  folded")
        peer.edit(href,original)
        val list = repo.bindDavCollection("acct",folder,"Selected")
        val engine = DavSync(repo)
        engine.sync(list,peer)
        repo.setTitle("id","My edit")
        peer.edit(href,original.replace("SUMMARY:Old","SUMMARY:Their edit"))
        val stale = engine.sync(list,peer).conflicts.single()
        assertEquals("My edit",stale.localVersion?.title)
        assertEquals("Their edit",stale.remoteVersion?.title)
        assertEquals("My edit",repo.load().task("id")!!.title)
        assertContains(peer.rows.getValue(href).body,"SUMMARY:Their edit")
        repo.setTitle("id","Newest local")
        assertFailsWith<DavPreconditionFailed> { engine.resolve(list,peer,stale,DavChoice.LOCAL) }
        val second = engine.sync(list,peer).conflicts.single()
        peer.edit(href,original.replace("SUMMARY:Old","SUMMARY:Newest remote"))
        assertFailsWith<DavPreconditionFailed> { engine.resolve(list,peer,second,DavChoice.REMOTE) }
        val fresh = engine.sync(list,peer).conflicts.single()
        engine.resolve(list,peer,fresh,DavChoice.LOCAL)
        assertContains(peer.rows.getValue(href).body,"SUMMARY:Newest local")
        assertContains(peer.rows.getValue(href).body,"X-HEADER:preserve")
        assertContains(peer.rows.getValue(href).body,"X-FOREIGN;VALUE=TEXT:preserve\r\n  folded")
        repo.setTitle("id","Rejected local")
        peer.edit(href,original.replace("SUMMARY:Old","SUMMARY:Accept remote"))
        engine.resolve(list,peer,engine.sync(list,peer).conflicts.single(),DavChoice.REMOTE)
        assertEquals("Accept remote",repo.load().task("id")!!.title)
        assertEquals(0,engine.sync(list,peer).uploaded)

        repo.deleteTasks(listOf("id"))
        peer.edit(href,original.replace("SUMMARY:Old","SUMMARY:New task\r\nDESCRIPTION:Keep the note"))
        val deletedHere = engine.sync(list,peer).conflicts.single()
        assertNull(deletedHere.localVersion)
        assertEquals("Keep the note",deletedHere.remoteVersion?.notes)
        engine.resolve(list,peer,deletedHere,DavChoice.REMOTE)
        repo.setTitle("id","Rescue my task"); peer.rows.clear()
        val deletedThere = engine.sync(list,peer).conflicts.single()
        assertEquals("Rescue my task",deletedThere.localVersion?.title)
        assertNull(deletedThere.remoteVersion)
    }

    @Test fun lostCreateResponseIsRecognizedAfterRestartWithoutAcknowledgingNextOfflineEdit() = db { repo, path ->
        val peer = Peer()
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val task = repo.createTask(list,"First version").activeIn(list).single()
        peer.afterPut = {
            val saved = peer.rows.values.single()
            val uidLine = "UID:${task.id}\r\n"
            val reordered = saved.body.replace(uidLine,"").replace("END:VTODO",uidLine + "END:VTODO")
            assertNotEquals(saved.body,reordered)
            peer.edit(saved.href,reordered)
            repo.setTitle(task.id,"Edited while saving")
            error("connection lost after commit")
        }
        assertFailsWith<IllegalStateException> { DavSync(repo).sync(list,peer) }
        assertEquals(1,peer.rows.size)
        peer.afterPut = {}
        val restart = TaskRepository(path)
        val next = DavSync(restart).sync(list,peer)
        assertTrue(next.conflicts.isEmpty()); assertEquals(1,next.uploaded)
        assertContains(peer.rows.values.single().body,"SUMMARY:Edited while saving")
        assertEquals(0,DavSync(restart).sync(list,peer).uploaded)
        assertNotNull(peer.lastSnapshot?.token)
        repo.deleteTasks(listOf(task.id))
        assertEquals(1,DavSync(repo).sync(list,peer).uploaded)
        assertTrue(peer.rows.isEmpty())
        val token = assertNotNull(repo.load().undoToken)
        repo.undoDelete(token)
        assertEquals(1,DavSync(repo).sync(list,peer).uploaded)
        assertContains(peer.rows.values.single().body,"UID:${task.id}")
    }

    @Test fun unsupportedAndForeignUidNeverReplaceAnExistingTaskOrWriteBack() = db { repo, _ ->
        val local = repo.createTask(TaskViews.all,"Keep private").activeIn(TaskViews.all).single()
        val list = repo.bindDavCollection("acct",folder,"Online")
        val peer = Peer()
        peer.edit(folder+"foreign.ics",wire(local.id,"Collision"))
        peer.edit(folder+"unsupported.ics",wire("attachment","Keep attachment",extra="ATTACH:https://test.invalid/a"))
        val before = peer.rows.toMap()
        val result = DavSync(repo).sync(list,peer)
        assertEquals(2,result.skipped); assertEquals(0,result.uploaded)
        assertEquals("Keep private",repo.load().task(local.id)!!.title)
        assertTrue(repo.load().activeIn(list).isEmpty()); assertEquals(before,peer.rows)
    }

    @Test fun aRecoveredUpdateRetainsTheServersRawOpaqueFieldsForTheNextEdit() = db { repo, path ->
        val peer = Peer()
        val href = folder + "task.ics"
        val list = repo.bindDavCollection("account",folder,"Trip")
        peer.edit(href,wire("id","Original",extra = "X-VENDOR;X-MODE=kept:raw value"))
        DavSync(repo).sync(list,peer)
        repo.setTitle("id","Submitted")
        val folded = "X-VENDOR;X-MODE=kept:raw\r\n  value"
        peer.afterPut = {
            val written = peer.rows.getValue(href).body
            peer.edit(href,written.replace("X-VENDOR;X-MODE=kept:raw value",folded))
            error("connection lost after commit")
        }
        assertFailsWith<IllegalStateException> { DavSync(repo).sync(list,peer) }
        peer.afterPut = {}
        val restart = TaskRepository(path)
        assertEquals(DavSyncResult(0,0,emptyList(),0),DavSync(restart).sync(list,peer))
        restart.setTitle("id","Next edit")
        assertEquals(1,DavSync(restart).sync(list,peer).uploaded)
        val next = peer.rows.getValue(href).body
        assertContains(next,folded); assertContains(next,"SUMMARY:Next edit")
    }

    @Test fun disconnectKeepsLocalTasksAndRequiresExplicitRebindingToResume() = db { repo, path ->
        val list = repo.bindDavCollection("acct",folder,"Online")
        val peer = Peer()
        val local = repo.createList("Private").collections.last().id
        val task = repo.createTask(list,"Task").activeIn(list).single()
        DavSync(repo).sync(list,peer)
        assertFailsWith<TaskStoreException> { repo.moveTasks(listOf(task.id),local) }
        repo.unbindDavAccount("acct")
        val restart = TaskRepository(path)
        assertTrue(restart.davCollections("acct").isEmpty())
        assertEquals("Task",restart.load().task(task.id)?.title)
        restart.setTitle(task.id,"Offline edit")
        assertFailsWith<TaskStoreException> { DavSync(restart).sync(list,peer) }
        assertContains(peer.rows.values.single().body,"SUMMARY:Task")
        assertEquals(list,restart.bindDavCollection("acct",folder,"Online"))
        assertEquals(1,DavSync(restart).sync(list,peer).uploaded)
        restart.unbindDavAccount("acct")
        restart.moveTasks(listOf(task.id),local)
        restart.bindDavCollection("acct",folder,"Online")
        assertEquals(1,DavSync(restart).sync(list,peer).skipped)
        assertEquals(local,restart.load().task(task.id)?.listId)
        assertContains(peer.rows.values.single().body,"SUMMARY:Offline edit")
    }

    @Test fun localEditDuringFetchBecomesAConflictInsteadOfBeingOverwritten() = db { repo, _ ->
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val peer = Peer()
        val href = folder + "task.ics"
        peer.edit(href,wire("r","Initial"))
        val engine = DavSync(repo)
        engine.sync(list,peer)
        peer.edit(href,wire("r","Server update"))
        peer.beforeGet = { repo.setTitle("r","Changed during download"); peer.beforeGet = {} }
        val changes = engine.sync(list,peer)
        assertEquals(0,changes.uploaded); assertEquals(0,changes.downloaded)
        assertEquals("Changed during download",changes.conflicts.single().title)
        assertEquals("Changed during download",repo.load().task("r")!!.title)
        assertContains(peer.rows.getValue(href).body,"SUMMARY:Server update")
    }

    @Test fun staleResponseCannotRevertANewerRemoteRevisionAlreadyAppliedByAnotherStore() = db { repo, path ->
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val peer = Peer()
        val href = folder+"task.ics"
        peer.edit(href,wire("r","First"))
        DavSync(repo).sync(list,peer)
        peer.edit(href,wire("r","Old download"))
        val slow = object : DavCollectionRemote by peer {
            override suspend fun get(href:String):DavObject {
                val stalled = peer.rows.getValue(href)
                peer.edit(href,wire("r","Newest"))
                DavSync(TaskRepository(path)).sync(list,peer)
                return stalled
            }
        }
        assertEquals(1,DavSync(repo).sync(list,slow).skipped)
        assertEquals("Newest",repo.load().task("r")!!.title)
        assertEquals(0,DavSync(repo).sync(list,peer).uploaded)
    }

    @Test fun filteredInventoryCannotDeleteAResourceOrTransferItsIdentityToADuplicate() = db { repo, _ ->
        val peer = Peer()
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val original = folder + "original.ics"
        val duplicate = folder + "duplicate.ics"
        val engine = DavSync(repo)
        peer.edit(original,wire("r","Original")); engine.sync(list,peer)
        val omitted = object : DavCollectionRemote by peer {
            override suspend fun snapshot(previous: DavCheckpoint?) = DavCheckpoint("filtered",peer.list() - original)
        }
        assertEquals(1,engine.sync(list,omitted).skipped)
        assertEquals("Original",repo.load().task("r")?.title)
        peer.edit(duplicate,wire("r","Duplicate"))
        assertEquals(2,engine.sync(list,omitted).skipped)
        assertEquals("Original",repo.load().task("r")?.title)
        repo.setTitle("r","Pending edit")
        assertEquals(0,engine.sync(list,omitted).uploaded)
        assertContains(peer.rows.getValue(original).body,"SUMMARY:Original")
        peer.rows.remove(duplicate)
        assertEquals(1,engine.sync(list,peer).uploaded)
        assertContains(peer.rows.getValue(original).body,"SUMMARY:Pending edit")
    }

    @Test fun aRecreatedMemberAtAnAcknowledgedDeletionResurfacesWithItsOriginalUid() = db { repo, path ->
        val peer = Peer()
        val list = repo.bindDavCollection("account",folder,"Tasks")
        val href = folder + "task.ics"
        peer.edit(href,wire("id","Original"))
        DavSync(repo).sync(list,peer)
        repo.deleteTasks(listOf("id"))
        assertEquals(1,DavSync(repo).sync(list,peer).uploaded)
        val restart = TaskRepository(path)
        assertNull(restart.load().task("id"))
        assertEquals(mapOf<String,String?>(href to null),restart.access { _, _, _ -> resourceTags(list) })
        peer.edit(href,wire("id","Restored by the other client"))
        assertEquals(DavSyncResult(0,1,emptyList(),0),DavSync(restart).sync(list,peer))
        assertEquals("Restored by the other client",restart.load().task("id")?.title)
    }

    @Test fun conflictedStepShowsBothNamedParentsAndDifferentMyDayPinsBeforeAChoice() = db { repo, _ ->
        val peer = Peer()
        val list = repo.bindDavCollection("acct",folder,"Report")
        peer.edit(folder+"one.ics",wire("one","Draft"))
        peer.edit(folder+"two.ics",wire("two","Final review"))
        val href = folder+"step.ics"
        peer.edit(href,wire("step","Fix typo","one",extra="X-WINTODO-MYDAY:2026-11-29"))
        val engine = DavSync(repo)
        engine.sync(list,peer)
        repo.setTitle("step","Phone wording")
        peer.edit(href,wire("step","Server wording","two",extra="X-WINTODO-MYDAY:2026-12-01"))
        val conflict = engine.sync(list,peer).conflicts.single()
        val phone = assertNotNull(conflict.localVersion)
        val server = assertNotNull(conflict.remoteVersion)
        assertEquals(Triple("one","Draft","2026-11-29"),Triple(phone.parentId,phone.parentTitle,phone.pinnedOn))
        assertEquals(Triple("two","Final review","2026-12-01"),Triple(server.parentId,server.parentTitle,server.pinnedOn))
        engine.resolve(list,peer,conflict,DavChoice.REMOTE)
        assertTrue(repo.load().steps("one").isEmpty())
        assertEquals("Server wording",repo.load().steps("two").single().title)
    }

    @Test fun remoteHrefRenameAndConfirmedCrossCollectionMoveRetainIdentityAndRouteLaterWritesCorrectly() = db { repo, _ ->
        val src = Peer(); val dest = Peer(); val engine = DavSync(repo)
        val nextFolder = "https://test.invalid/alice/other/"
        val first = repo.bindDavCollection("acct",folder,"First")
        val second = repo.bindDavCollection("acct",nextFolder,"Second")
        val initial = wire("same","Original")
        src.edit(folder+"initial.ics",initial); engine.sync(first,src)
        src.rows.clear(); src.edit(folder+"renamed.ics",initial)
        assertEquals(0,engine.sync(first,src).skipped)
        repo.setTitle("same","After rename"); engine.sync(first,src)
        assertEquals(setOf(folder+"renamed.ics"),src.rows.keys)
        val afterRename = src.rows.values.single().body
        assertContains(afterRename,"SUMMARY:After rename")

        // Destination is visited first: a duplicate by UID alone never authorizes adoption.
        dest.edit(nextFolder+"moved.ics",afterRename)
        assertEquals(1,engine.sync(second,dest).skipped)
        assertEquals(first,repo.load().task("same")?.listId)
        src.rows.clear(); engine.sync(first,src)
        assertEquals(0,engine.sync(second,dest).skipped)
        assertEquals(second,repo.load().task("same")?.listId)
        repo.setTitle("same","After move"); engine.sync(second,dest); engine.sync(first,src)
        assertTrue(src.rows.isEmpty())
        assertContains(dest.rows.getValue(nextFolder+"moved.ics").body,"SUMMARY:After move")
    }
}
