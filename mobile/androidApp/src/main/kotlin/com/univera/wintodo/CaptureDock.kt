package com.univera.wintodo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.*

internal val CaptureButtonSize = 56.dp

@Composable
internal fun BoxScope.CaptureDock(board: TaskBoard, model: TasksViewModel, view: String, expanded: Boolean,
    visible: Boolean, setExpanded: (Boolean) -> Unit, snackbar: @Composable () -> Unit = {},
    suggestions: (@Composable () -> Unit)? = null) {
    val defaults = remember(board, view) { board.captureDefaults(view) }
    val title = key(view) { rememberTextFieldState() }
    var notes by rememberSaveable(view) { mutableStateOf("") }
    var due by rememberSaveable(view) { mutableStateOf(defaults.dueDate) }
    var starred by rememberSaveable(view) { mutableStateOf(defaults.important) }
    var pinned by rememberSaveable(view) { mutableStateOf(defaults.pinned) }
    var started by rememberSaveable(view) { mutableStateOf(false) }
    var noteOpen by rememberSaveable(view) { mutableStateOf(false) }
    var focusNote by remember(view) { mutableStateOf(false) }
    var dateOpen by rememberSaveable(view) { mutableStateOf(false) }
    var saved by remember(view) { mutableIntStateOf(0) }
    if (!visible) return
    val haptics = LocalHapticFeedback.current
    val close = { setExpanded(false) }
    LaunchedEffect(expanded) {
        if (!expanded) {
            saved = 0; focusNote = false
            started = title.text.isNotEmpty() || notes.isNotEmpty() || due != defaults.dueDate ||
                starred != defaults.important || pinned != defaults.pinned
        }
    }
    val save = {
        val submitted = title.text.toString()
        val submittedNote = notes
        val submittedDue = due
        val submittedStar = starred
        val submittedDay = pinned
        if (submitted.isNotBlank() && !model.busy) model.submit(onSuccess = {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            // The IME remains connected during the write; never discard a draft edited in the meantime.
            if (title.text.toString() == submitted && notes == submittedNote) {
                title.edit { replace(0, length, "") }; notes = ""; noteOpen = false; focusNote = false
                due = defaults.dueDate; starred = defaults.important; pinned = defaults.pinned
                saved++
            }
        }) { captureTask(defaults.listId, submitted, submittedNote, submittedDue, submittedStar, submittedDay) }
    }
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.new_task)
    val dismiss = stringResource(R.string.close_composer)
    BackHandler(expanded) { if (!model.busy) close() }
    val transition = updateTransition(expanded, label = "Open task composer")
    val scrim by transition.animateFloat(label = "Dim task list") { if (it) .20f else 0f }
    if (transition.currentState || transition.targetState) Box(Modifier.fillMaxSize()
        .drawBehind { drawRect(colors.scrim, alpha = scrim) }
        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = !model.busy, onClickLabel = dismiss, onClick = close))
    CaptureFrame(transition, snackbar, suggestions) {
        transition.AnimatedContent(contentAlignment = Alignment.BottomEnd, transitionSpec = {
            val duration = if (targetState) 280 else 210
            (fadeIn(tween(duration / 2, duration / 4)) togetherWith fadeOut(tween(duration / 2)))
                .using(SizeTransform { _, _ -> tween(duration, easing = FastOutSlowInEasing) })
        }) { editing ->
            if (!editing) FloatingActionButton(onClick = {
                if (!started) {
                    due = defaults.dueDate; pinned = defaults.pinned; starred = defaults.important; started = true
                }
                setExpanded(true)
            }, modifier = Modifier.size(CaptureButtonSize), containerColor = colors.primary,
                contentColor = colors.onPrimary, elevation = FloatingActionButtonDefaults.elevation(0.dp)) {
                Glyph(R.drawable.ic_plus, label = label, modifier = Modifier.size(28.dp))
            } else {
                val request = remember { FocusRequester() }
                val noteRequest = remember { FocusRequester() }
                val titleHint = stringResource(R.string.capture_title)
                val listName = viewName(board, defaults.listId)
                val justSaved = saved > 0 && title.text.isEmpty()
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).semantics { paneTitle = label }
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            BasicTextField(title, Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRequester(request)
                                .semantics { contentDescription = titleHint },
                                lineLimits = TextFieldLineLimits.SingleLine,
                                textStyle = MaterialTheme.typography.titleLarge.copy(color = colors.onSurface),
                                cursorBrush = SolidColor(colors.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                onKeyboardAction = { save() }, decorator = { inner ->
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                                        if (title.text.isEmpty()) Text(if (justSaved) stringResource(R.string.capture_another) else titleHint,
                                            style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        inner()
                                    }
                                })
                            Text(stringResource(if (justSaved) R.string.capture_saved_in else R.string.capture_in, listName),
                                if (justSaved) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                                style = MaterialTheme.typography.labelMedium, color = if (justSaved) colors.primary else colors.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        FilledIconButton(onClick = save, enabled = title.text.isNotBlank() && !model.busy) {
                            Glyph(R.drawable.ic_up, label = stringResource(R.string.save_task))
                        }
                    }
                    if (noteOpen) {
                        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth().padding(top = 4.dp).focusRequester(noteRequest),
                            label = { Text(stringResource(R.string.notes)) }, maxLines = 3, shape = MaterialTheme.shapes.medium)
                        LaunchedEffect(focusNote) { if (focusNote) noteRequest.requestFocus() }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        CaptureDate(due, enabled = !model.busy, modifier = Modifier.weight(1f),
                            onClick = { dateOpen = true })
                        val toggleColors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = colors.secondaryContainer,
                            checkedContentColor = colors.onSecondaryContainer)
                        IconToggleButton(checked = pinned, enabled = !model.busy, colors = toggleColors, onCheckedChange = {
                            pinned = it; haptics.performToggle(it)
                        }) {
                            Glyph(R.drawable.ic_day, label = stringResource(R.string.my_day))
                        }
                        IconToggleButton(checked = starred, enabled = !model.busy, colors = toggleColors, onCheckedChange = {
                            starred = it; haptics.performToggle(it)
                        }) {
                            Glyph(if (starred) R.drawable.ic_star else R.drawable.ic_star_outline, label = stringResource(R.string.important))
                        }
                        IconToggleButton(checked = noteOpen, enabled = !model.busy, colors = toggleColors, onCheckedChange = {
                            noteOpen = it; focusNote = it
                            if (!it) request.requestFocus()
                        }) { Glyph(R.drawable.ic_note, label = stringResource(if (noteOpen) R.string.hide_note else R.string.add_note)) }
                        IconButton(onClick = close, enabled = !model.busy) { Glyph(R.drawable.ic_close, label = dismiss) }
                    }
                }
                LaunchedEffect(expanded, saved) { if (expanded && !focusNote) request.requestFocus() }
            }
        }
    }
    if (dateOpen) {
        TaskDatePickerDialog(due, due ?: board.today, board.firstWeekday,
            onDismiss = { dateOpen = false }, onConfirm = { due = it; dateOpen = false },
            onClear = if (due == null) null else ({ due = null; dateOpen = false }))
    }
}

@Composable
private fun CaptureDate(due: String?, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val container = if (due == null) Color.Transparent else colors.secondaryContainer
    val content = if (due == null) colors.primary else colors.onSecondaryContainer
    val date = due?.let { displayDate(it) }
    val text = date ?: stringResource(R.string.due_date)
    val description = if (date == null) text else stringResource(R.string.due_on, date)
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        // Measure the actual localized date at the user's font scale before committing room to its label.
        val textWidth = with(LocalDensity.current) { measurer.measure(text, style, maxLines = 1).size.width.toDp() }
        if (textWidth + 40.dp <= maxWidth) {
            TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 8.dp),
                colors = ButtonDefaults.textButtonColors(containerColor = container, contentColor = content)) {
                Glyph(R.drawable.ic_calendar, Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text(text, style = style, maxLines = 1)
            }
        } else {
            IconButton(onClick = onClick, enabled = enabled, colors = IconButtonDefaults.iconButtonColors(
                containerColor = container, contentColor = content)) {
                Glyph(R.drawable.ic_calendar, label = description)
            }
        }
    }
}

@Composable
private fun BoxScope.CaptureFrame(transition: Transition<Boolean>, snackbar: @Composable () -> Unit,
    suggestions: (@Composable () -> Unit)?, capture: @Composable () -> Unit) {
    val margin by transition.animateFloat(transitionSpec = {
        tween(if (targetState) 280 else 210, easing = FastOutSlowInEasing)
    }, label = "Dock composer at keyboard") { if (it) 0f else 1f }
    val topCorners = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
    // Page consumes the navigation-bar inset. Only the space above the IME remains to be applied here.
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
        snackbar()
        Layout(modifier = Modifier.fillMaxWidth(), content = {
            Surface(shape = if (transition.targetState || transition.currentState) topCorners else FloatingActionButtonDefaults.shape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh) { capture() }
            if (!transition.currentState && !transition.targetState) suggestions?.invoke()
        }) { children, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val add = children[0].measure(loose)
            val side = (16.dp.toPx() * margin).toInt().coerceAtMost(constraints.maxWidth - add.width)
            val floor = (12.dp.toPx() * margin).toInt()
            val free = (constraints.maxWidth - side * 2 - add.width - 12.dp.roundToPx()).coerceAtLeast(0)
            val pill = children.getOrNull(1)?.measure(loose.copy(maxWidth = free))
            val height = maxOf(add.height, pill?.height ?: 0)
            layout(constraints.maxWidth, (height + floor * 2).coerceAtMost(constraints.maxHeight)) {
                pill?.placeRelative(side + minOf((constraints.maxWidth - side * 2 - pill.width) / 2, free - pill.width),
                    floor + (height - pill.height) / 2)
                add.placeRelative(constraints.maxWidth - add.width - side, floor + height - add.height)
            }
        }
    }
}
