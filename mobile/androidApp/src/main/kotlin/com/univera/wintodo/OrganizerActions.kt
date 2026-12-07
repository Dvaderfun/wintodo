package com.univera.wintodo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.*
import kotlin.uuid.Uuid

private fun TasksViewModel.submitReorder(haptics: HapticFeedback, change: suspend TaskRepository.() -> TaskBoard) =
    submit(onSuccess = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }, block = change)

@Composable
internal fun StepEditor(steps: List<TaskItem>, parent: String, model: TasksViewModel, adding: Boolean,
    startAdding: () -> Unit, stopAdding: () -> Unit) {
    var draft by rememberSaveable(parent) { mutableStateOf("") }
    var pendingId by rememberSaveable(parent) { mutableStateOf<String?>(null) }
    var editId by rememberSaveable(parent) { mutableStateOf<String?>(null) }
    var rename by rememberSaveable(parent) { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val closeEntry = { focus.clearFocus(); stopAdding() }
    // The Activity (and its callbacks) can be replaced while the repository is committing.
    val added = pendingId?.let { id -> steps.any { it.id == id } } == true
    if (added) SideEffect {
        pendingId = null
        draft = ""
        if (adding) closeEntry()
    }
    Column(Modifier.fillMaxWidth()) {
        steps.forEachIndexed { i, step -> key(step.id) {
            val edit = { rename = step.title; editId = step.id }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconToggleButton(checked = step.isCompleted, enabled = !model.busy,
                    onCheckedChange = { checked ->
                        model.submit(onSuccess = { haptics.performToggle(checked) }) { setCompleted(step.id, checked) }
                    }) {
                    Glyph(if (step.isCompleted) R.drawable.ic_done else R.drawable.ic_circle, Modifier.size(20.dp),
                        label = stringResource(R.string.completion_for, step.title))
                }
                Box(Modifier.weight(1f).clickable(enabled = !model.busy, role = Role.Button,
                    onClickLabel = stringResource(R.string.rename_step), onClick = edit)
                    .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                    Text(step.title, style = MaterialTheme.typography.bodyLarge,
                        color = if (step.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
                        textDecoration = if (step.isCompleted) TextDecoration.LineThrough else null)
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(enabled = !model.busy, onClick = { menu = true }) {
                        Glyph(R.drawable.ic_more, label = stringResource(R.string.actions_for, step.title))
                    }
                    DropdownMenu(menu, { menu = false }) {
                        ActionItem(R.string.rename, R.drawable.ic_edit) { menu = false; edit() }
                        ActionItem(R.string.move_up, R.drawable.ic_up, !model.busy && i > 0) { menu = false; model.submitReorder(haptics) { reorderTask(step.id, false) } }
                        ActionItem(R.string.move_down, R.drawable.ic_down, !model.busy && i < steps.lastIndex) { menu = false; model.submitReorder(haptics) { reorderTask(step.id, true) } }
                        ActionItem(R.string.delete, R.drawable.ic_delete, !model.busy) { menu = false; model.submit { deleteTasks(listOf(step.id)) } }
                    }
                }
            }
        } }
        if (adding && !added) {
            val requester = remember { FocusRequester() }
            val add = {
                val text = draft.trim()
                if (text.isNotEmpty() && !model.busy) {
                    val id = pendingId ?: Uuid.random().toString()
                    pendingId = id
                    model.submit(onSuccess = { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }) { addStep(parent, text, id) }
                }
            }
            OutlinedTextField(draft, { draft = it; pendingId = null }, Modifier.fillMaxWidth().focusRequester(requester),
                readOnly = model.busy, singleLine = true, shape = MaterialTheme.shapes.medium,
                label = { Text(stringResource(R.string.new_step)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (!model.busy && draft.isBlank()) closeEntry() else add()
                }),
                trailingIcon = {
                    Row {
                        IconButton(enabled = !model.busy, onClick = { draft = ""; pendingId = null; closeEntry() }) {
                            Glyph(R.drawable.ic_close, label = stringResource(R.string.cancel))
                        }
                        IconButton(enabled = !model.busy && draft.isNotBlank(), onClick = add) {
                            Glyph(R.drawable.ic_check, label = stringResource(R.string.add_step))
                        }
                    }
                })
            LaunchedEffect(parent) { requester.requestFocus() }
        } else {
            Row(Modifier.fillMaxWidth().clickable(enabled = !model.busy, role = Role.Button, onClick = startAdding).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val tint = MaterialTheme.colorScheme.primary
                CompositionLocalProvider(LocalContentColor provides tint) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_plus) }
                    Text(stringResource(R.string.add_step), Modifier.padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    editId?.let { id -> TextEntry(R.string.rename_step, rename, { rename = it }, { editId = null }, model.busy) {
        model.submit(onSuccess = { editId = null }) { renameStep(id, rename) }
    } }
}

@Composable
internal fun ActionItem(label: Int, icon: Int, enabled: Boolean = true, action: () -> Unit) =
    DropdownMenuItem(text = { Text(stringResource(label)) }, leadingIcon = { Glyph(icon) }, enabled = enabled, onClick = action)

@Composable
private fun TextEntry(label: Int, text: String, update: (String) -> Unit, close: () -> Unit, busy: Boolean, save: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(label)) }, text = {
        OutlinedTextField(text, update, singleLine = true, label = { Text(stringResource(R.string.name)) })
    }, confirmButton = { TextButton(onClick = save, enabled = !busy && text.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun MovePicker(board: TaskBoard, model: TasksViewModel, ids: List<String>, close: () -> Unit, done: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.move_to)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            board.navigationCollections.forEach { dest -> TextButton(enabled = !model.busy && ids.any { board.task(it)?.listId != dest.id },
                onClick = { model.submit(onSuccess = { close(); done() }) { moveTasks(ids, dest.id) } }) { Text(viewName(board, dest.id)) } }
        } }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun DeletePrompt(close: () -> Unit, busy: Boolean, title: String = stringResource(R.string.delete_question),
    detail: String = stringResource(R.string.delete_hint),
    yes: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) },
        text = { Text(detail) },
        confirmButton = { TextButton(enabled = !busy, onClick = yes) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun TaskDeleteDialog(board: TaskBoard, model: TasksViewModel, id: String, close: () -> Unit, onDeleted: () -> Unit) {
    val task = board.task(id) ?: return
    DeletePrompt(close, model.busy, stringResource(R.string.delete_task_question),
        stringResource(R.string.delete_named_task_hint, task.title)) {
        model.deleteTask(id, onDeleted)
    }
}

@Composable
internal fun TaskActions(board: TaskBoard, task: TaskItem, model: TasksViewModel, back: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var menu by remember(task.id) { mutableStateOf(false) }
    var move by rememberSaveable(task.id) { mutableStateOf(false) }
    var delete by rememberSaveable(task.id) { mutableStateOf(false) }
    Box {
        IconButton(enabled = !model.busy, onClick = { menu = true }) {
            Glyph(R.drawable.ic_more, label = stringResource(R.string.actions_for, task.title))
        }
        DropdownMenu(menu, { menu = false }) {
            ActionItem(R.string.move_to, R.drawable.ic_move_to, !model.busy && board.collections.size > 1 &&
                task.listId !in board.syncedListIds) { menu = false; move = true }
            val list = board.collection(task.listId)
            if (list?.sort == TaskSort.MANUAL && !task.isCompleted && task.parentId == null) {
                val (canMoveUp, canMoveDown) = remember(board, list.id, task.id) {
                    val siblings = board.activeIn(list.id).filter { it.listId == list.id }
                    val index = siblings.indexOfFirst { it.id == task.id }
                    (index > 0) to (index in 0 until siblings.lastIndex)
                }
                ActionItem(R.string.move_up, R.drawable.ic_up, !model.busy && canMoveUp) {
                    menu = false; model.submitReorder(haptics) { reorderTask(task.id, list.descending) }
                }
                ActionItem(R.string.move_down, R.drawable.ic_down, !model.busy && canMoveDown) {
                    menu = false; model.submitReorder(haptics) { reorderTask(task.id, !list.descending) }
                }
            }
            ActionItem(R.string.delete, R.drawable.ic_delete, !model.busy) { menu = false; delete = true }
        }
    }
    if (move) MovePicker(board, model, listOf(task.id), { move = false }) {}
    if (delete) TaskDeleteDialog(board, model, task.id, { delete = false }) { delete = false; back() }
}

@Composable
internal fun BulkMenu(board: TaskBoard, model: TasksViewModel, selected: List<String>, done: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    var move by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    fun completeSelection(checked: Boolean) {
        menu = false
        model.submit(onSuccess = { haptics.performToggle(checked); done() }) { completeTasks(selected, checked) }
    }
    Box {
        IconButton(enabled = selected.isNotEmpty() && !model.busy, onClick = { menu = true }) {
            Glyph(R.drawable.ic_more, label = stringResource(R.string.selection_actions)) }
        DropdownMenu(menu, { menu = false }) {
            ActionItem(R.string.complete, R.drawable.ic_done, !model.busy && selected.any { board.task(it)?.isCompleted == false }) {
                completeSelection(true)
            }
            ActionItem(R.string.reopen, R.drawable.ic_circle, !model.busy && selected.any { board.task(it)?.isCompleted == true }) {
                completeSelection(false)
            }
            ActionItem(R.string.move_to, R.drawable.ic_move_to, board.collections.size > 1 &&
                selected.none { board.task(it)?.listId in board.syncedListIds }) { menu = false; move = true }
            ActionItem(R.string.delete, R.drawable.ic_delete) { menu = false; deleting = true }
        }
    }
    if (move) MovePicker(board, model, selected, { move = false }, done)
    if (deleting) DeletePrompt({ deleting = false }, model.busy) {
        model.submit(onSuccess = { deleting = false; done() }) { deleteTasks(selected) }
    }
}

@Composable
internal fun <T> Choice(label: Int, value: T, choices: List<T>, name: @Composable (T) -> String, select: (T) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { menu = true }) { Text(stringResource(label) + ": " + name(value)) }
        DropdownMenu(menu, { menu = false }) { choices.forEach {
            DropdownMenuItem(text = { Text(name(it)) }, onClick = { select(it); menu = false })
        } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListOptions(board: TaskBoard, list: TaskCollection, model: TasksViewModel, close: () -> Unit, onDelete: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var name by rememberSaveable(list.id) { mutableStateOf(list.name) }
    var emoji by rememberSaveable(list.id) { mutableStateOf(list.emoji) }
    var tone by rememberSaveable(list.id) { mutableStateOf(list.tone) }
    var group by rememberSaveable(list.id) { mutableStateOf(list.groupId) }
    var sort by rememberSaveable(list.id) { mutableStateOf(list.sort) }
    var reverse by rememberSaveable(list.id) { mutableStateOf(list.descending) }
    var visibility by rememberSaveable(list.id) { mutableStateOf(list.visibility) }
    var newGroup by rememberSaveable { mutableStateOf(false) }
    var groupName by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.list_options))
            if (!list.isDefault) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.list_name)) })
                OutlinedTextField(emoji, { if (it.length <= 32) emoji = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.list_emoji)) })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(R.string.group, group, listOf(null) + board.groups.map { it.id },
                        { id -> board.groups.find { it.id == id }?.name ?: stringResource(R.string.ungrouped) }) { group = it }
                    TextButton(onClick = { newGroup = true }) { Text(stringResource(R.string.new_group)) }
                }
            }
            ListColorPicker(tone, board.listColorMode) { tone = it }
            Choice(R.string.sort_by, sort, TaskSort.entries, { stringResource(when (it) {
                TaskSort.MANUAL -> R.string.manual; TaskSort.TITLE -> R.string.title; TaskSort.DUE -> R.string.due_date
                TaskSort.IMPORTANCE -> R.string.important; TaskSort.CREATED -> R.string.created
            }) }) { sort = it }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(reverse, role = Role.Switch) { reverse = it },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.reverse_order), Modifier.weight(1f)); Switch(reverse, onCheckedChange = null)
            }
            Choice(R.string.completed, visibility, CompletedVisibility.entries, { stringResource(when (it) {
                CompletedVisibility.DEFAULT -> R.string.follow_settings; CompletedVisibility.SHOW -> R.string.show; CompletedVisibility.HIDE -> R.string.hide
            }) }) { visibility = it }
            if (!list.isDefault) {
                val siblings = board.collections.filter { !it.isDefault && it.groupId == list.groupId }
                val i = siblings.indexOfFirst { it.id == list.id }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = !model.busy && i > 0, onClick = { model.submitReorder(haptics) { reorderList(list.id, false) } }) { Text(stringResource(R.string.move_up)) }
                    TextButton(enabled = !model.busy && i < siblings.lastIndex, onClick = { model.submitReorder(haptics) { reorderList(list.id, true) } }) { Text(stringResource(R.string.move_down)) }
                    TextButton(onClick = { deleting = true }, enabled = !model.busy && list.id !in board.syncedListIds) { Text(stringResource(R.string.delete_list)) }
                }
            }
            Button(enabled = !model.busy && name.isNotBlank(), onClick = {
                model.submit(onSuccess = { close() }) { configureList(list.id, name, emoji, tone, group, sort, reverse, visibility) }
            }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.save)) }
        }
    }
    if (newGroup) TextEntry(R.string.new_group, groupName, { groupName = it }, { newGroup = false }, model.busy) {
        model.submit(onSuccess = { next -> group = next.groups.last().id; newGroup = false; groupName = "" }) { createGroup(groupName) }
    }
    if (deleting) DeletePrompt({ deleting = false }, model.busy) {
        model.submit(onSuccess = { deleting = false; close(); onDelete() }) { deleteList(list.id) }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Suggestions(board: TaskBoard, model: TasksViewModel, close: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val groups = remember(board) { board.suggestions() }
    ModalBottomSheet(onDismissRequest = close) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text(stringResource(R.string.suggestions), style = MaterialTheme.typography.headlineSmall) }
            if (groups.isEmpty()) item { Text(stringResource(R.string.no_suggestions)) }
            for (group in groups) {
                item(key = group.period) { SectionTitle(stringResource(when (group.period) {
                    SuggestionPeriod.EARLIER -> R.string.earlier; SuggestionPeriod.LATER -> R.string.later
                    SuggestionPeriod.TODAY -> R.string.today; SuggestionPeriod.YESTERDAY -> R.string.yesterday
                    SuggestionPeriod.RECENT -> R.string.recent; SuggestionPeriod.UNDATED -> R.string.undated
                })) }
                items(group.items, key = TaskItem::id) { task ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(task.title)
                            Text(listOfNotNull(viewName(board,task.listId), task.dueDate?.let { displayDate(it) }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(enabled = !model.busy, onClick = { model.complete(task, true) { haptics.performToggle(true) } }) {
                            Glyph(R.drawable.ic_done, label = stringResource(R.string.completion_for,task.title)) }
                        IconButton(enabled = !model.busy, onClick = { model.submit(onSuccess = { haptics.performToggle(true) }) { pinToMyDay(task.id) } }) {
                            Glyph(R.drawable.ic_plus, label = stringResource(R.string.suggest_pin,task.title)) }
                    }
                }
            }
        }
    }
}
