package com.univera.wintodo

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields

internal fun displayDate(iso: String, full: Boolean = false): String =
    LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(if (full) FormatStyle.FULL else FormatStyle.MEDIUM))

internal fun dateMillis(iso: String) = LocalDate.parse(iso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
internal fun civilDate(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
// An imported date or a long repeat interval may fall outside Material's default picker years.
internal fun pickerYears(iso: String): IntRange {
    val year = LocalDate.parse(iso).year
    val defaults = DatePickerDefaults.YearRange
    return minOf(year, defaults.first)..maxOf(year, defaults.last)
}

private val selectionSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

@Composable
internal fun CollectionScreen(board: TaskBoard, model: TasksViewModel, view: String, back: () -> Unit,
    openTask: (String) -> Unit, snackbar: @Composable () -> Unit = {}) {
    ListColorTheme(board, view) {
        CollectionContent(board, model, view, back, openTask, snackbar)
    }
}

@Composable
private fun CollectionContent(board: TaskBoard, model: TasksViewModel, view: String, back: () -> Unit,
    openTask: (String) -> Unit, snackbar: @Composable () -> Unit) {
    val planned = if (view == TaskViews.planned) {
        val locale = LocalConfiguration.current.locales[0]
        remember(board, locale) { board.plannedSections(WeekFields.of(locale).firstDayOfWeek.value) }
    } else emptyList()
    val active = remember(board, view) { if (view == TaskViews.planned) emptyList() else board.activeIn(view) }
    val completed = remember(board, view) { board.completedIn(view) }
    var expanded by rememberSaveable(view) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val setExpanded: (Boolean) -> Unit = { open ->
        if (!open) focus.clearFocus()
        expanded = open
    }
    var suggestions by rememberSaveable(view) { mutableStateOf(false) }
    var options by rememberSaveable(view) { mutableStateOf(false) }
    var selecting by rememberSaveable(view) { mutableStateOf(false) }
    var selected by rememberSaveable(view, stateSaver = selectionSaver) { mutableStateOf(emptySet<String>()) }
    val finishSelection = { selected = emptySet(); selecting = false }
    val selectTask: (String) -> Unit = { id ->
        selected = if (id in selected) selected - id else selected + id
        selecting = selected.isNotEmpty()
    }
    val list = board.collection(view)
    val myDay = view == TaskViews.myDay
    val dayLabel = if (myDay && !selecting) {
        val locale = LocalConfiguration.current.locales[0]
        remember(board.today, locale) {
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd")
            LocalDate.parse(board.today).format(DateTimeFormatter.ofPattern(pattern, locale))
        }
    } else null
    Page(if (selecting) pluralStringResource(R.plurals.selected_count, selected.size, selected.size) else viewName(board, view),
        if (selecting) finishSelection else if (expanded) ({ if (!model.busy) setExpanded(false) }) else back,
        subtitle = dayLabel, listHeading = !selecting, action = {
        if (!expanded) {
            if (selecting) BulkMenu(board, model, remember(selected) { selected.toList() }, finishSelection)
            else Box {
                var menu by remember { mutableStateOf(false) }
                IconButton(onClick = { menu = true }) { Glyph(R.drawable.ic_more, label = stringResource(R.string.list_actions)) }
                DropdownMenu(menu, { menu = false }) {
                    if (list != null) DropdownMenuItem(text = { Text(stringResource(R.string.list_options)) },
                        leadingIcon = { Glyph(R.drawable.ic_sort) }, onClick = { menu = false; options = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.select_tasks)) },
                        leadingIcon = { Glyph(R.drawable.ic_steps) }, enabled = active.isNotEmpty() || planned.isNotEmpty() || completed.isNotEmpty(),
                        onClick = { menu = false; selecting = true })
                }
            }
        }
    }) { modifier ->
        val canAdd = view != TaskViews.completed && !selecting
        val colors = MaterialTheme.colorScheme
        val listState = rememberLazyListState()
        var suggestionHeight by remember { mutableIntStateOf(0) }
        var messageHeight by remember { mutableIntStateOf(0) }
        val host: @Composable () -> Unit = {
            Box(Modifier.fillMaxWidth().onSizeChanged { messageHeight = it.height }, contentAlignment = Alignment.Center) { snackbar() }
        }
        val bottom = with(LocalDensity.current) {
            val actions = if (canAdd) maxOf(CaptureButtonSize, suggestionHeight.toDp()) + 24.dp else 0.dp
            actions + messageHeight.toDp()
        }
        Box(modifier.fillMaxHeight().background(if (myDay) colors.surfaceContainerLow else colors.surface)
            .then(if (myDay || list != null) Modifier.ruledTail(listState, colors.outlineVariant.copy(alpha = 0.55f)) else Modifier)) {
            val listRow: @Composable (TaskItem, Int, Int) -> Unit = { task, index, count ->
                TaskRow(task, view, board, model, openTask, index = index, count = count,
                    onSelect = selectTask, selected = if (selecting) task.id in selected else null, gesturesEnabled = !expanded)
            }
            LazyColumn(Modifier.fillMaxSize().padding(bottom = bottom)
                .then(if (expanded) Modifier.clearAndSetSemantics {} else Modifier), state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
                if (active.isEmpty() && planned.isEmpty() && completed.isEmpty()) item(key = "empty", contentType = "empty") {
                    val (icon, hint) = when (view) {
                        TaskViews.myDay -> R.drawable.ic_day to R.string.empty_day
                        TaskViews.planned -> R.drawable.ic_calendar to R.string.empty_planned
                        TaskViews.important -> R.drawable.ic_star_outline to R.string.empty_important
                        TaskViews.completed -> R.drawable.ic_done to R.string.empty_completed
                        else -> R.drawable.ic_lists to R.string.empty_hint
                    }
                    if (myDay) Text(stringResource(hint), Modifier.padding(bottom = 8.dp),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    else Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Glyph(icon, modifier = Modifier.size(32.dp))
                            Text(stringResource(R.string.no_tasks), style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (active.isNotEmpty() && !myDay) item(key = "header:active", contentType = "heading") {
                    Box(Modifier.padding(vertical = 8.dp)) { SectionTitle(pluralStringResource(R.plurals.active_tasks, active.size, active.size)) }
                }
                taskRows(active, listRow)
                planned.forEach { section ->
                    item(key = "header:${section.period.name}", contentType = "heading") {
                        Box(Modifier.padding(vertical = 8.dp)) { SectionTitle(stringResource(when (section.period) {
                            PlannedPeriod.OVERDUE -> R.string.overdue
                            PlannedPeriod.TODAY -> R.string.today
                            PlannedPeriod.TOMORROW -> R.string.tomorrow
                            PlannedPeriod.WEEK -> R.string.this_week
                            PlannedPeriod.LATER -> R.string.later
                        })) }
                    }
                    taskRows(section.items, listRow)
                }
                if (completed.isNotEmpty() && view != TaskViews.completed) item(key = "header:completed", contentType = "completed-toggle") {
                    TextButton(onClick = { model.submit { setCompletedCollapsed(view, !board.completedCollapsed(view)) } }) {
                        Text(pluralStringResource(R.plurals.finished_tasks, completed.size, completed.size))
                        Glyph(R.drawable.ic_expand, Modifier.rotate(if (board.completedCollapsed(view)) -90f else 0f))
                    }
                }
                if (!board.completedCollapsed(view)) taskRows(completed, listRow)
            }
            if (view != TaskViews.completed) CaptureDock(board, model, view, expanded, visible = !selecting, setExpanded = setExpanded,
                snackbar = host, suggestions = if (!myDay) null else ({
                    FilledTonalButton(onClick = { suggestions = true }, modifier = Modifier.onSizeChanged { suggestionHeight = it.height },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                        Glyph(R.drawable.ic_bulb, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.suggestions))
                    }
                }))
            if (!canAdd) Box(Modifier.align(Alignment.BottomCenter).imePadding()) { host() }
        }
    }
    androidx.activity.compose.BackHandler(enabled = selecting) { finishSelection() }
    if (suggestions) Suggestions(board, model) { suggestions = false }
    if (options && list != null) ListOptions(board, list, model, { options = false }, back)
}

internal fun LazyListScope.taskRows(tasks: List<TaskItem>, row: @Composable (TaskItem, Int, Int) -> Unit) {
    itemsIndexed(tasks, key = { _, task -> "task:${task.id}" }, contentType = { _, _ -> "task" }) { index, task ->
        // A removed item keeps its last drawn layer (including the swipe position)
        // while its neighbors move. No delayed delete or duplicate interactive row.
        Box(Modifier.animateItem(fadeInSpec = tween(220),
            placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            fadeOutSpec = tween(220, easing = FastOutLinearInEasing))) {
            row(task, index, tasks.size)
        }
    }
}

// The notebook rules belong only to the unused viewport, below the final list item.
private fun Modifier.ruledTail(state: LazyListState, color: Color) = drawBehind {
    val info = state.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return@drawBehind
    if (last.index != info.totalItemsCount - 1) return@drawBehind
    val inset = 16.dp.toPx()
    val spacing = 64.dp.toPx()
    var y = last.offset + last.size - info.viewportStartOffset + spacing
    // The list viewport stops above the action dock / snackbar.
    val viewportBottom = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    while (y < viewportBottom) {
        drawLine(color, Offset(inset, y), Offset(size.width - inset, y), strokeWidth = 1.dp.toPx())
        y += spacing
    }
}

@Composable
internal fun TaskRow(task: TaskItem, view: String, board: TaskBoard, model: TasksViewModel, openTask: (String) -> Unit,
    index: Int, count: Int, onSelect: ((String) -> Unit)? = null,
    selected: Boolean? = null, gesturesEnabled: Boolean = true) {
    val haptics = LocalHapticFeedback.current
    val daySwipe = when {
        task.isCompleted -> MyDaySwipe.Unavailable
        task.belongsToDay(board.today, task.dueDate) -> MyDaySwipe.AlreadyAdded
        else -> MyDaySwipe.Add
    }
    val metadata = listOfNotNull(
        if (view != task.listId) viewName(board, task.listId) else null,
        if (view != TaskViews.myDay && daySwipe == MyDaySwipe.AlreadyAdded) stringResource(R.string.my_day) else null,
        task.dueDate?.let { stringResource(R.string.due_on, displayDate(it)) },
        task.reminderAtMillis?.let { stringResource(R.string.task_row_reminder) },
        remember(task.repeatRule) { task.repeatRule?.let(MobileRepeatRule::parse) }?.let { repeatLabel(it) },
        board.steps(task.id).takeIf { it.isNotEmpty() }?.let { pluralStringResource(R.plurals.step_progress, it.size, it.count(TaskItem::isCompleted), it.size) },
        if (task.notes.isNotBlank()) stringResource(R.string.notes) else null,
    ).joinToString(" · ")
    val completion = stringResource(R.string.completion_for, task.title)
    val importance = stringResource(R.string.importance_for, task.title)
    val action = when {
        selected != null && onSelect != null -> Modifier.toggleable(selected, role = Role.Checkbox) { onSelect(task.id) }
        onSelect != null -> Modifier.combinedClickable(onClickLabel = stringResource(R.string.task_details),
            onLongClickLabel = stringResource(R.string.select_tasks), onLongClick = { onSelect(task.id) }, onClick = { openTask(task.id) })
        else -> Modifier.clickable(onClickLabel = stringResource(R.string.task_details)) { openTask(task.id) }
    }
    val colors = MaterialTheme.colorScheme
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val shape = if (selected == true) shapes.selectedShape else shapes.shape
    Column {
        // The write may remove this row; confirm from its success callback, not its animation.
        val confirmSwipe = { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
        TaskRowSwipe(shape = shape, enabled = gesturesEnabled && selected == null && !model.busy,
            myDaySwipe = daySwipe, onMyDaySwipe = { model.addToMyDay(task.id, confirmSwipe) },
            onDelete = { model.deleteTask(task.id, confirmSwipe) }) { swipeActions ->
            Surface(shape = shape, color = if (selected == true) colors.primaryContainer else colors.surfaceContainerHigh,
                contentColor = if (selected == true) colors.onPrimaryContainer else colors.onSurface) {
                Row(Modifier.fillMaxWidth().then(action).then(swipeActions).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (selected == null) {
                        Box(Modifier.size(48.dp).toggleable(task.isCompleted, enabled = !model.busy, role = Role.Checkbox,
                            onValueChange = { checked -> model.complete(task, checked) { haptics.performToggle(checked) } })
                            .semantics { contentDescription = completion },
                            contentAlignment = Alignment.Center) { Glyph(if (task.isCompleted) R.drawable.ic_done else R.drawable.ic_circle) }
                    } else {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Checkbox(selected, onCheckedChange = null) }
                    }
                    Column(Modifier.weight(1f).heightIn(min = 64.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                        Text(task.title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null)
                        if (metadata.isNotEmpty()) Text(metadata, style = MaterialTheme.typography.bodySmall,
                            color = if (selected == true) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (selected == null) IconToggleButton(checked = task.isImportant, enabled = !model.busy,
                        onCheckedChange = { checked ->
                            model.submit(onSuccess = { haptics.performToggle(checked) }) { setImportant(task.id, checked) }
                        }) {
                        Glyph(if (task.isImportant) R.drawable.ic_star else R.drawable.ic_star_outline, label = importance)
                    } else Spacer(Modifier.size(48.dp))
                }
            }
        }
        if (index < count - 1) Spacer(Modifier.height(2.dp))
    }
}
