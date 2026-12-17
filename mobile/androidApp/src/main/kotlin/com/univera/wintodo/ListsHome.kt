package com.univera.wintodo

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
@Composable
internal fun Page(title: String, back: (() -> Unit)? = null, subtitle: String? = null, listHeading: Boolean = false, action: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit) {
    val expandedBar = subtitle != null && LocalWindowInfo.current.containerDpSize.height >= 480.dp
    val scroll = if (expandedBar) TopAppBarDefaults.exitUntilCollapsedScrollBehavior() else null
    val navigation: @Composable () -> Unit = {
        if (back != null) IconButton(onClick = back) { Glyph(R.drawable.ic_back, label = stringResource(R.string.back)) }
    }
    val heading: @Composable () -> Unit = {
        // Keep the app bar's typography and collapse sizing; use the expressive heading weight on lists.
        Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (listHeading) MaterialTheme.typography.titleMediumEmphasized.fontWeight else null,
            color = if (listHeading) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
    Scaffold(modifier = if (scroll != null) Modifier.nestedScroll(scroll.nestedScrollConnection) else Modifier, topBar = {
        if (subtitle != null) {
            val colors = MaterialTheme.colorScheme
            val date: @Composable () -> Unit = { Text(subtitle, color = colors.onSurfaceVariant) }
            val barColors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainerLow,
                scrolledContainerColor = colors.surfaceContainer)
            if (expandedBar) MediumFlexibleTopAppBar(title = heading, subtitle = date, navigationIcon = navigation,
                actions = { action() }, colors = barColors, scrollBehavior = scroll)
            else TopAppBar(title = heading, subtitle = date, navigationIcon = navigation, actions = { action() }, colors = barColors)
        } else TopAppBar(title = heading,
            navigationIcon = navigation, actions = { action() })
    }) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.TopCenter) {
            content(Modifier.widthIn(max = 720.dp).fillMaxWidth())
        }
    }
}

@Composable
internal fun Glyph(icon: Int, modifier: Modifier = Modifier, label: String? = null) {
    Icon(painterResource(icon), contentDescription = label, modifier = modifier)
}

@Composable
internal fun viewName(board: TaskBoard, view: String): String = when (view) {
    TaskViews.myDay -> stringResource(R.string.my_day)
    TaskViews.important -> stringResource(R.string.important)
    TaskViews.planned -> stringResource(R.string.planned)
    TaskViews.all -> stringResource(R.string.all_tasks)
    TaskViews.completed -> stringResource(R.string.completed)
    else -> board.collection(view)?.takeUnless { it.isDefault }?.name ?: stringResource(R.string.tasks)
}

@Composable
internal fun SectionTitle(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

internal val smartLists = listOf(
    TaskViews.myDay to R.drawable.ic_day,
    TaskViews.important to R.drawable.ic_star_outline,
    TaskViews.planned to R.drawable.ic_calendar,
    TaskViews.all to R.drawable.ic_lists,
    TaskViews.completed to R.drawable.ic_done,
)

private enum class HomeCreation { List, Group, RenameGroup }

@Composable
internal fun ListsHome(board: TaskBoard, model: TasksViewModel, openList: (String) -> Unit, settings: () -> Unit,
    search: () -> Unit, calendarFiles: () -> Unit, accounts: () -> Unit, hasAccounts: Boolean = false,
    layout: HomeLayout = HomeLayout.LIST) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var creating by rememberSaveable { mutableStateOf<HomeCreation?>(null) }
    var groupId by rememberSaveable { mutableStateOf<String?>(null) }
    var removingGroup by rememberSaveable { mutableStateOf<String?>(null) }
    val newList: (String?) -> Unit = { groupId = it; creating = HomeCreation.List }
    val newGroup = { creating = HomeCreation.Group }
    val heading: @Composable (ListGroup, (String?) -> Unit) -> Unit = { group, addList ->
        HomeGroupHeading(group, addList, rename = { groupId = group.id; creating = HomeCreation.RenameGroup },
            remove = { removingGroup = group.id })
    }
    if (layout == HomeLayout.CLASSIC) ClassicListsHome(board, openList, settings, search, listState, newList, newGroup, heading)
    else ListChooser(board, openList, settings, search, listState, newList, newGroup, calendarFiles, accounts, hasAccounts, heading)
    board.groups.find { it.id == removingGroup }?.let { group ->
        val close = { if (!model.busy) removingGroup = null }
        AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.remove_group_named, group.name)) },
            text = { Text(stringResource(R.string.remove_group_hint)) },
            confirmButton = { TextButton(enabled = !model.busy, onClick = {
                model.submit(onSuccess = { removingGroup = null }, scheduleSync = false) { removeGroup(group.id) }
            }) { Text(stringResource(R.string.remove_group)) } },
            dismissButton = { TextButton(enabled = !model.busy, onClick = close) { Text(stringResource(R.string.cancel)) } })
    }
    creating?.let { kind ->
        var name by rememberSaveable(kind, groupId) {
            mutableStateOf(if (kind == HomeCreation.RenameGroup) board.groups.find { it.id == groupId }?.name.orEmpty() else "")
        }
        val focus = remember { FocusRequester() }
        val close = { if (!model.busy) creating = null }
        val submit = {
            if (name.isNotBlank() && !model.busy) {
                if (kind == HomeCreation.RenameGroup) {
                    val id = groupId
                    if (id != null) model.submit(onSuccess = { creating = null }, scheduleSync = false) { renameGroup(id, name) }
                } else if (kind == HomeCreation.Group) {
                    val previousCount = listState.layoutInfo.totalItemsCount
                    model.submit(onSuccess = {
                        creating = null
                        // New groups are appended. Reveal the new header and its Add list action.
                        scope.launch {
                            val count = snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > previousCount }
                            listState.animateScrollToItem(count - 1)
                        }
                    }) { createGroup(name) }
                } else model.submit(onSuccess = { next -> creating = null; openList(next.collections.last().id) }) {
                    createList(name, groupId)
                }
            }
        }
        val title = when {
            kind == HomeCreation.RenameGroup -> stringResource(R.string.rename_group)
            kind == HomeCreation.Group -> stringResource(R.string.new_group)
            groupId == null -> stringResource(R.string.new_list)
            else -> stringResource(R.string.add_list_to_group, board.groups.firstOrNull { it.id == groupId }?.name.orEmpty())
        }
        AlertDialog(onDismissRequest = close, title = { Text(title) },
            text = { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().focusRequester(focus),
                enabled = !model.busy, singleLine = true,
                label = { Text(stringResource(if (kind == HomeCreation.List) R.string.list_name else R.string.group_name)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() }))
                LaunchedEffect(Unit) { focus.requestFocus() }
            },
            confirmButton = { TextButton(enabled = !model.busy && name.isNotBlank(), onClick = submit) {
                Text(stringResource(if (kind == HomeCreation.RenameGroup) R.string.save else R.string.create))
            } },
            dismissButton = { TextButton(onClick = close, enabled = !model.busy) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun HomeGroupHeading(group: ListGroup, newList: (String?) -> Unit, rename: () -> Unit, remove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(group.name, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = { newList(group.id) }, modifier = Modifier.size(48.dp)) {
            Glyph(R.drawable.ic_plus, label = stringResource(R.string.add_list_to_group, group.name))
        }
        Box {
            IconButton(onClick = { menu = true }) { Glyph(R.drawable.ic_more, label = stringResource(R.string.group_actions, group.name)) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.rename_group)) }, onClick = { menu = false; rename() })
                DropdownMenuItem(text = { Text(stringResource(R.string.remove_group)) }, onClick = { menu = false; remove() })
            }
        }
    }
}

@Composable
internal fun HomeCreationBar(newList: () -> Unit, newGroup: () -> Unit) {
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = newList, modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            Glyph(R.drawable.ic_plus)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.new_list), style = MaterialTheme.typography.titleSmall)
        }
        IconButton(onClick = newGroup, modifier = Modifier.size(48.dp),
            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
            Glyph(R.drawable.ic_new_group, label = stringResource(R.string.new_group))
        }
    }
}

@Composable
private fun ClassicListsHome(board: TaskBoard, openList: (String) -> Unit, settings: () -> Unit, search: () -> Unit,
    state: LazyListState, newList: (String?) -> Unit, newGroup: () -> Unit,
    groupHeading: @Composable (ListGroup, (String?) -> Unit) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val listsByGroup = remember(board) { board.navigationCollections.groupBy { it.groupId } }
    Page(stringResource(R.string.lists_home), action = {
        IconButton(onClick = search) { Glyph(R.drawable.ic_search, label = stringResource(R.string.search)) }
        IconButton(onClick = settings) { Glyph(R.drawable.ic_settings, label = stringResource(R.string.settings)) }
    }) { modifier ->
        Column(modifier.fillMaxHeight()) {
            LazyColumn(Modifier.weight(1f), state = state, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                items(smartLists, key = { it.first }, contentType = { "smartList" }) { (id, icon) ->
                    val myDay = id == TaskViews.myDay
                    val accent = listAccent(smartListTone(id), board.listColorMode, colors)
                    HomeListRow(
                        name = viewName(board, id), count = board.count(id), completed = id == TaskViews.completed,
                        subtitle = if (myDay) displayDate(board.today, full = true) else null,
                        highlight = if (myDay) accent else null, onClick = { openList(id) },
                    ) {
                        if (myDay) Glyph(icon) else DestinationMark(accent, icon)
                    }
                }
                item(key = "myLists", contentType = "heading") {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { SectionTitle(stringResource(R.string.my_lists)) }
                }
                (listOf(null) + board.groups).forEach { group ->
                    val members = listsByGroup[group?.id].orEmpty()
                    if (group != null) item(key = "group:${group.id}", contentType = "group") {
                        groupHeading(group, newList)
                    }
                    items(members, key = TaskCollection::id, contentType = { "personalList" }) { list ->
                        HomeListRow(viewName(board, list.id), board.count(list.id), onClick = { openList(list.id) }) {
                            DestinationMark(listAccent(list.tone, board.listColorMode, colors),
                                if (list.isDefault) R.drawable.ic_home else R.drawable.ic_lists, list.emoji)
                        }
                    }
                }
            }
            HomeCreationBar({ newList(null) }, newGroup)
        }
    }
}

@Composable
private fun HomeListRow(
    name: String, count: Int, onClick: () -> Unit, subtitle: String? = null,
    highlight: ListAccent? = null, completed: Boolean = false, mark: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val countLabel = pluralStringResource(if (completed) R.plurals.finished_tasks else R.plurals.active_tasks, count, count)
    Surface(onClick = onClick, modifier = Modifier.semantics { stateDescription = countLabel }, shape = MaterialTheme.shapes.medium,
        color = highlight?.container ?: colors.surface, contentColor = highlight?.onContainer ?: colors.onSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { mark() }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMediumEmphasized)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            Text(count.toString(), Modifier.clearAndSetSemantics {},
                color = highlight?.onContainer ?: colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge)
        }
    }
}
