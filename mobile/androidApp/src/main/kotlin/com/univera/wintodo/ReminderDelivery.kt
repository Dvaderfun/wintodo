package com.univera.wintodo

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.univera.wintodo.shared.TaskBoard
import com.univera.wintodo.shared.TaskItem
import com.univera.wintodo.shared.TaskRepository
import com.univera.wintodo.shared.TaskStoreException
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object ReminderDelivery {
    const val CHANNEL_ID = "task-reminders"
    const val ALARM_ACTION = "com.univera.wintodo.REMINDER_WAKE"
    private const val OPEN_ACTION = "com.univera.wintodo.OPEN_REMINDER"
    private const val NOTIFICATION_ID = 1 // The notification tag is the complete task UID.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Mutex()
    private val clock = Clock.systemUTC()
    private var observed: Map<String, ReminderOccurrence>? = null
    private var scheduledAt: Long? = null

    /** Committed snapshots are invalidation hints; stale callbacks cannot re-arm deleted tasks. */
    suspend fun boardChanged(context: Context, board: TaskBoard): Boolean {
        val app = context.applicationContext
        val publishedAt = clock.millis()
        return withContext(Dispatchers.IO) {
            gate.withLock {
                observed == board.activeReminders().occurrences() || refresh(app, waking = false, observedAt = publishedAt)
            }
        }
    }

    fun onBroadcast(context: Context, pending: BroadcastReceiver.PendingResult) {
        val app = context.applicationContext
        scope.launch {
            try { gate.withLock { refresh(app, waking = true, observedAt = clock.millis()) } }
            finally { pending.finish() }
        }
    }

    private fun List<TaskItem>.occurrences() = associate { item ->
        item.id to ReminderOccurrence(checkNotNull(item.reminderUid), checkNotNull(item.reminderAtMillis))
    }

    private suspend fun refresh(context: Context, waking: Boolean, observedAt: Long): Boolean {
        // Android can reject a PendingIntent/alarm or lose a system service during shutdown.
        // Never roll back the task edit; invalidate this cache so the next publication retries.
        return try { reconcile(context, waking, observedAt) }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: RuntimeException) { observed = null; false }
    }

    private suspend fun reconcile(context: Context, waking: Boolean, observedAt: Long): Boolean {
        val prefs = context.getSharedPreferences("reminder-delivery", Context.MODE_PRIVATE)
        val previous = buildMap {
            prefs.all.forEach { (task, raw) -> (raw as? String)?.let(ReminderRecord::decode)?.let { put(task, it) } }
        }
        val file = context.filesDir.resolve("organizer.sqlite")
        val tasks = try {
            if (file.exists()) TaskRepository(file.path).activeReminders() else emptyList()
        } catch (_: TaskStoreException) {
            // An alarm is one-shot. Retain outstanding occurrences and retry a transient store failure.
            observed = null
            if (previous.values.any { !it.handled } || !waking) schedule(context, clock.millis() + 15 * 60_000L)
            return false
        }
        val active = tasks.occurrences()
        val manager = context.getSystemService(NotificationManager::class.java)
        if (tasks.isNotEmpty()) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID,
                context.getString(R.string.reminders_channel), NotificationManager.IMPORTANCE_HIGH))
        }
        val plan = planReminders(active, previous, observedAt, waking, notificationsEnabled(context))
        plan.cancel.forEach { manager.cancel(it, NOTIFICATION_ID) }
        if (plan.post.isNotEmpty()) {
            val byId = tasks.associateBy(TaskItem::id)
            for (id in plan.post) post(context, manager, byId.getValue(id))
        }
        if (plan.records != previous) {
            val editor = prefs.edit()
            for (task in previous.keys - plan.records.keys) editor.remove(task)
            plan.records.forEach { (task, record) -> if (record != previous[task]) editor.putString(task, record.encode()) }
            // goAsync keeps the receiver alive until notification bookkeeping has reached disk.
            if (!editor.commit()) {
                observed = null
                schedule(context, clock.millis() + 15 * 60_000L)
                return false
            }
        }
        if (waking || observed == null || scheduledAt != plan.next) schedule(context, plan.next)
        observed = active
        return true
    }

    private fun schedule(context: Context, at: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ALARM_ACTION)
        val flags = PendingIntent.FLAG_IMMUTABLE or (if (at == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT)
        val operation = PendingIntent.getBroadcast(context, 0, intent, flags)
        if (at == null) operation?.let { alarms.cancel(it) }
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        scheduledAt = at
    }

    fun notificationsEnabled(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun settingsIntent(context: Context): Intent {
        val manager = context.getSystemService(NotificationManager::class.java)
        val intent = if (manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL_ID) != null) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        return intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    fun taskFrom(intent: Intent?): String? {
        val data = intent?.takeIf { it.action == OPEN_ACTION }?.data ?: return null
        return data.takeIf { it.scheme == "wintodo" && it.authority == "reminder" }?.pathSegments?.singleOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun post(context: Context, manager: NotificationManager, task: TaskItem) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = Intent(context, MainActivity::class.java).setAction(OPEN_ACTION)
            .setData(Uri.Builder().scheme("wintodo").authority("reminder").appendPath(task.id).build())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val click = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL_ID).setSmallIcon(R.drawable.ic_remind)
            .setContentTitle(task.title).setContentText(context.getString(R.string.task_reminder_notification))
            .setWhen(checkNotNull(task.reminderAtMillis)).setShowWhen(true)
            .setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true).setOnlyAlertOnce(true).setContentIntent(click).build()
        // The user can revoke notifications after the permission check.
        try { manager.notify(task.id, NOTIFICATION_ID, notification) } catch (_: SecurityException) { }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderDelivery.ALARM_ACTION, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> ReminderDelivery.onBroadcast(context, goAsync())
        }
    }
}
