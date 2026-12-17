package com.univera.wintodo.shared

import kotlin.test.*

internal class DavFamilyConflictTest : DavTestFixture() {
    @Test fun keepingTheEditedServerStepRestoresItsParentAtomicallyWithoutChangingTheServer() = db { repo, path ->
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val peer = Peer()
        val parent = folder+"task.ics"
        val child = folder+"step.ics"
        val parentWire = wire("task","Pack a bag",extra = "X-PARENT:keep")
        val childWire = wire("step","Red jacket","task","X-STEP:keep")
        peer.edit(parent,parentWire)
        peer.edit(child,wire("step","Jacket","task"))
        DavSync(repo).sync(list,peer)

        repo.deleteTasks(listOf("task"))
        peer.edit(child,childWire)
        val before = peer.rows.toMap()
        val engine = DavSync(repo)
        val first = engine.sync(list,peer).conflicts.single()
        assertEquals("task",first.requiredParent?.uid)
        assertEquals(before,peer.rows)
        val restarted = TaskRepository(path)
        val afterRestart = DavSync(restarted)
        val current = afterRestart.sync(list,peer).conflicts.single()
        assertEquals(first,current)
        assertEquals(before,peer.rows)
        afterRestart.resolve(list,peer,current,DavChoice.REMOTE)
        val board = restarted.load()
        assertEquals("task",board.activeIn(list).single().id)
        assertEquals("Red jacket",board.steps("task").single().title)
        assertEquals(DavSyncResult(0,0,emptyList(),0),afterRestart.sync(list,peer))
        assertEquals(before,peer.rows)
        val exported = restarted.exportCalendar(list)
        assertContains(exported,"X-PARENT:keep")
        assertContains(exported,"X-STEP:keep")
    }

    @Test fun lateChildPreconditionFailureDefersParentDeleteUntilTheExplicitChoice() = db { repo, path ->
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val peer = Peer()
        val parent = folder+"task.ics"
        val child = folder+"step.ics"
        peer.edit(parent,wire("task","Pack a bag"))
        peer.edit(child,wire("step","Jacket","task"))
        DavSync(repo).sync(list,peer)
        repo.deleteTasks(listOf("task"))
        val racingPeer = object : DavCollectionRemote by peer {
            override suspend fun delete(href: String, ifMatch: String) {
                assertEquals(child,href)
                peer.edit(child,wire("step","Red jacket","task"))
                peer.delete(href,ifMatch) // 412 between REPORT and DELETE.
            }
        }
        val first = DavSync(repo).sync(list,racingPeer)
        assertEquals(0,first.uploaded)
        assertEquals(setOf(parent,child),peer.rows.keys)
        val restarted = TaskRepository(path)
        val engine = DavSync(restarted)
        val fresh = engine.sync(list,peer).conflicts.single()
        assertEquals(first.conflicts.single(),fresh)
        engine.resolve(list,peer,fresh,DavChoice.LOCAL)
        assertEquals(setOf(parent),peer.rows.keys)
        assertEquals(1,engine.sync(list,peer).uploaded)
        assertTrue(peer.rows.isEmpty())
        assertTrue(restarted.load().activeIn(list).isEmpty())
        assertEquals(DavSyncResult(0,0,emptyList(),0),engine.sync(list,peer))
    }

    @Test fun restoringOneStepDoesNotChooseVersionsForTheParentOrOtherConflictingSteps() = db { repo, _ ->
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val peer = Peer()
        val parent = folder+"task.ics"
        val first = folder+"a.ics"
        val second = folder+"b.ics"
        peer.edit(parent,wire("task","Original"))
        peer.edit(first,wire("step-a","A","task"))
        peer.edit(second,wire("step-b","B","task"))
        val engine = DavSync(repo)
        engine.sync(list,peer)
        repo.setTitle("task","Phone title")
        repo.deleteTasks(listOf("task"))
        peer.edit(parent,wire("task","Server title"))
        peer.edit(first,wire("step-a","Server A","task"))
        peer.edit(second,wire("step-b","Server B","task"))
        val before = peer.rows.toMap()
        val issues = engine.sync(list,peer).conflicts.associateBy { it.href }
        engine.resolve(list,peer,issues.getValue(first),DavChoice.REMOTE)
        assertEquals("Phone title",repo.load().task("task")?.title)
        assertEquals(listOf("step-a"),repo.load().steps("task").map { it.id })
        assertFailsWith<DavPreconditionFailed> { engine.resolve(list,peer,issues.getValue(parent),DavChoice.LOCAL) }
        val remaining = engine.sync(list,peer).conflicts.associateBy { it.href }
        assertEquals(setOf(parent,second),remaining.keys)
        assertEquals("Phone title",remaining.getValue(parent).localVersion?.title)
        assertEquals("Server title",remaining.getValue(parent).remoteVersion?.title)
        assertEquals(before,peer.rows)
        engine.resolve(list,peer,remaining.getValue(second),DavChoice.LOCAL)
        engine.resolve(list,peer,remaining.getValue(parent),DavChoice.REMOTE)
        assertEquals(DavSyncResult(0,0,emptyList(),0),engine.sync(list,peer))
        assertEquals("Server title",repo.load().task("task")?.title)
        assertEquals(setOf(parent,first),peer.rows.keys)
    }

    @Test fun newServerStepUnderAPendingDeletionHasBothChoicesWithoutAcceptingAStaleServerEdit() {
        for (choice in DavChoice.entries) db { repo, path ->
            val list = repo.bindDavCollection("acct",folder,"Tasks")
            val peer = Peer()
            val root = folder+"task.ics"
            val child = folder+"new.ics"
            peer.edit(root,wire("task","Task"))
            val engine = DavSync(repo)
            engine.sync(list,peer)
            repo.deleteTasks(listOf("task"))
            peer.edit(child,wire("new","Added on server","task", "X-KEEP:new"))
            val issue = engine.sync(list,peer).conflicts.single()
            assertEquals("new",issue.unseenStepUid)
            assertEquals("task",issue.requiredParent?.uid)
            assertNull(repo.load().task("new"))
            val restarted = TaskRepository(path)
            val resume = DavSync(restarted)
            peer.edit(child,wire("new","Updated on server","task","X-KEEP:new"))
            assertFailsWith<DavPreconditionFailed> { resume.resolve(list,peer,issue,choice) }
            val fresh = resume.sync(list,peer).conflicts.single()
            assertEquals(setOf(root,child),peer.rows.keys)
            resume.resolve(list,peer,fresh,choice)
            assertTrue(resume.sync(list,peer).conflicts.isEmpty())
            if (choice == DavChoice.REMOTE) {
                assertEquals("Updated on server",restarted.load().steps("task").single().title)
                assertEquals(setOf(root,child),peer.rows.keys)
                assertContains(restarted.exportCalendar(list),"X-KEEP:new")
            } else {
                assertTrue(peer.rows.isEmpty())
                assertTrue(restarted.load().activeIn(list).isEmpty())
            }
        }
    }

    @Test fun remoteFamilyDeletionAgainstAPhoneStepEditSupportsBothDecisionsAcrossRestart() {
        for (choice in DavChoice.entries) db { repo, path ->
            val list = repo.bindDavCollection("acct",folder,"Tasks")
            val peer = Peer()
            val root = folder+"task.ics"
            val child = folder+"step.ics"
            peer.edit(root,wire("task","Task",extra = "X-PARENT:keep"))
            peer.edit(child,wire("step","Original","task","X-STEP:keep"))
            val engine = DavSync(repo)
            engine.sync(list,peer)
            repo.renameStep("step","Changed on phone")
            peer.rows.clear()
            val pending = engine.sync(list,peer).conflicts.single()
            assertEquals("task",pending.requiredParent?.uid)
            assertNull(pending.remoteVersion)
            assertTrue(peer.rows.isEmpty())
            val restarted = TaskRepository(path)
            val resume = DavSync(restarted)
            assertEquals(pending,resume.sync(list,peer).conflicts.single())
            if (choice == DavChoice.LOCAL) {
                // Crash after the server accepts the parent create but before its ETag is committed.
                peer.afterPut = { error("connection lost") }
                assertFailsWith<IllegalStateException> { resume.resolve(list,peer,pending,choice) }
                assertEquals(setOf(root),peer.rows.keys)
                peer.afterPut = {}
            } else resume.resolve(list,peer,pending,choice)
            val final = TaskRepository(path)
            assertTrue(DavSync(final).sync(list,peer).conflicts.isEmpty())
            if (choice == DavChoice.LOCAL) {
                assertEquals(setOf(root,child),peer.rows.keys)
                assertContains(peer.rows.getValue(root).body,"X-PARENT:keep")
                assertContains(peer.rows.getValue(child).body,"SUMMARY:Changed on phone")
                assertContains(peer.rows.getValue(child).body,"X-STEP:keep")
                assertEquals("Changed on phone",final.load().steps("task").single().title)
            } else {
                assertTrue(final.load().activeIn(list).isEmpty())
                assertTrue(peer.rows.isEmpty())
            }
            assertEquals(DavSyncResult(0,0,emptyList(),0),DavSync(final).sync(list,peer))
        }
    }

    @Test fun aReparentedStepKeepsItsReviewedServerParentAndAReplacedParentIsNeverAdopted() = db { repo, _ ->
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val peer = Peer()
        val a = folder+"a.ics"
        val b = folder+"b.ics"
        val child = folder+"step.ics"
        peer.edit(a,wire("a","First")); peer.edit(b,wire("b","Second"))
        peer.edit(child,wire("step","Step","a"))
        val engine = DavSync(repo)
        engine.sync(list,peer)
        repo.deleteTasks(listOf("a","b"))
        peer.edit(child,wire("step","Moved","b"))
        val issue = engine.sync(list,peer).conflicts.single()
        assertEquals("b",issue.requiredParent?.uid)
        assertEquals(setOf(a,b,child),peer.rows.keys)
        peer.edit(b,wire("foreign","Different UID"))
        assertFailsWith<DavPreconditionFailed> { engine.resolve(list,peer,issue,DavChoice.REMOTE) }
        assertTrue(repo.load().activeIn(list).isEmpty())
        peer.edit(b,wire("b","Changed on server"))
        engine.resolve(list,peer,issue,DavChoice.REMOTE)
        assertEquals("Moved",repo.load().steps("b").single().title)
        // This choice cannot overwrite the independently modified parent.
        val pending = engine.sync(list,peer).conflicts.single()
        assertEquals(b,pending.href)
        assertEquals(setOf(b,child),peer.rows.keys)
        engine.resolve(list,peer,pending,DavChoice.REMOTE)
        assertEquals("Changed on server",repo.load().task("b")?.title)
    }

    @Test fun aConcurrentResolutionCannotBeOverwrittenByAnOlderServerStepFetchedInFlight() = db { repo, path ->
        val list = repo.bindDavCollection("acct",folder,"Tasks")
        val peer = Peer()
        val child = folder+"step.ics"
        peer.edit(folder+"parent.ics",wire("task","Task"))
        peer.edit(child,wire("step","Original","task"))
        val engine = DavSync(repo)
        engine.sync(list,peer)
        repo.renameStep("step","Phone")
        peer.edit(child,wire("step","Server","task"))
        val stale = engine.sync(list,peer).conflicts.single()
        val delayed = object : DavCollectionRemote by peer {
            override suspend fun get(href: String): DavObject {
                val earlier = peer.rows.getValue(href)
                peer.edit(child,wire("step","Newer server version","task"))
                val other = DavSync(TaskRepository(path))
                val fresh = other.sync(list,peer).conflicts.single()
                other.resolve(list,peer,fresh,DavChoice.REMOTE)
                return earlier
            }
        }
        assertFailsWith<DavPreconditionFailed> { engine.resolve(list,delayed,stale,DavChoice.REMOTE) }
        assertEquals("Newer server version",repo.load().steps("task").single().title)
        assertEquals(DavSyncResult(0,0,emptyList(),0),engine.sync(list,peer))
    }
}
