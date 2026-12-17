package com.univera.wintodo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import com.univera.wintodo.shared.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// Nav3 resolves each saved key's serializer when Android recreates the activity.
@Serializable internal data object Home : NavKey
@Serializable internal data object Search : NavKey
@Serializable internal data object Settings : NavKey
@Serializable internal data object CalendarExchange : NavKey
@Serializable internal data object Licenses : NavKey
@Serializable internal data class LicenseDetail(val item: LicenseId) : NavKey
@Serializable internal data object Accounts : NavKey
@Serializable internal data class Collection(val id: String) : NavKey
@Serializable internal data class Detail(val id: String) : NavKey

class MainActivity : ComponentActivity() {
    private var reminderTarget by mutableStateOf<String?>(null)
    private val model by viewModels<TasksViewModel> {
        val app = applicationContext
        viewModelFactory { initializer {
            TasksViewModel(AndroidOrganizerStore.get(app)) { board ->
                ReminderDelivery.boardChanged(app, board)
            }
        } }
    }
    private val dateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = model.refresh()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(dateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(dateReceiver, filter)
        model.refresh()
        model.dav(applicationContext).foreground()
    }

    override fun onStop() {
        unregisterReceiver(dateReceiver)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.dav(applicationContext).watchCloudChanges() }
                DavRefreshJob.completed.collect {
                    model.refresh()
                    model.dav(applicationContext).foreground()
                }
            }
        }
        reminderTarget = if (savedInstanceState == null) ReminderDelivery.taskFrom(intent)
            else savedInstanceState.getString("pendingReminderTask")
        enableEdgeToEdge()
        setContent {
            val appearance by remember { derivedStateOf { model.board?.appearance ?: Appearance.SYSTEM } }
            val colorMode by remember { derivedStateOf { model.board?.listColorMode ?: ListColorMode.LIST_COLORS } }
            val dark = when (appearance) {
                Appearance.DARK -> true
                Appearance.LIGHT -> false
                Appearance.SYSTEM -> isSystemInDarkTheme()
            }
            val colors = remember(dark, LocalConfiguration.current) {
                when {
                    Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(this)
                    Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(this)
                    dark -> darkColorScheme()
                    else -> lightColorScheme()
                }
            }
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            val appScheme = remember(colors, colorMode) { listColorScheme(ListTone.DEFAULT, colorMode, colors) }
            CompositionLocalProvider(LocalSwipeTexture provides rememberSwipeTexture()) {
                MaterialExpressiveTheme(colorScheme = appScheme) { Organizer(model, reminderTarget) { reminderTarget = null } }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pendingReminderTask", reminderTarget)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ReminderDelivery.taskFrom(intent)?.let { reminderTarget = it; model.refresh() }
    }
}

internal sealed interface TaskNotice {
    data class NextOccurrence(val date: String) : TaskNotice
    data object AddedToMyDay : TaskNotice
    data object AlreadyInMyDay : TaskNotice
}

internal data class DeletionNotice(val token: String, @StringRes val message: Int)

internal class TasksViewModel(private val repository: TaskRepository,
    private val boardCommitted: suspend (TaskBoard) -> Boolean = { true }) : ViewModel() {
    var board by mutableStateOf<TaskBoard?>(null); private set
    var busy by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    var reminderScheduleFailed by mutableStateOf(false); private set
    var recentDeletion by mutableStateOf<DeletionNotice?>(null); private set
    private val notices = Channel<TaskNotice>(Channel.CONFLATED)
    val taskNotices = notices.receiveAsFlow()
    private var reloadAfterWrite = false
    private var refreshing = false
    private var accountController: DavAccounts? = null
    fun dav(context: Context): DavAccounts {
        val app = context.applicationContext
        return accountController ?: DavAccounts(repository, DavAccountVault(app), viewModelScope,
            { DavRefreshJob.schedule(app, it) }, ::refresh).also { accountController = it }
    }
    // Returning from the file picker can start an onStart refresh before it delivers the URI.
    private val pendingActions = ArrayDeque<() -> Unit>()
    private suspend fun publish(next: TaskBoard, @StringRes deletionMessage: Int = R.string.removed) {
        // The store retains its recovery token; announce only a deletion observed during this session.
        if (board != null && board?.undoToken != next.undoToken) {
            recentDeletion = next.undoToken?.let { DeletionNotice(it, deletionMessage) }
        }
        board = next
        reminderScheduleFailed = !boardCommitted(next)
    }
    private fun finishWork() {
        refreshing = false
        busy = false
        val next = pendingActions.removeFirstOrNull()
        if (next != null) next() else if (reloadAfterWrite) { reloadAfterWrite = false; refresh() }
    }

    suspend fun search(text: String): List<String> = repository.searchTaskIds(text)

    fun fileOperation(onError: (String) -> Unit, fallback: String, action: suspend TaskRepository.() -> TaskBoard?) {
        if (busy) { pendingActions.addLast { fileOperation(onError, fallback, action) }; return }
        busy = true
        viewModelScope.launch {
            try { repository.action()?.let { publish(it); accountController?.queueSync() } }
            catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (invalid: CalendarImportException) { onError(invalid.message ?: fallback) }
            catch (_: java.io.IOException) { onError(fallback) }
            catch (_: SecurityException) { onError(fallback) }
            catch (_: TaskStoreException) { failed = true }
            finally { finishWork() }
        }
    }

    fun dismissError() { failed = false }
    fun complete(task: TaskItem, checked: Boolean, onSuccess: () -> Unit) = submit(onSuccess = { next ->
        onSuccess()
        if (checked && task.repeatRule != null) {
            next.task(task.id)?.takeUnless { it.isCompleted }?.dueDate?.let { notices.trySend(TaskNotice.NextOccurrence(it)) }
        }
    }) { setCompleted(task.id, checked) }

    fun addToMyDay(id: String, onAdded: () -> Unit) {
        val current = board ?: return
        val task = current.task(id) ?: return
        if (task.isCompleted) return
        if (task.belongsToDay(current.today, task.dueDate)) {
            notices.trySend(TaskNotice.AlreadyInMyDay)
        } else {
            submit(onSuccess = {
                onAdded()
                notices.trySend(TaskNotice.AddedToMyDay)
            }) { setInMyDay(id, true) }
        }
    }

    fun deleteTask(id: String, onDeleted: () -> Unit = {}) =
        submit(onSuccess = { onDeleted() }, deletionMessage = R.string.task_deleted) { deleteTasks(listOf(id)) }

    // A tapped Undo must survive a refresh or another write already in flight.
    fun undoDeletion(token: String) {
        if (busy) pendingActions.addLast { undoDeletion(token) }
        else submit { undoDelete(token) } // The store only restores its latest batch.
    }

    fun dismissUndo(token: String) { if (recentDeletion?.token == token) recentDeletion = null }

    fun refresh() {
        if (busy) reloadAfterWrite = true else {
            refreshing = true
            submit(scheduleSync = false) { load() }
        }
    }
    fun submit(onSuccess: (TaskBoard) -> Unit = {}, @StringRes deletionMessage: Int = R.string.removed, scheduleSync: Boolean = true,
        block: suspend TaskRepository.() -> TaskBoard) {
        if (busy) {
            // A remote edit can refresh the open board just as the user saves their own task.
            if (refreshing && scheduleSync) pendingActions.addLast { submit(onSuccess, deletionMessage, true, block) }
            return
        }
        busy = true
        viewModelScope.launch {
            try {
                val next = repository.block()
                publish(next, deletionMessage)
                if (scheduleSync) accountController?.queueSync()
                onSuccess(next)
            } catch (_: TaskStoreException) {
                failed = true
            } finally { finishWork() }
        }
    }
}

@Composable
internal fun Organizer(model: TasksViewModel, reminderTarget: String?, consumed: () -> Unit) {
    val stack = rememberNavBackStack(Home)
    val context = LocalContext.current
    val dav = remember(model, context) { model.dav(context) }
    val board = model.board
    if (reminderTarget != null && board != null && !model.busy) {
        LaunchedEffect(reminderTarget, board) {
            board.task(reminderTarget)?.let { task ->
                stack.openReminder(Home, Collection(task.listId), Detail(task.id))
            }
            consumed()
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val undo = stringResource(R.string.undo)
    val resources = LocalResources.current
    LaunchedEffect(model, resources) {
        model.taskNotices.collectLatest { notice ->
            snackbar.showSnackbar(when (notice) {
                TaskNotice.AddedToMyDay -> resources.getString(R.string.added_to_my_day)
                TaskNotice.AlreadyInMyDay -> resources.getString(R.string.already_in_my_day)
                is TaskNotice.NextOccurrence -> resources.getString(R.string.next_occurrence_due, displayDate(notice.date))
            })
        }
    }
    LaunchedEffect(model.recentDeletion) {
        val deletion = model.recentDeletion ?: return@LaunchedEffect
        snackbar.currentSnackbarData?.dismiss()
        if (snackbar.showSnackbar(resources.getString(deletion.message), undo, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed)
            model.undoDeletion(deletion.token)
        model.dismissUndo(deletion.token)
    }
    Box(Modifier.fillMaxSize()) {
        if (board == null) {
            Surface(Modifier.fillMaxSize()) {
                Box(contentAlignment = Alignment.Center) {
                    if (model.busy) CircularProgressIndicator()
                    else TextButton(onClick = model::refresh) { Text(stringResource(R.string.retry)) }
                }
            }
        } else {
            OrganizerNavigation(stack, entryProvider {
                entry<Home> {
                    ListsHome(board, model, openList = { stack.openFrom(Home, Collection(it)) },
                        settings = { stack.openFrom(Home, Settings) }, search = { stack.openFrom(Home, Search) },
                          calendarFiles = { stack.openFrom(Home, CalendarExchange) }, accounts = { stack.openFrom(Home, Accounts) },
                          hasAccounts = dav.entries.isNotEmpty(), layout = board.homeLayout)
                }
                entry<Search> { SearchScreen(board, model, { stack.backFrom(Search) }) { stack.openFrom(Search, Detail(it)) } }
                entry<Collection> { route ->
                    CollectionScreen(board, model, route.id, { stack.backFrom(route) }, openTask = { stack.openFrom(route, Detail(it)) },
                        snackbar = { if (stack.lastOrNull() == route) SnackbarHost(snackbar) })
                }
                entry<Detail> { route ->
                    ListColorTheme(board, board.task(route.id)?.listId ?: TaskViews.all) {
                        TaskDetail(board, route.id, model) { stack.backFrom(route) }
                    }
                }
                entry<Settings> { SettingsScreen(board, model, accounts = { stack.openFrom(Settings, Accounts) },
                    calendarFiles = { stack.openFrom(Settings, CalendarExchange) }, licenses = { stack.openFrom(Settings, Licenses) },
                    accountCount = dav.entries.size.takeIf { dav.ready },
                    pausedListCount = dav.entries.filter { it.paused }.sumOf { it.lists.size },
                    back = { stack.backFrom(Settings) }) }
                entry<Licenses> { LicensesScreen({ stack.backFrom(Licenses) }) { stack.openFrom(Licenses, LicenseDetail(it)) } }
                entry<LicenseDetail> { route -> LicenseDetailScreen(route.item) { stack.backFrom(route) } }
                entry<Accounts> { DavAccountsScreen(dav, taskCount = board::countInCollection, back = { stack.backFrom(Accounts) }) }
                entry<CalendarExchange> { CalendarFilesScreen(board, model) { stack.backFrom(CalendarExchange) } }
            })
        }
        if (stack.lastOrNull() !is Collection) {
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding())
        }
    }
    if (model.failed) AlertDialog(onDismissRequest = model::dismissError,
        title = { Text(stringResource(R.string.storage_error)) },
        text = { Text(stringResource(R.string.storage_error_help)) },
        confirmButton = { TextButton(onClick = model::dismissError) { Text(stringResource(R.string.okay)) } })
}
