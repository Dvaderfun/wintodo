package com.univera.wintodo

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.*
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import kotlinx.coroutines.launch

private enum class Setting(@param:StringRes val title: Int) {
    Appearance(R.string.appearance), Colors(R.string.list_accent_colors), Home(R.string.home_screen), Week(R.string.week_start),
}

@Composable
internal fun SettingsScreen(board: TaskBoard, model: TasksViewModel, accounts: () -> Unit,
    calendarFiles: () -> Unit, licenses: () -> Unit, accountCount: Int? = 0, pausedListCount: Int = 0, back: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Setting?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val weekdays = remember(locale) {
        val first = WeekFields.of(locale).firstDayOfWeek
        (0L..6L).map { first.plus(it) }
    }
    val bySystem = stringResource(R.string.settings_system_week, weekdays.first().getDisplayName(TextStyle.FULL, locale))
    fun dayLabel(day: Int): String = if (day == 0) bySystem else DayOfWeek.of(day).getDisplayName(TextStyle.FULL, locale)
    val colors = MaterialTheme.colorScheme

    Page(stringResource(R.string.settings), back) { modifier ->
        LazyColumn(modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(key = "accounts") {
                Surface(onClick = accounts, shape = MaterialTheme.shapes.extraLarge,
                    color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(44.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                            CompositionLocalProvider(LocalContentColor provides colors.onPrimary) { Glyph(R.drawable.ic_account_manage) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.dav_accounts), style = MaterialTheme.typography.titleMediumEmphasized)
                            val listCount = (board.syncedListIds.size - pausedListCount).coerceAtLeast(0)
                            Text(when {
                                accountCount == null -> stringResource(R.string.settings_sync_check)
                                accountCount == 0 -> stringResource(R.string.settings_sync_off)
                                listCount <= 0 && pausedListCount > 0 -> stringResource(R.string.settings_sync_paused)
                                listCount == 0 -> stringResource(R.string.settings_sync_setup)
                                else -> pluralStringResource(R.plurals.settings_synced_lists, listCount, listCount)
                            }, style = MaterialTheme.typography.bodyMedium)
                        }
                        Glyph(R.drawable.ic_forward, Modifier.size(20.dp))
                    }
                }
            }
            item(key = "personalize") {
                SettingsGroup(R.string.settings_personalization) {
                    PreferenceRow(R.drawable.ic_contrast, R.string.appearance, stringResource(appearanceLabel(board.appearance)),
                        enabled = !model.busy) { editing = Setting.Appearance }
                    PreferenceRow(R.drawable.ic_palette, R.string.list_accent_colors, stringResource(colorLabel(board.listColorMode)),
                        enabled = !model.busy) { editing = Setting.Colors }
                    PreferenceRow(R.drawable.ic_home, R.string.home_screen, stringResource(homeLabel(board.homeLayout)),
                        enabled = !model.busy) { editing = Setting.Home }
                }
            }
            item(key = "tasks") {
                SettingsGroup(R.string.task_lists) {
                    PreferenceRow(R.drawable.ic_done, R.string.show_completed, stringResource(R.string.show_completed_hint),
                        enabled = !model.busy, checked = board.showCompleted) { model.submit(scheduleSync = false) { setShowCompleted(!board.showCompleted) } }
                    PreferenceRow(R.drawable.ic_week, R.string.week_start, dayLabel(board.firstWeekday),
                        enabled = !model.busy) { editing = Setting.Week }
                }
            }
            item(key = "data") {
                SettingsGroup(R.string.settings_data) {
                    PreferenceRow(R.drawable.ic_files, R.string.calendar_files, stringResource(R.string.settings_calendar_hint), open = calendarFiles)
                    PreferenceRow(R.drawable.ic_license, R.string.settings_licenses, open = licenses)
                }
            }
        }
    }
    val close = { editing = null }
    when (val setting = editing) {
        Setting.Appearance -> Options(setting.title, Appearance.entries, board.appearance, { stringResource(appearanceLabel(it)) },
            enabled = !model.busy, close = close) { value, dismiss -> model.submit(onSuccess = { dismiss() }, scheduleSync = false) { setAppearance(value) } }
        Setting.Colors -> Options(setting.title, ListColorMode.entries, board.listColorMode, { stringResource(colorLabel(it)) },
            hint = { stringResource(when {
                it == ListColorMode.LIST_COLORS -> R.string.list_colors_hint
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> R.string.material_you_hint
                else -> R.string.material_you_fallback_hint
            }) }, enabled = !model.busy, close = close) { value, dismiss -> model.submit(onSuccess = { dismiss() }, scheduleSync = false) { setListColorMode(value) } }
        Setting.Home -> Options(setting.title, HomeLayout.entries, board.homeLayout, { stringResource(homeLabel(it)) },
            hint = { stringResource(if (it == HomeLayout.CLASSIC) R.string.home_classic_hint else R.string.home_chooser_hint) },
            enabled = !model.busy, close = close) { value, dismiss -> model.submit(onSuccess = { dismiss() }, scheduleSync = false) { setHomeLayout(value) } }
        Setting.Week -> Options(setting.title, listOf(0) + weekdays.map { it.value }, board.firstWeekday, { dayLabel(it) },
            enabled = !model.busy, close = close) { value, dismiss -> model.submit(onSuccess = { dismiss() }, scheduleSync = false) { setFirstWeekday(value) } }
        null -> Unit
    }
}

@StringRes private fun appearanceLabel(value: Appearance) = when (value) {
    Appearance.SYSTEM -> R.string.system_theme
    Appearance.LIGHT -> R.string.light_theme
    Appearance.DARK -> R.string.dark_theme
}
@StringRes private fun colorLabel(value: ListColorMode) = if (value == ListColorMode.MATERIAL_YOU) R.string.material_you else R.string.list_colors
@StringRes private fun homeLabel(value: HomeLayout) = if (value == HomeLayout.CLASSIC) R.string.home_classic else R.string.home_chooser

@Composable
private fun SettingsGroup(@StringRes title: Int, rows: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), Modifier.padding(start = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large), verticalArrangement = Arrangement.spacedBy(2.dp), content = rows)
    }
}

@Composable
private fun PreferenceRow(@DrawableRes icon: Int, @StringRes title: Int, value: String? = null, enabled: Boolean = true,
    checked: Boolean? = null, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val action = if (checked == null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = open)
        else Modifier.toggleable(checked, enabled = enabled, role = Role.Switch) { open() }
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraSmall).background(colors.surfaceContainerLow).then(action)
        .heightIn(min = if (value == null) 52.dp else 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(colors.secondaryContainer, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalContentColor provides colors.onSecondaryContainer) { Glyph(icon, Modifier.size(20.dp)) }
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            if (value != null) Text(value, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (checked != null) Switch(checked, onCheckedChange = null, enabled = enabled)
        else CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { Glyph(R.drawable.ic_forward, Modifier.size(20.dp)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Options(@StringRes title: Int, choices: List<T>, current: T, label: @Composable (T) -> String,
    hint: (@Composable (T) -> String)? = null, enabled: Boolean, close: () -> Unit, select: (T, () -> Unit) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = { scope.launch { sheet.hide(); if (!sheet.isVisible) close() } }
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(stringResource(title), Modifier.padding(start = 12.dp, bottom = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLargeEmphasized)
            Column(Modifier.fillMaxWidth().selectableGroup().clip(MaterialTheme.shapes.large), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                choices.forEach { choice ->
                    val selected = choice == current
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraSmall)
                        .background(if (selected) colors.secondaryContainer else colors.surfaceContainerHigh)
                        .selectable(selected, enabled = enabled && sheet.targetValue != SheetValue.Hidden, role = Role.RadioButton,
                            onClick = { if (selected) dismiss() else select(choice, dismiss) })
                        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(label(choice), style = MaterialTheme.typography.titleSmall,
                                color = if (selected) colors.onSecondaryContainer else colors.onSurface)
                            if (hint != null) Text(hint(choice), style = MaterialTheme.typography.bodySmall,
                                color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant)
                        }
                        RadioButton(selected = selected, onClick = null, enabled = enabled)
                    }
                }
            }
        }
    }
}
