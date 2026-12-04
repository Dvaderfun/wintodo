package com.univera.wintodo

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.TaskBoard
import com.univera.wintodo.shared.TaskStoreException
import kotlinx.coroutines.delay

@Composable
internal fun SearchScreen(board: TaskBoard, model: TasksViewModel, back: () -> Unit, openTask: (String) -> Unit) {
    val field = rememberTextFieldState()
    val term = field.text.toString().trim()
    val keyboard = LocalSoftwareKeyboardController.current
    SearchLayout(field, back) {
        if (term.isEmpty()) {
            SearchMessage(SearchMessageKind.Start)
        } else key(term) {
            // Changing the text discards the previous answer immediately. Editing a task in
            // the same search keeps its rows and scroll position until the refreshed answer.
            val scroll = rememberLazyListState()
            var ids by remember { mutableStateOf<List<String>?>(null) }
            var failed by remember { mutableStateOf(false) }
            var attempt by remember { mutableIntStateOf(0) }
            LaunchedEffect(board, attempt) {
                failed = false
                if (ids == null) delay(120)
                try { ids = model.search(term) }
                catch (_: TaskStoreException) { failed = true }
            }
            val groups = remember(ids, board) { ids.orEmpty().mapNotNull(board::task).groupBy { it.listId } }
            when {
                failed -> SearchMessage(SearchMessageKind.Failed) { attempt++ }
                ids == null -> {
                    // Most local queries finish before an indicator is useful.
                    var waiting by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { delay(350); waiting = true }
                    if (waiting) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                groups.isEmpty() -> SearchMessage(SearchMessageKind.NoMatches)
                else -> LazyColumn(state = scroll, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    groups.forEach { (list, tasks) ->
                        item(key = "list:$list", contentType = "heading") {
                            Box(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) { SectionTitle(viewName(board, list)) }
                        }
                        taskRows(tasks) { task, index, count ->
                            TaskRow(task, list, board, model, { id -> keyboard?.hide(); openTask(id) }, index = index, count = count)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchLayout(field: TextFieldState, back: () -> Unit, content: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focusOnEntry by rememberSaveable { mutableStateOf(true) }
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                SearchBarDefaults.InputField(
                    textFieldState = field,
                    searchBarState = rememberSearchBarState(SearchBarValue.Expanded),
                    onSearch = { keyboard?.hide() },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).focusRequester(focus),
                    placeholder = { Text(stringResource(R.string.search_tasks_placeholder)) },
                    leadingIcon = { IconButton(onClick = { keyboard?.hide(); back() }) {
                        Glyph(R.drawable.ic_back, label = stringResource(R.string.back))
                    } },
                    trailingIcon = if (field.text.isEmpty()) null else { {
                        IconButton(onClick = { field.edit { replace(0, length, "") }; focus.requestFocus(); keyboard?.show() }) {
                            Glyph(R.drawable.ic_close, label = stringResource(R.string.clear_search))
                        }
                    } },
                    colors = SearchBarDefaults.inputFieldColors(focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh),
                )
                Box(Modifier.fillMaxWidth().weight(1f)) { content() }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (focusOnEntry) { focus.requestFocus(); focusOnEntry = false }
    }
}

internal enum class SearchMessageKind { Start, NoMatches, Failed }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SearchMessage(kind: SearchMessageKind, retry: () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val (title, detail) = when (kind) {
        SearchMessageKind.Start -> R.string.search_start to R.string.search_hint
        SearchMessageKind.NoMatches -> R.string.no_results to R.string.search_no_matches_hint
        SearchMessageKind.Failed -> R.string.storage_error to R.string.storage_error_help
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Give text and the retry action the space first when the IME or large type leaves little room.
        val showBadge = maxHeight >= 192.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (showBadge) {
                Surface(shape = MaterialShapes.Cookie6Sided.toShape(), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        Glyph(if (kind == SearchMessageKind.Start) R.drawable.ic_lists else R.drawable.ic_search, Modifier.size(32.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            Column(Modifier.widthIn(max = 360.dp).semantics(mergeDescendants = true) {
                if (kind != SearchMessageKind.Start) liveRegion = LiveRegionMode.Polite
            }, verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(title), style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
                Text(stringResource(detail), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            if (kind == SearchMessageKind.Failed) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = retry) { Text(stringResource(R.string.retry)) }
            }
        }
    }
}
