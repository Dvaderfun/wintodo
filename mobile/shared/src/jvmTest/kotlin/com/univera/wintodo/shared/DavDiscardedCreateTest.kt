package com.univera.wintodo.shared

import java.io.IOException
import kotlin.test.*

class DavDiscardedCreateTest : DavTestFixture() {
    private data class Attempt(val list: String, val uid: String, val href: String, val body: String)

    private suspend fun interruptCreate(repo: TaskRepository, peer: Peer, accepted: Boolean): Attempt {
        val list = repo.bindDavCollection("account",folder,"Trip")
        val uid = repo.createTask(list,"Private draft").activeIn(list).single().id
        lateinit var attempted: Attempt
        val link = object : DavCollectionRemote by peer {
            override suspend fun put(href: String, body: String, ifMatch: String?): String {
                assertNull(ifMatch)
                attempted = Attempt(list,uid,href,body)
                if (accepted) peer.put(href,body,null)
                throw IOException("interrupted first upload")
            }
        }
        assertFailsWith<IOException> { DavSync(repo).sync(list,link) }
        return attempted
    }

    private suspend fun removeLocalCopy(repo: TaskRepository, attempt: Attempt): String {
        repo.unbindDavAccount("account")
        return repo.deleteList(attempt.list).undoToken!!
    }

    private suspend fun reconnect(path: String, attempt: Attempt) = TaskRepository(path).also {
        assertEquals(attempt.list,it.bindDavCollection("account",folder,"Trip"))
        assertNull(it.load().task(attempt.uid))
    }

    private fun readOnly(peer: Peer) = object : DavCollectionRemote by peer {
        override suspend fun put(href: String, body: String, ifMatch: String?): String = fail("Unexpected PUT during recovery")
        override suspend fun delete(href: String, ifMatch: String): Unit = fail("Unexpected DELETE during recovery")
    }

    private val idle = DavSyncResult(0,0,emptyList(),0)

    @Test fun reconnectAfterUnsentCreateMustLeaveItPrivateUntilUndo() = db { repo, path ->
        val peer = Peer()
        val attempt = interruptCreate(repo,peer,accepted = false)
        val undo = removeLocalCopy(repo,attempt)
        val restart = reconnect(path,attempt)
        val sync = DavSync(restart)
        peer.beforeGet = { throw IOException("offline") }
        assertFailsWith<IOException> { sync.sync(attempt.list,readOnly(peer)) }
        peer.beforeGet = {}
        repeat(2) { assertEquals(idle,sync.sync(attempt.list,readOnly(peer))) }
        assertEquals(undo,restart.load().undoToken)
        assertNull(restart.load().task(attempt.uid))
        assertEquals("Private draft",restart.undoDelete(undo).task(attempt.uid)?.title)
        assertEquals(1,sync.sync(attempt.list,peer).uploaded)
        assertContains(peer.rows.values.single().body,"UID:${attempt.uid}")
    }

    @Test fun exactServerCopyRecoversOnlyTheAttemptedRevisionAndKeepsOtherDraftsHidden() = db { repo, path ->
        val peer = Peer()
        val attempt = interruptCreate(repo,peer,accepted = true)
        assertEquals(attempt.body,peer.rows.getValue(attempt.href).body)
        repo.setTitle(attempt.uid,"Edited after the upload")
        val privateUid = repo.createTask(attempt.list,"Never submitted").activeIn(attempt.list).single { it.id != attempt.uid }.id
        val undo = removeLocalCopy(repo,attempt)
        val restart = reconnect(path,attempt)
        val sync = DavSync(restart)
        assertEquals(DavSyncResult(1,1,emptyList(),0),sync.sync(attempt.list,peer))
        assertEquals(setOf(attempt.href),peer.rows.keys)
        assertContains(peer.rows.getValue(attempt.href).body,"SUMMARY:Edited after the upload")
        assertEquals("Edited after the upload",restart.load().task(attempt.uid)?.title)
        assertNull(restart.load().task(privateUid))
        assertEquals(undo,restart.load().undoToken)
        assertEquals(idle,sync.sync(attempt.list,readOnly(peer)))
    }

    @Test fun acceptedCreateWithNoLaterEditsNeedsNoWriteAndClearsSpentUndo() = db { repo, path ->
        val peer = Peer()
        val attempt = interruptCreate(repo,peer,accepted = true)
        removeLocalCopy(repo,attempt)
        val restart = reconnect(path,attempt)
        assertEquals(DavSyncResult(0,1,emptyList(),0),DavSync(restart).sync(attempt.list,readOnly(peer)))
        assertEquals(attempt.uid,restart.load().activeIn(attempt.list).single().id)
        assertNull(restart.load().undoToken)
        assertEquals(attempt.body,peer.rows.getValue(attempt.href).body)
    }

    @Test fun differentBytesAtTheAttemptedHrefMustNotClaimTheDraftOrHonorAnOldConflictChoice() {
        for (sameUid in listOf(true,false)) db { repo, path ->
            val peer = Peer()
            val attempt = interruptCreate(repo,peer,accepted = false)
            peer.edit(attempt.href,wire(if (sameUid) attempt.uid else "foreign","Server version"))
            val original = peer.rows.toMap()
            val stale = if (sameUid) DavSync(repo).sync(attempt.list,readOnly(peer)).conflicts.single() else null
            val undo = removeLocalCopy(repo,attempt)
            val restart = reconnect(path,attempt)
            val sync = DavSync(restart)
            repeat(2) { assertEquals(DavSyncResult(0,0,emptyList(),1),sync.sync(attempt.list,readOnly(peer))) }
            if (stale != null) for (choice in DavChoice.entries) {
                assertFailsWith<DavPreconditionFailed> { sync.resolve(attempt.list,readOnly(peer),stale,choice) }
            }
            assertNull(restart.load().task(attempt.uid))
            assertEquals(undo,restart.load().undoToken)
            assertEquals(original,peer.rows)
            assertEquals("Private draft",restart.undoDelete(undo).task(attempt.uid)?.title)
        }
    }

    @Test fun undoWhileProbingDoesNotLetAnOldGetHideOrAcknowledgeTheRestoredDraft() = db { repo, path ->
        val peer = Peer()
        val attempt = interruptCreate(repo,peer,accepted = false)
        val undo = removeLocalCopy(repo,attempt)
        val restart = reconnect(path,attempt)
        val otherStore = TaskRepository(path)
        peer.beforeGet = { otherStore.undoDelete(undo); peer.beforeGet = {} }
        assertEquals(DavSyncResult(0,0,emptyList(),1),DavSync(restart).sync(attempt.list,readOnly(peer)))
        assertEquals(attempt.uid,restart.load().activeIn(attempt.list).single().id)
        assertNull(restart.load().undoToken)
        assertEquals(1,DavSync(restart).sync(attempt.list,peer).uploaded)
        assertEquals(setOf(attempt.href),peer.rows.keys)
    }

    @Test fun anExplicitTaskDeletionIsNotMistakenForRemovingALocalList() = db { repo, path ->
        val peer = Peer()
        val attempt = interruptCreate(repo,peer,accepted = true)
        repo.deleteTasks(listOf(attempt.uid))
        removeLocalCopy(repo,attempt)
        val restart = reconnect(path,attempt)
        assertEquals(DavSyncResult(1,0,emptyList(),0),DavSync(restart).sync(attempt.list,peer))
        assertTrue(peer.rows.isEmpty())
        assertNull(restart.load().task(attempt.uid))
    }

    @Test fun heldForeignStepAlsoProtectsItsServerParentFromAPendingDelete() = db { repo, path ->
        val peer = Peer()
        val attempt = interruptCreate(repo,peer,accepted = false)
        val parentHref = folder + "parent.ics"
        peer.edit(parentHref,wire("parent","Server parent"))
        // Learn the server parent while an in-flight first create remains unresolved.
        peer.edit(attempt.href,wire(attempt.uid,"Edited elsewhere"))
        assertEquals(1,DavSync(repo).sync(attempt.list,readOnly(peer)).downloaded)
        repo.deleteTasks(listOf("parent"))
        peer.edit(attempt.href,wire("foreign-step","Do not orphan","parent"))
        val originals = peer.rows.toMap()
        removeLocalCopy(repo,attempt)
        val restart = reconnect(path,attempt)
        assertEquals(DavSyncResult(0,0,emptyList(),1),DavSync(restart).sync(attempt.list,readOnly(peer)))
        assertEquals(originals,peer.rows)
    }

    @Test fun aStepWaitingForItsServerParentStaysPrivateAcrossListRemovalEvenWithAnOldHrefReservation() {
        for (oldReservation in listOf(false,true)) db { repo, path ->
            val peer = Peer()
            val parentHref = folder + "parent.ics"
            val list = repo.bindDavCollection("account",folder,"Trip")
            val parentTag = peer.edit(parentHref,wire("parent","Trip"))
            DavSync(repo).sync(list,readOnly(peer))
            val step = repo.addStep("parent","Private step").steps("parent").single()
            peer.delete(parentHref,parentTag)
            // Keep the phone parent for the offline step, but there is no parent on the server
            // to attach it to. The step must have neither an attempted PUT nor a reserved href.
            assertEquals(DavSyncResult(0,0,emptyList(),1),DavSync(repo).sync(list,readOnly(peer)))
            assertEquals(setOf(parentHref),repo.access { _, _, _ -> resourceTags(list).keys })
            if (oldReservation) repo.access { _, _, _ ->
                write("INSERT INTO dav_resources(task_uid,list_uid,href,header) VALUES(?,?,?,?)") {
                    bindText(1,step.id); bindText(2,list); bindText(3,folder + "old.ics"); bindText(4,"VERSION:2.0\r\n")
                }
            }
            repo.unbindDavAccount("account")
            val undo = repo.deleteList(list).undoToken!!
            peer.edit(parentHref,wire("parent","Restored on the server"))
            val restart = TaskRepository(path)
            assertEquals(list,restart.bindDavCollection("account",folder,"Trip"))
            assertEquals(DavSyncResult(0,1,emptyList(),0),DavSync(restart).sync(list,readOnly(peer)))
            assertEquals(idle,DavSync(restart).sync(list,readOnly(peer)))
            assertNull(restart.load().task(step.id))
            assertEquals(undo,restart.load().undoToken)
            assertEquals("Private step",restart.undoDelete(undo).steps("parent").single().title)
            assertEquals(1,DavSync(restart).sync(list,peer).uploaded)
            assertTrue(peer.rows.values.any { it.body.contains("UID:${step.id}\r\n") })
        }
    }
}
