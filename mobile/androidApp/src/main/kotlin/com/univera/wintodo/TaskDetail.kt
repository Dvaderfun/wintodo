package com.univera.wintodo

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

private enum class DetailEditor { Title, Note, Step }

@Composable
internal fun TaskDetail(board: TaskBoard, taskId: String, model: TasksViewModel, back: () -> Unit) {
    val task = board.task(taskId)
    var editing by rememberSaveable(taskId) { mutableStateOf<DetailEditor?>(null) }
    // Until the user actually types, follow the latest stored value.
    var draft by rememberSaveable(taskId) { mutableStateOf<String?>(null) }
    var baseText by rememberSaveable(taskId) { mutableStateOf<String?>(null) }
    var reviewText by rememberSaveable(taskId) { mutableStateOf<String?>(null) }
    if (task == null) {
        val text = draft
        val isTitle = editing == DetailEditor.Title
        if (text == null || (isTitle && text.isBlank())) SideEffect(back)
        else {
            val copyId = rememberSaveable(taskId) { java.util.UUID.randomUUID().toString() }
            AlertDialog(onDismissRequest = {}, title = { Text(stringResource(R.string.edited_task_removed)) },
                text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.keep_draft_hint))
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                } }, confirmButton = { TextButton(enabled = !model.busy, onClick = {
                    model.submit(onSuccess = { back() }, scheduleSync = false) { keepDeletedTaskDraft(taskId, copyId, text, isTitle) }
                }) { Text(stringResource(R.string.save_as_new_task)) } },
                dismissButton = { TextButton(enabled = !model.busy, onClick = back) { Text(stringResource(R.string.discard_edit)) } })
        }
        return
    }
    var pickingDate by rememberSaveable(task.id) { mutableStateOf(false) }
    var leaveAfterWrite by rememberSaveable(task.id) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val finish = { focus.clearFocus(); editing = null; draft = null; baseText = null; reviewText = null }
    val titleIsBlank = editing == DetailEditor.Title && (draft ?: task.title).isBlank()
    fun updateDraft(text: String) {
        val current = if (editing == DetailEditor.Title) task.title else task.notes
        if (baseText == null) baseText = current
        draft = text.takeUnless { it == current }
        if (draft == null) baseText = null
    }
    fun applyDraft(expected: String, after: () -> Unit) {
        val text = draft ?: return
        val isTitle = editing == DetailEditor.Title
        model.submit(onSuccess = { boardAfter ->
            boardAfter.task(taskId)?.let { latest ->
                val stored = if (isTitle) latest.title else latest.notes
                if (stored == (if (isTitle) text.trim() else text)) { finish(); after() }
                else reviewText = stored
            }
        }) { applyTextDraft(taskId, expected, text, isTitle) }
    }
    fun saveThen(after: () -> Unit) {
        val field = editing
        val text = draft
        when {
            field == null -> after()
            field == DetailEditor.Step || text == null ||
                text == (if (field == DetailEditor.Title) task.title else task.notes) -> { finish(); after() }
            model.busy || (field == DetailEditor.Title && text.isBlank()) -> Unit
            else -> baseText?.let { applyDraft(it, after) } ?: run { reviewText = if (field == DetailEditor.Title) task.title else task.notes }
        }
    }
    fun edit(field: DetailEditor) = saveThen { draft = null; editing = field }
    val leave: () -> Unit = {
        when {
            editing == DetailEditor.Step -> finish()
            editing != null && model.busy -> leaveAfterWrite = true
            // A blank rename never replaces the stored title.
            titleIsBlank -> { finish(); back() }
            else -> saveThen(back)
        }
    }
    if (leaveAfterWrite && !model.busy) SideEffect { leaveAfterWrite = false; if (!model.failed) leave() }
    BackHandler(enabled = editing != null, onBack = leave)
    reviewText?.let { latest ->
        AlertDialog(onDismissRequest = { reviewText = null }, title = { Text(stringResource(R.string.edited_text_changed)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.current_text), style = MaterialTheme.typography.labelLarge)
                Text(latest)
                Text(stringResource(R.string.your_edit), style = MaterialTheme.typography.labelLarge)
                Text(draft.orEmpty())
            } }, confirmButton = { TextButton(enabled = !model.busy, onClick = { applyDraft(latest) {} }) {
                Text(stringResource(R.string.keep_my_edit))
            } }, dismissButton = { TextButton(enabled = !model.busy, onClick = finish) { Text(stringResource(R.string.use_current_text)) } })
    }

    val colors = MaterialTheme.colorScheme
    Page(viewName(board, task.listId), leave, action = {
        if (editing == null || editing == DetailEditor.Step) TaskActions(board, task, model, back)
        else {
            IconButton(enabled = !model.busy, onClick = finish) {
                Glyph(R.drawable.ic_close, label = stringResource(R.string.cancel))
            }
            FilledTonalIconButton(enabled = !model.busy && !titleIsBlank,
                onClick = { saveThen {} }) { Glyph(R.drawable.ic_check, label = stringResource(R.string.finish_edit)) }
        }
    }) { modifier ->
        Column(modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(48.dp).toggleable(task.isCompleted, enabled = !model.busy, role = Role.Checkbox,
                        onValueChange = { checked -> model.complete(task, checked) { haptics.performToggle(checked) } }),
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(if (task.isCompleted) R.drawable.ic_done else R.drawable.ic_circle),
                            stringResource(R.string.completion_for, task.title), modifier = Modifier.size(32.dp),
                            tint = if (task.isCompleted) colors.primary else colors.onSurfaceVariant)
                    }
                    if (editing == DetailEditor.Title) {
                        DetailTextInput(title = true, draft ?: task.title, ::updateDraft, !model.busy, { saveThen {} }, Modifier.weight(1f))
                    } else {
                        Box(Modifier.weight(1f).clickable(enabled = !model.busy, role = Role.Button,
                            onClickLabel = stringResource(R.string.edit_title), onClick = { edit(DetailEditor.Title) })
                            .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                            Text(task.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmallEmphasized,
                                color = if (task.isCompleted) colors.onSurfaceVariant else colors.onSurface,
                                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null)
                        }
                    }
                    IconToggleButton(checked = task.isImportant, enabled = !model.busy,
                        onCheckedChange = { checked ->
                            model.submit(onSuccess = { haptics.performToggle(checked) }) { setImportant(task.id, checked) }
                        },
                        colors = IconButtonDefaults.iconToggleButtonColors(contentColor = colors.onSurfaceVariant,
                            checkedContainerColor = colors.primaryContainer, checkedContentColor = colors.onPrimaryContainer)) {
                        Glyph(if (task.isImportant) R.drawable.ic_star else R.drawable.ic_star_outline,
                            label = stringResource(R.string.importance_for, task.title))
                    }
                }
                StepEditor(board.steps(task.id), task.id, model, adding = editing == DetailEditor.Step,
                    startAdding = { edit(DetailEditor.Step) }, stopAdding = { if (editing == DetailEditor.Step) editing = null })
            }

            val inMyDay = task.belongsToDay(board.today, task.dueDate)
            Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Surface(shape = MaterialTheme.shapes.extraSmall, color = if (inMyDay) colors.secondaryContainer else colors.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().toggleable(inMyDay, enabled = !model.busy, role = Role.Checkbox,
                        onValueChange = { checked ->
                            model.submit(onSuccess = { haptics.performToggle(checked) }) { setInMyDay(task.id, checked) }
                        }).detailRow(),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Glyph(R.drawable.ic_day)
                        Text(stringResource(if (inMyDay) R.string.added_to_my_day else R.string.add_to_my_day), Modifier.weight(1f))
                        if (inMyDay) Glyph(R.drawable.ic_check)
                    }
                }
                ReminderRow(task, model, board.firstWeekday)
                ScheduleRow(R.drawable.ic_calendar,
                    task.dueDate?.let { stringResource(R.string.due_on, displayDate(it)) } ?: stringResource(R.string.add_due_date),
                    enabled = !model.busy, open = { pickingDate = true },
                    removeLabel = if (task.dueDate != null) stringResource(R.string.clear_date) else null,
                    remove = { model.submit { setDueDate(task.id, null) } })
                RepeatRow(task, board, model)
            }
            Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                if (editing == DetailEditor.Note) {
                    DetailTextInput(title = false, draft ?: task.notes, ::updateDraft, !model.busy, { saveThen {} },
                        Modifier.fillMaxWidth().padding(8.dp))
                } else {
                    Row(Modifier.fillMaxWidth().clickable(enabled = !model.busy, role = Role.Button,
                        onClickLabel = stringResource(R.string.edit_note), onClick = { edit(DetailEditor.Note) }).detailRow(),
                        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Glyph(R.drawable.ic_note)
                        if (task.notes.isBlank()) Text(stringResource(R.string.add_note), color = colors.onSurfaceVariant)
                        else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.notes), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            Text(task.notes, style = MaterialTheme.typography.bodyLarge, maxLines = 6, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            TaskHistoryFooter(task)
        }
    }
    if (pickingDate) {
        TaskDatePickerDialog(task.dueDate, task.dueDate ?: board.today, board.firstWeekday,
            onDismiss = { pickingDate = false }, enabled = !model.busy, onConfirm = { date ->
                if (date == task.dueDate) pickingDate = false
                else model.submit(onSuccess = { pickingDate = false }) { setDueDate(task.id, date) }
            })
    }
}

@Composable
private fun TaskHistoryFooter(task: TaskItem) {
    val locale = LocalConfiguration.current.locales[0]
    val zone = TimeZone.getDefault()
    val clock24 = !LocalInspectionMode.current && DateFormat.is24HourFormat(LocalContext.current)
    val format = remember(locale, zone, clock24) {
        val pattern = DateFormat.getBestDateTimePattern(locale, if (clock24) "yMMMdHm" else "yMMMdhm")
        SimpleDateFormat(pattern, locale).apply { timeZone = zone }
    }
    val entries = remember(task, format) {
        val created = task.createdAtMillis
        val updated = task.updatedAtMillis
        val completed = task.completedAtMillis
        buildList {
            if (created != null) add(R.string.task_created_at to format.format(Date(created)))
            if (updated != null && updated != created && updated != completed) add(R.string.task_updated_at to format.format(Date(updated)))
            if (completed != null) add(R.string.task_completed_at to format.format(Date(completed)))
        }
    }
    if (entries.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        entries.forEach { (label, value) ->
            Text(stringResource(label, value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun Modifier.detailRow() = heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 16.dp)

@Composable
internal fun ScheduleRow(icon: Int, label: String, enabled: Boolean, open: () -> Unit,
    removeLabel: String?, remove: () -> Unit, removeEnabled: Boolean = enabled, support: String? = null) {
    Surface(shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(enabled = enabled, role = Role.Button, onClick = open).detailRow(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Glyph(icon)
                Column {
                    Text(label)
                    if (support != null) Text(support, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (removeLabel != null) IconButton(enabled = removeEnabled, onClick = remove) {
                Glyph(R.drawable.ic_close, label = removeLabel)
            }
        }
    }
}

@Composable
private fun DetailTextInput(title: Boolean, text: String, change: (String) -> Unit, enabled: Boolean, done: () -> Unit, modifier: Modifier) {
    val request = remember { FocusRequester() }
    OutlinedTextField(text, change, modifier.focusRequester(request), readOnly = !enabled,
        label = { Text(stringResource(if (title) R.string.title else R.string.notes)) },
        textStyle = if (title) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
        minLines = if (title) 1 else 3, maxLines = if (title) 4 else 10,
        keyboardOptions = KeyboardOptions(imeAction = if (title) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { if (!title || text.isNotBlank()) done() }),
        shape = MaterialTheme.shapes.medium)
    LaunchedEffect(request) { request.requestFocus() }
}
