package com.univera.wintodo

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.DavChoice
import com.univera.wintodo.shared.DavConflictVersion
import com.univera.wintodo.shared.MobileRepeatRule
import java.util.Date

@Composable
private fun DavSetupChoice(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = change)
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Checkbox(checked, null)
    }
}

private enum class AccountPage { Overview, Choose, Cloud, Custom, EditCloud, EditCustom }

@Composable
internal fun DavAccountsScreen(dav: DavAccounts, back: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(AccountPage.Overview) }
    var managedAccount by rememberSaveable { mutableStateOf<String?>(null) }
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    // Never put an app password into an Activity saved-state bundle.
    val password = remember { TextFieldState() }
    fun clearPassword() = password.edit { replace(0, length, "") }
    var disconnect by remember { mutableStateOf<AccountEntry?>(null) }
    var review by remember { mutableStateOf<TaskConflict?>(null) }
    val found = dav.found
    val current = if (page == AccountPage.Overview && dav.ready && dav.entries.isEmpty()) AccountPage.Choose else page
    val managedEntry = dav.entries.singleOrNull { it.id == managedAccount && it.managed && !it.paused }
    val cloud = if (managedSyncAvailable && (current == AccountPage.Cloud || (current == AccountPage.EditCloud && managedEntry != null)))
        rememberManagedCloudController(if (current == AccountPage.EditCloud) managedEntry?.username else null) else null
    fun navigate(next: AccountPage) {
        clearPassword(); dav.clearDiscovery(); dav.clearMessage(); page = next
    }
    val cancel: () -> Unit = {
        when {
            found != null -> { dav.clearDiscovery(); dav.clearMessage(); clearPassword() }
            current == AccountPage.Cloud || current == AccountPage.Custom -> navigate(AccountPage.Choose)
            current == AccountPage.EditCustom || current == AccountPage.EditCloud ||
                (current == AccountPage.Choose && dav.entries.isNotEmpty()) -> navigate(AccountPage.Overview)
            else -> back()
        }
    }
    LaunchedEffect(dav) { if (!dav.ready && !dav.working) dav.foreground() }
    DisposableEffect(dav) { onDispose { dav.clearDiscovery() } }
    BackHandler(enabled = found != null || (current != AccountPage.Overview && current != AccountPage.Choose) ||
        (current == AccountPage.Choose && dav.entries.isNotEmpty()), onBack = cancel)
    Page(stringResource(when { found != null -> R.string.dav_choose_lists
        current == AccountPage.Choose -> R.string.workspace_add_account
        current == AccountPage.Custom || current == AccountPage.EditCustom -> R.string.dav_custom_server
        current == AccountPage.Cloud || current == AccountPage.EditCloud -> R.string.dav_cloud_name
        else -> R.string.dav_accounts }), cancel) { modifier ->
        val scroll = key(current, found != null) { rememberScrollState() }
        Column(modifier.verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (dav.working) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (dav.message != 0) Text(stringResource(dav.message),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (dav.message == R.string.dav_network_error && (current == AccountPage.Custom || current == AccountPage.EditCustom ||
                    (current == AccountPage.Overview && dav.entries.any { !it.managed })))
                DavLocalNetworkAccess(server, connectionFailed = true)
            if (dav.blockedPublication != null) TextButton(onClick = dav::chooseNewCalendarAddress, enabled = !dav.working) {
                Text(stringResource(R.string.dav_use_new_address))
            }
            when {
                found != null -> {
                    var selected by remember(found) { mutableStateOf(dav.suggested) }
                    var publish by remember(found) { mutableStateOf(emptySet<String>()) }
                    var empty by remember(found) { mutableStateOf(false) }
                    var reviewingUpload by remember(found) { mutableStateOf(false) }
                    val uploads = dav.publishable.filter { it.id in publish }
                    val where = if (dav.managedTarget) stringResource(R.string.dav_cloud_owner,dav.targetUser.takeLast(8),dav.targetHost)
                        else stringResource(R.string.dav_account_destination,dav.targetUser,dav.targetHost)
                    val nameCounts = remember(found) { found.groupingBy { it.name }.eachCount() }
                    Text(stringResource(R.string.dav_choose_hint), style = MaterialTheme.typography.bodyMedium)
                    if (found.isNotEmpty()) Text(stringResource(R.string.dav_download_lists), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (calendar in found) {
                            val linked = calendar.url in dav.subscribed
                            val checked = linked || calendar.url in selected
                            Surface(shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !dav.working && !linked, role = Role.Checkbox,
                                    onValueChange = { selected = if (it) selected + calendar.url else selected - calendar.url })
                                    .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(calendar.name)
                                        if (nameCounts.getValue(calendar.name) > 1) Text(calendar.url, style = MaterialTheme.typography.bodySmall)
                                        if (linked) Text(stringResource(R.string.dav_already_linked), style = MaterialTheme.typography.bodySmall)
                                    }
                                    Checkbox(checked, null)
                                }
                            }
                        }
                    }
                    val home = dav.calendarHome
                    if (home != null) {
                        if (dav.publishable.isNotEmpty()) {
                            Text(stringResource(R.string.dav_publish_lists), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.dav_publish_hint, where), style = MaterialTheme.typography.bodyMedium)
                        }
                        for (local in dav.publishable) {
                            val count = local.taskCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                            DavSetupChoice(pluralStringResource(R.plurals.dav_publish_count, count, local.name, count),
                                local.id in publish, !dav.working) {
                                if (it) empty = false
                                publish = if (it) publish + local.id else publish - local.id
                            }
                        }
                        if (dav.offerEmpty) DavSetupChoice(stringResource(R.string.dav_create_empty), empty, !dav.working) {
                            if (it) publish = emptySet()
                            empty = it
                        }
                    }
                    val canConfirm = selected.isNotEmpty() || found.any { it.url in dav.subscribed } || uploads.isNotEmpty() || (dav.offerEmpty && empty)
                    val connect = {
                        dav.connect(selected + dav.subscribed, publish, empty) { page = AccountPage.Overview; server = ""; user = ""; clearPassword() }
                    }
                    Button(onClick = { if (uploads.isEmpty()) connect() else reviewingUpload = true }, modifier = Modifier.fillMaxWidth(),
                        enabled = canConfirm && !dav.working) { Text(stringResource(if (uploads.isEmpty()) R.string.dav_confirm else R.string.dav_review_upload)) }
                    if (reviewingUpload && uploads.isNotEmpty()) AlertDialog(onDismissRequest = { reviewingUpload = false },
                        title = { Text(stringResource(R.string.dav_upload_title)) },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.dav_upload_detail,where))
                                for (list in uploads) {
                                    val count = list.taskCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                                    Text(pluralStringResource(R.plurals.dav_publish_count,count,list.name,count),
                                        style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { reviewingUpload = false; connect() }, enabled = !dav.working) {
                            Text(stringResource(R.string.dav_upload_confirm))
                        } },
                        dismissButton = { TextButton(onClick = { reviewingUpload = false }) { Text(stringResource(R.string.dav_back_to_lists)) } })
                }
                !dav.ready -> if (!dav.working) TextButton(onClick = dav::foreground) { Text(stringResource(R.string.retry)) }
                current == AccountPage.Choose -> AccountChoices(!dav.working, { navigate(AccountPage.Cloud) },
                    { server = ""; user = ""; navigate(AccountPage.Custom) })
                current == AccountPage.Cloud || current == AccountPage.EditCloud -> ManagedSyncEntry(dav,cloud) {
                    navigate(AccountPage.Overview); dav.foreground()
                }
                current == AccountPage.Custom || current == AccountPage.EditCustom -> {
                    Text(stringResource(R.string.dav_sign_in_hint), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), enabled = !dav.working, singleLine = true,
                        label = { Text(stringResource(R.string.dav_server)) }, placeholder = { Text("https://") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), enabled = !dav.working, singleLine = true,
                        label = { Text(stringResource(R.string.dav_username)) })
                    OutlinedSecureTextField(password, Modifier.fillMaxWidth(), enabled = !dav.working,
                        label = { Text(stringResource(R.string.dav_password)) })
                    if (dav.message != R.string.dav_network_error) DavLocalNetworkAccess(server, connectionFailed = false)
                    Button(onClick = { dav.discover(server, user, password.text.toString()) },
                        enabled = !dav.working && server.isNotBlank() && user.isNotBlank() && password.text.isNotEmpty()) {
                        Text(stringResource(R.string.dav_find))
                    }
                }
                else -> {
                    val count = dav.entries.filterNot { it.paused }.sumOf { it.lists.size }
                    SyncStatusCard(if (count == 0) stringResource(R.string.dav_no_links) else pluralStringResource(R.plurals.settings_synced_lists,count,count),
                        stringResource(if (count == 0) R.string.dav_no_links_hint else R.string.dav_manage_hint)) {
                        if (count > 0) {
                            if (dav.lastSync != 0L) Text(stringResource(R.string.dav_last_sync, DateUtils.formatDateTime(LocalContext.current,
                                dav.lastSync, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)), style = MaterialTheme.typography.labelLarge)
                            Button(onClick = { dav.clearMessage(); dav.syncNow() }, enabled = !dav.working) { Text(stringResource(R.string.dav_sync_now)) }
                        }
                    }
                    for (skipped in dav.skippedLists) Text(pluralStringResource(R.plurals.dav_skipped_list,
                        skipped.count, skipped.list.name, skipped.count), style = MaterialTheme.typography.bodyMedium)
                    dav.entries.forEach { entry ->
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(if (entry.managed) stringResource(R.string.dav_cloud_name) else entry.username, style = MaterialTheme.typography.titleMedium)
                                Text(if (entry.managed) stringResource(R.string.dav_cloud_owner,entry.username.takeLast(8),entry.host)
                                    else entry.host, style = MaterialTheme.typography.bodyMedium)
                                if (entry.paused) Text(stringResource(R.string.dav_cloud_registration_unavailable),
                                    style = MaterialTheme.typography.bodyMedium)
                                if (entry.lists.isEmpty()) Text(stringResource(R.string.dav_no_linked_account_lists), style = MaterialTheme.typography.bodyMedium)
                                else {
                                    Text(stringResource(R.string.dav_connected_lists), Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge)
                                    Text(entry.lists.joinToString("\n") { it.name }, style = MaterialTheme.typography.bodyMedium)
                                }
                                OutlinedButton(onClick = { dav.clearMessage(); dav.chooseMore(entry.id) }, enabled = !dav.working && !entry.paused) {
                                    Text(stringResource(if (entry.lists.isEmpty()) R.string.dav_choose_lists else R.string.dav_choose_more_lists))
                                }
                                if (entry.managed) TextButton(onClick = { managedAccount = entry.id; navigate(AccountPage.EditCloud) },
                                    enabled = !dav.working && !entry.paused) { Text(stringResource(R.string.cloud_check_again)) }
                                else TextButton(onClick = {
                                    server = entry.endpoint; user = entry.username; navigate(AccountPage.EditCustom)
                                }, enabled = !dav.working) { Text(stringResource(R.string.dav_update_login)) }
                                TextButton(onClick = { disconnect = entry }, enabled = !dav.working) {
                                    Text(stringResource(if (entry.managed) R.string.dav_cloud_local_disconnect else R.string.dav_disconnect))
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = { navigate(AccountPage.Choose) },
                        enabled = !dav.working) { Text(stringResource(R.string.workspace_add_account)) }
                    dav.conflicts.forEach { issue ->
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(issue.item.title, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.dav_conflict_hint, issue.list.name), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { review = issue }, enabled = !dav.working) { Text(stringResource(R.string.dav_compare)) }
                            }
                        }
                    }
                }
            }
        }
    }
    disconnect?.let { entry -> AlertDialog(onDismissRequest = { disconnect = null }, title = { Text(stringResource(R.string.dav_disconnect)) },
        text = { Text(if (entry.managed) stringResource(R.string.dav_cloud_disconnect_hint)
            else stringResource(R.string.dav_disconnect_hint, entry.username, entry.host)) },
        confirmButton = { TextButton(onClick = { disconnect = null; dav.disconnect(entry.id) }) { Text(stringResource(R.string.dav_disconnect)) } },
        dismissButton = { TextButton(onClick = { disconnect = null }) { Text(stringResource(R.string.cancel)) } }) }
    review?.let { issue -> DavConflictReview(issue, !dav.working, dismiss = { review = null }) { choice ->
        review = null
        dav.resolve(issue, choice)
    } }
}

@Composable
internal fun DavConflictReview(issue: TaskConflict, enabled: Boolean, dismiss: () -> Unit, apply: (DavChoice) -> Unit) {
    val item = issue.item
    var choice by remember(item) { mutableStateOf<DavChoice?>(null) }
    val deleting = when (choice) { DavChoice.LOCAL -> item.localVersion == null; DavChoice.REMOTE -> item.remoteVersion == null; null -> false }
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.dav_compare)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.dav_compare_hint, issue.list.name), style = MaterialTheme.typography.bodyMedium)
                if (item.localVersion != null && item.localVersion == item.remoteVersion)
                    Text(stringResource(R.string.dav_matching_details), style = MaterialTheme.typography.bodySmall)
                DavVersionOption(R.string.dav_on_phone, item.localVersion, item.remoteVersion, choice == DavChoice.LOCAL) { choice = DavChoice.LOCAL }
                DavVersionOption(R.string.dav_on_server, item.remoteVersion, item.localVersion, choice == DavChoice.REMOTE) { choice = DavChoice.REMOTE }
                item.requiredParent?.let { parent ->
                    val server = item.remoteVersion != null
                    Text(stringResource(if (server) R.string.dav_keep_step_parent else R.string.dav_keep_phone_step_parent,
                        (if (server) item.remoteVersion else item.localVersion)?.parentTitle ?: parent.uid),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(onClick = { choice?.let(apply) }, enabled = enabled && choice != null) {
                Text(stringResource(when {
                    deleting -> R.string.dav_keep_deletion
                    choice == DavChoice.LOCAL -> R.string.dav_keep_phone
                    choice == DavChoice.REMOTE -> R.string.dav_keep_server
                    else -> R.string.dav_keep_version
                }))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun DavVersionOption(label: Int, version: DavConflictVersion?, other: DavConflictVersion?, selected: Boolean, select: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerHighest) {
        Column(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = select).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RadioButton(selected, onClick = null)
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
            }
            if (version == null) Text(stringResource(R.string.dav_deleted_version), style = MaterialTheme.typography.titleMedium)
            else {
                Text(version.title, style = MaterialTheme.typography.titleMedium)
                val none = stringResource(R.string.dav_not_set)
                if (version.notes != other?.notes.orEmpty()) DavField(R.string.notes, version.notes.ifEmpty { none })
                if (version.completed != (other?.completed ?: false))
                    Text(stringResource(if (version.completed) R.string.completed else R.string.dav_open_task))
                if (version.important != (other?.important ?: false))
                    Text(stringResource(if (version.important) R.string.important else R.string.dav_not_important))
                if (version.dueDate != other?.dueDate) DavField(R.string.due_date, version.dueDate?.let { displayDate(it) } ?: none)
                if (version.pinnedOn != other?.pinnedOn) DavField(R.string.dav_my_day_pin, version.pinnedOn?.let { displayDate(it) } ?: none)
                if (version.reminderAtMillis != other?.reminderAtMillis) {
                    val ctx = LocalContext.current
                    DavField(R.string.remind_me, version.reminderAtMillis?.let {
                        DateUtils.formatDateTime(ctx, it, DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
                    } ?: none)
                }
                if (version.repeatRule != other?.repeatRule) {
                    val rule = version.repeatRule?.let(MobileRepeatRule::parse)
                    DavField(R.string.repeat_task, if (rule != null) repeatLabel(rule) else none)
                }
                if (version.parentId != null || other?.parentId != null) {
                    val id = version.parentId
                    val title = version.parentTitle
                    val parent = when {
                        id == null -> stringResource(R.string.dav_top_level)
                        title == null -> id
                        id != other?.parentId && title == other?.parentTitle -> stringResource(R.string.dav_parent_identifier, title, id)
                        else -> title
                    }
                    DavField(R.string.dav_parent_task, parent)
                }
            }
        }
    }
}

@Composable
private fun DavField(label: Int, value: String) {
    Text(stringResource(R.string.dav_version_field, stringResource(label), value), style = MaterialTheme.typography.bodyMedium)
}
