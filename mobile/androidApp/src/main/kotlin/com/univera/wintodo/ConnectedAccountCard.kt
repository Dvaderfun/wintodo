package com.univera.wintodo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
internal fun ConnectedAccountCard(entry: AccountEntry, activeListId: String?, busy: Boolean,
    choose: () -> Unit, manage: () -> Unit, disconnect: () -> Unit,
    taskCount: (String) -> Int? = { null }, includeInTasks: (String, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = if (entry.managed) stringResource(R.string.dav_cloud_name) else entry.username
    val subtitle = if (entry.managed) entry.displayName else entry.host
    var expanded by rememberSaveable(entry.id) { mutableStateOf(entry.lists.size <= 3) }
    var menu by remember { mutableStateOf(false) }
    val active = entry.lists.firstOrNull { it.listId == activeListId }
    val canonical = if (entry.managed) entry.endpoint + entry.username + "/tasks/" else null
    val sorted = remember(entry.lists, canonical) { entry.lists.sortedWith(compareBy({ it.href != canonical }, { it.name.lowercase() }, { it.href })) }
    val nameCounts = remember(sorted) { sorted.groupingBy { it.name.lowercase() }.eachCount() }
    val duplicateNumbers = remember(sorted, canonical) {
        sorted.filter { it.href != canonical }.groupBy { it.name.lowercase() }.values
            .filter { it.size > 1 }.flatMap { group -> group.mapIndexed { i, list -> list.listId to i + 1 } }.toMap()
    }
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(if (entry.managed) R.drawable.ic_cloud_sync else R.drawable.ic_server)
                Column(Modifier.weight(1f)) {
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Glyph(R.drawable.ic_more, label = stringResource(R.string.dav_account_actions, subtitle ?: title)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(if (entry.managed) R.string.cloud_check_again else R.string.dav_update_login)) },
                            enabled = !entry.paused && !busy, onClick = { menu = false; manage() })
                        DropdownMenuItem(text = { Text(stringResource(if (entry.managed) R.string.dav_cloud_local_disconnect else R.string.dav_disconnect)) },
                            enabled = !busy, onClick = { menu = false; disconnect() })
                    }
                }
            }
            if (entry.paused || sorted.isEmpty()) Text(stringResource(if (entry.paused) R.string.dav_cloud_registration_unavailable else R.string.dav_no_linked_account_lists),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if (sorted.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
                val state = stringResource(if (expanded) R.string.dav_expanded else R.string.dav_collapsed)
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }.semantics { stateDescription = state }
                    .heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.settings_synced_lists,sorted.size,sorted.size), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Glyph(R.drawable.ic_expand, Modifier.size(20.dp).rotate(if (expanded) 180f else 0f))
                }
                if (!expanded && active != null) Column(Modifier.padding(horizontal = 16.dp)) {
                    DavListActivity(stringResource(R.string.dav_syncing_named_list, active.name))
                }
                if (expanded) for (list in sorted) key(list.listId) {
                    val included = list.listId in entry.includedInTasks
                    val number = duplicateNumbers[list.listId]
                    val kind = when {
                        list.href == canonical -> stringResource(R.string.dav_cloud_builtin)
                        number != null -> stringResource(R.string.dav_custom_number, number)
                        nameCounts.getValue(list.name.lowercase()) > 1 -> stringResource(R.string.dav_custom_list)
                        else -> null
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(if (list.href == canonical) R.drawable.ic_home else R.drawable.ic_lists, Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(list.name, style = MaterialTheme.typography.bodyLarge)
                            val count = taskCount(list.listId)?.let { pluralStringResource(R.plurals.dav_open_task_count, it, it) }
                            val detail = listOfNotNull(kind, count).joinToString(stringResource(R.string.dav_row_separator))
                            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            if (included) Text(stringResource(R.string.dav_grouped_on_phone), style = MaterialTheme.typography.labelMedium)
                            if (list.listId == activeListId) DavListActivity(stringResource(R.string.dav_syncing_list))
                        }
                        if (entry.managed && entry.canGroupTasks && !entry.paused && list.href != canonical) {
                            var confirm by rememberSaveable { mutableStateOf(false) }
                            val label = stringResource(if (included) R.string.dav_show_separately else R.string.dav_include_in_tasks)
                            val specific = if (number == null) list.name else stringResource(R.string.dav_named_custom, list.name, number)
                            IconButton(enabled = !busy, onClick = { confirm = true }) {
                                Glyph(R.drawable.ic_more, label = stringResource(R.string.dav_list_display_options, specific))
                            }
                            if (confirm) AlertDialog(onDismissRequest = { confirm = false },
                                title = { Text(specific) },
                                text = { Text(stringResource(if (included) R.string.dav_ungroup_explanation else R.string.dav_group_explanation)) },
                                confirmButton = { TextButton(enabled = !busy, onClick = {
                                    confirm = false; includeInTasks(list.listId, !included)
                                }) { Text(label) } },
                                dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } })
                        }
                    }
                }
            }
            SyncActionRow(stringResource(if (sorted.isEmpty()) R.string.dav_choose_lists else R.string.dav_choose_more_lists),
                R.drawable.ic_lists, !entry.paused && !busy, choose)
        }
    }
}
