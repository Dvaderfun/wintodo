package com.univera.wintodo

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.univera.wintodo.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.concurrent.TimeUnit

/** One repository per process: a background sync and a foreground conflict choice share its DAV lock. */
internal object AndroidOrganizerStore {
    private var repository: TaskRepository? = null
    @Synchronized fun get(context: Context): TaskRepository = repository ?:
        TaskRepository(context.applicationContext.filesDir.resolve("organizer.sqlite").path).also { repository = it }
}

/** Android chooses when to run this on an available network, including after a restart. */
class DavRefreshJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = scope.launch {
            var retry = false
            try {
                withContext(Dispatchers.IO) {
                    val repo = AndroidOrganizerStore.get(this@DavRefreshJob)
                    val accounts = davAccountChanges.withLock { DavAccountVault(this@DavRefreshJob).read() }
                    if (accounts.isEmpty()) return@withContext
                    try {
                        for (login in accounts) {
                            if (!login.canSyncWith(cloudRegistration?.davEndpoint)) continue
                            syncAccountLists(repo, login, repo.davCollections(login.id)) { _, _, failure ->
                                if (failure is DavFailure && (failure.kind == DavFailureKind.NETWORK ||
                                        failure.kind == DavFailureKind.TEMPORARY_SERVER)) retry = true
                            }
                        }
                    } finally {
                        // A later request can fail after earlier task or reminder changes have committed.
                        ReminderDelivery.boardChanged(this@DavRefreshJob, repo.load())
                        completed.tryEmit(Unit)
                    }
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { retry = true }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean { running?.cancel(); return true }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    internal companion object {
        const val JOB_ID = 0x57444156
        val completed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        fun schedule(context: Context, connected: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val pending = scheduler.getPendingJob(JOB_ID)
            if (!connected) {
                if (pending != null) scheduler.cancel(JOB_ID)
            } else if (pending == null) {
                scheduler.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, DavRefreshJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(TimeUnit.MINUTES.toMillis(30)).setPersisted(true).build())
            }
        }
    }
}

internal suspend fun syncAccountLists(repo: TaskRepository, login: DavLogin, lists: List<DavBinding>,
    open: (DavLogin) -> AndroidDavClient = ::openDavClient,
    starting: (DavBinding) -> Unit = {},
    observed: (DavBinding, DavSyncResult?, Exception?) -> Unit) = withContext(Dispatchers.IO) {
    val engine = DavSync(repo)
    open(login).use { client ->
        var advertised: Set<String>? = null
        val canonicalTasks = login.takeIf { it.managedDevice != null }?.let { it.endpoint + it.username + "/tasks/" }
        for (list in lists) {
            starting(list)
            val result = try {
                engine.sync(list.listId, client.collection(list.href))
            } catch (e: CancellationException) { throw e }
              catch (e: DavFailure) {
                  if (e.kind == DavFailureKind.NOT_FOUND && list.href != canonicalTasks) {
                      val current = advertised ?: try {
                          client.discover().mapTo(mutableSetOf()) { it.url }.also { advertised = it }
                      } catch (_: Exception) { null }
                      if (current != null && list.href !in current &&
                          repo.reconcileRemotelyDeletedCollection(login.id, list.listId, list.href)) {
                          observed(list, DavSyncResult(0, 1, emptyList(), 0), null)
                          continue
                      }
                  }
                  observed(list, null, e); continue
              }
              catch (e: Exception) { observed(list, null, e); continue }
            observed(list, result, null)
        }
    }
}
