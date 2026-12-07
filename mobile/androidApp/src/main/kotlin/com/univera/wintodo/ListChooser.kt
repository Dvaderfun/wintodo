package com.univera.wintodo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.TaskBoard
import com.univera.wintodo.shared.ListGroup
import com.univera.wintodo.shared.TaskViews
import java.text.NumberFormat

@Composable
internal fun ListChooser(board: TaskBoard, openList: (String) -> Unit, settings: () -> Unit, search: () -> Unit,
    state: LazyListState, newList: (String?) -> Unit, newGroup: () -> Unit, calendarFiles: () -> Unit,
    accounts: () -> Unit, hasAccounts: Boolean, groupHeading: @Composable (ListGroup, (String?) -> Unit) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var workspaceOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = workspaceOpen) { workspaceOpen = false }
    fun leave(action: () -> Unit) { workspaceOpen = false; action() }
    fun visit(id: String) = leave { openList(id) }
    fun createList(group: String?) = leave { newList(group) }
    // Opening the menu from a long, scrolled list must reveal its actions without losing the user's place.
    val scrollState = if (workspaceOpen) rememberLazyListState() else state
    val defaultList = remember(board.collections) { board.collections.firstOrNull { it.isDefault } }
    val personal = remember(board.navigationCollections) { board.navigationCollections.filterNot { it.isDefault }.groupBy { it.groupId } }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    Scaffold(containerColor = colors.surface) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                WorkspaceHeader(workspaceOpen, hasAccounts, { workspaceOpen = !workspaceOpen }, { leave(search) })
                LazyColumn(Modifier.weight(1f), state = scrollState, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                    item(key = "workspaceActions", contentType = "workspace") {
                        AnimatedVisibility(workspaceOpen) {
                            WorkspaceActions(settings = { leave(settings) }, calendarFiles = { leave(calendarFiles) },
                                accounts = { leave(accounts) }, hasAccounts = hasAccounts)
                        }
                    }
                    items(smartLists, key = { it.first }, contentType = { "destination" }) { (id, icon) ->
                        ChooserRow(if (id == TaskViews.all) stringResource(R.string.chooser_all) else viewName(board, id),
                            board.count(id), numbers, { visit(id) }, completed = id == TaskViews.completed) {
                            DestinationMark(listAccent(smartListTone(id), board.listColorMode, colors),
                                if (id == TaskViews.all) R.drawable.ic_all else icon, compact = true)
                        }
                    }
                    defaultList?.let { list -> item(key = "list:${list.id}", contentType = "destination") {
                        ChooserRow(viewName(board, list.id), board.count(list.id), numbers, { visit(list.id) }) {
                            DestinationMark(listAccent(list.tone, board.listColorMode, colors), R.drawable.ic_home,
                                list.emoji, compact = true)
                        }
                    } }
                    if (personal.isNotEmpty() || board.groups.isNotEmpty()) item(key = "personalDivider", contentType = "divider") {
                        HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), color = colors.outlineVariant)
                    }
                    (listOf(null) + board.groups).forEach { group ->
                        val members = personal[group?.id].orEmpty()
                        if (group != null) item(key = "group:${group.id}", contentType = "group") {
                            groupHeading(group, ::createList)
                        }
                        items(members, key = { "list:${it.id}" }, contentType = { "destination" }) { list ->
                            ChooserRow(list.name, board.count(list.id), numbers, { visit(list.id) }) {
                                DestinationMark(listAccent(list.tone, board.listColorMode, colors), R.drawable.ic_lists,
                                    list.emoji, compact = true)
                            }
                        }
                    }
                }
                HomeCreationBar({ createList(null) }, { leave(newGroup) })
            }
        }
    }
}

@Composable
private fun WorkspaceHeader(expanded: Boolean, hasAccounts: Boolean, toggle: () -> Unit, search: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.chooser_workspace_menu)
    val state = stringResource(if (expanded) R.string.workspace_expanded else R.string.workspace_collapsed)
    val rotation by animateFloatAsState(if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), label = "Workspace disclosure")
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = toggle)
            .semantics { contentDescription = label; stateDescription = state }
            .heightIn(min = 64.dp).padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_glide), contentDescription = null, modifier = Modifier.requiredSize(56.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.app_name), Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(20.dp).rotate(rotation), tint = colors.onSurfaceVariant)
                }
                Text(stringResource(if (hasAccounts) R.string.dav_workspace_subtitle else R.string.chooser_device),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        IconButton(onClick = search) {
            Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search), tint = colors.primary)
        }
    }
}

@Composable
private fun WorkspaceActions(settings: () -> Unit, calendarFiles: () -> Unit, accounts: () -> Unit, hasAccounts: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 8.dp).clip(MaterialTheme.shapes.extraLarge),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        WorkspaceAction(if (hasAccounts) R.drawable.ic_account_manage else R.drawable.ic_plus,
            stringResource(if (hasAccounts) R.string.dav_accounts else R.string.workspace_add_account), accounts)
        WorkspaceAction(R.drawable.ic_calendar, stringResource(R.string.calendar_files), calendarFiles)
        WorkspaceAction(R.drawable.ic_settings, stringResource(R.string.settings), settings)
    }
}

@Composable
private fun WorkspaceAction(icon: Int, label: String, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, shape = MaterialTheme.shapes.extraSmall, color = colors.surfaceContainer) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = colors.primary)
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun ChooserRow(name: String, count: Int, numbers: NumberFormat, open: () -> Unit,
    completed: Boolean = false, mark: @Composable () -> Unit) {
    val countLabel = pluralStringResource(if (completed) R.plurals.finished_tasks else R.plurals.active_tasks, count, count)
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = open)
        .semantics { stateDescription = countLabel }
        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(32.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) { mark() }
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (count > 0) {
            Text(numbers.format(count), Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
