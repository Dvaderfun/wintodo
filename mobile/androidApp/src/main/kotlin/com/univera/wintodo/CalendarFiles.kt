package com.univera.wintodo

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val maxCalendarBytes = 4 * 1024 * 1024
private class CalendarTooLarge : IOException()

private suspend fun readFile(resolver: ContentResolver, uri: Uri): String = withContext(Dispatchers.IO) {
    val bytes = ByteArrayOutputStream()
    (resolver.openInputStream(uri) ?: throw IOException()).use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            if (bytes.size() + count > maxCalendarBytes) throw CalendarTooLarge()
            bytes.write(buffer, 0, count)
        }
    }
    bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
}

@Composable
internal fun CalendarFilesScreen(board: TaskBoard, model: TasksViewModel, back: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val generic = stringResource(R.string.file_unavailable)
    val fallback = stringResource(R.string.imported_list)
    val tooLarge = stringResource(R.string.calendar_too_large)
    val invalid = stringResource(R.string.invalid_calendar)
    val imported = stringResource(R.string.import_finished)
    val exported = stringResource(R.string.export_finished)
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var success by rememberSaveable { mutableStateOf<String?>(null) }
    var chooseList by rememberSaveable { mutableStateOf(false) }
    var listId by rememberSaveable { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.fileOperation({ problem = it }, generic) {
            val source = try { readFile(resolver, uri) } catch (e: CalendarTooLarge) {
                problem = tooLarge; return@fileOperation null
            } catch (_: java.nio.charset.CharacterCodingException) {
                problem = invalid; return@fileOperation null
            }
            importCalendar(source, fallback).also { success = imported }
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        val id = listId
        listId = null
        if (uri != null && id != null) model.fileOperation({ problem = it }, generic) {
            val data = exportCalendar(id)
            withContext(Dispatchers.IO) {
                (resolver.openOutputStream(uri,"wt") ?: throw IOException()).bufferedWriter(Charsets.UTF_8).use { it.write(data) }
            }
            success = exported
            null
        }
    }
    fun export(list: TaskCollection) {
        chooseList = false
        listId = list.id
        create.launch(list.name.take(90).replace('/','-').replace('\\','-') + ".ics")
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(success) {
        success?.let { snackbar.showSnackbar(it); success = null }
    }
    Page(stringResource(R.string.calendar_files), back) { modifier ->
        Box(modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TransferAction(0, R.drawable.ic_down, R.string.import_calendar, R.string.calendar_import_hint,
                        enabled = !model.busy) {
                        open.launch(arrayOf("text/calendar","application/ics","text/plain","application/octet-stream"))
                    }
                    TransferAction(1, R.drawable.ic_up, R.string.export_calendar, R.string.calendar_export_hint,
                        enabled = !model.busy && board.collections.isNotEmpty()) {
                        board.collections.singleOrNull()?.let(::export) ?: run { chooseList = true }
                    }
                }
                CalendarFileDetails()
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
    if (chooseList) ExportListSheet(board, ::export, dismiss = { chooseList = false })
    problem?.let { result -> AlertDialog(onDismissRequest = { problem = null }, title = { Text(stringResource(R.string.calendar_file_problem)) },
        text = { Text(result) }, confirmButton = {
        TextButton(onClick = { problem = null }) { Text(stringResource(R.string.okay)) }
    }) }
}

@Composable
private fun TransferAction(index: Int, @DrawableRes icon: Int, @StringRes title: Int, @StringRes hint: Int,
    enabled: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val importing = index == 0
    SegmentedListItem(onClick = open, enabled = enabled, shapes = ListItemDefaults.segmentedShapes(index, 2),
        modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp),
        colors = ListItemDefaults.segmentedColors(
            containerColor = if (importing) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (importing) colors.onPrimaryContainer else colors.onSurface,
            supportingContentColor = if (importing) colors.onPrimaryContainer else colors.onSurfaceVariant,
            trailingContentColor = if (importing) colors.onPrimaryContainer else colors.onSurfaceVariant),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = {
            Surface(shape = MaterialTheme.shapes.large, color = if (importing) colors.primary else colors.secondaryContainer,
                contentColor = if (importing) colors.onPrimary else colors.onSecondaryContainer) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Glyph(icon) }
            }
        },
        trailingContent = { Glyph(R.drawable.ic_forward, Modifier.size(20.dp)) },
        supportingContent = { Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium) }) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMediumEmphasized)
    }
}

@Composable
private fun CalendarFileDetails() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val state = stringResource(if (expanded) R.string.workspace_expanded else R.string.workspace_collapsed)
    val rotation by animateFloatAsState(if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), label = "File details disclosure")
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = state }.heightIn(min = 56.dp).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glyph(R.drawable.ic_calendar, Modifier.size(20.dp))
                Text(stringResource(R.string.calendar_format_title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Glyph(R.drawable.ic_expand, Modifier.size(20.dp).rotate(rotation))
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.calendar_format_contents), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.calendar_format_limits), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportListSheet(board: TaskBoard, export: (TaskCollection) -> Unit, dismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Text(stringResource(R.string.calendar_choose_export), Modifier.padding(horizontal = 24.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLargeEmphasized)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(board.collections, key = { _, list -> list.id }) { index, list ->
                val groupName = list.groupId?.let { id -> board.groups.firstOrNull { it.id == id }?.name }
                SegmentedListItem(onClick = { export(list) }, shapes = ListItemDefaults.segmentedShapes(index, board.collections.size),
                    colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    leadingContent = { DestinationMark(listAccent(list.tone, board.listColorMode, MaterialTheme.colorScheme),
                        if (list.isDefault) R.drawable.ic_home else R.drawable.ic_lists, list.emoji, compact = true) },
                    supportingContent = groupName?.let { { Text(it) } }) {
                    Text(viewName(board, list.id))
                }
            }
        }
    }
}
