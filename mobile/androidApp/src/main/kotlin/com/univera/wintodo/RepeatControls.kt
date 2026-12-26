package com.univera.wintodo

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.univera.wintodo.shared.MobileRepeatRule
import com.univera.wintodo.shared.TaskBoard
import com.univera.wintodo.shared.TaskItem
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields

private enum class RepeatUnit(val frequency: String, val nameId: Int, val presetId: Int, val everyId: Int) {
    Day("DAILY", R.string.repeat_days, R.string.repeat_daily, R.plurals.repeat_every_days),
    Week("WEEKLY", R.string.repeat_weeks, R.string.repeat_weekly, R.plurals.repeat_every_weeks),
    Month("MONTHLY", R.string.repeat_months, R.string.repeat_monthly, R.plurals.repeat_every_months),
    Year("YEARLY", R.string.repeat_years, R.string.repeat_yearly, R.plurals.repeat_every_years),
}
private val weekdayCodes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
private val workdays = setOf(1, 2, 3, 4, 5)
private val presets = listOf(
    "FREQ=DAILY" to R.string.repeat_daily,
    "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR" to R.string.repeat_weekdays,
    "FREQ=WEEKLY" to R.string.repeat_weekly,
    "FREQ=MONTHLY" to R.string.repeat_monthly,
    "FREQ=YEARLY" to R.string.repeat_yearly,
)

@Composable
internal fun repeatLabel(rule: MobileRepeatRule): String {
    val unit = RepeatUnit.entries.first { it.frequency == rule.frequency }
    if (rule.interval == 1 && rule.weekdays == workdays) return stringResource(R.string.repeat_weekdays)
    val label = if (rule.interval == 1) stringResource(unit.presetId)
        else pluralStringResource(unit.everyId, rule.interval, rule.interval)
    if (rule.weekdays.isEmpty()) return label
    val locale = LocalConfiguration.current.locales[0]
    val days = rule.weekdays.sorted().joinToString(", ") { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale) }
    return stringResource(R.string.repeat_on_days, label, days)
}

@Composable
internal fun RepeatRow(task: TaskItem, board: TaskBoard, model: TasksViewModel) {
    val rule = remember(task.repeatRule) { task.repeatRule?.let(MobileRepeatRule::parse) }
    var choosing by rememberSaveable(task.id) { mutableStateOf(false) }
    var custom by rememberSaveable(task.id) { mutableStateOf(false) }
    fun save(raw: String) {
        model.submit(onSuccess = { choosing = false; custom = false }) { setRepeat(task.id, raw) }
    }
    ScheduleRow(R.drawable.ic_repeat, rule?.let { repeatLabel(it) } ?: stringResource(R.string.repeat_task),
        enabled = !model.busy && !task.isCompleted, open = { choosing = true },
        removeLabel = if (task.repeatRule != null) stringResource(R.string.stop_repeat) else null,
        remove = { model.submit { setRepeat(task.id, null) } }, removeEnabled = !model.busy)
    if (choosing) AlertDialog(onDismissRequest = { if (!model.busy) choosing = false },
        title = { Text(stringResource(R.string.repeat_task)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((raw, label) in presets) {
                    val preset = remember(raw) { checkNotNull(MobileRepeatRule.parse(raw)) }
                    val selected = preset.frequency == rule?.frequency && preset.interval == rule.interval && preset.weekdays == rule.weekdays
                    DropdownMenuItem(text = { Text(stringResource(label)) }, enabled = !model.busy,
                        trailingIcon = { if (selected) Glyph(R.drawable.ic_check, label = stringResource(R.string.repeat_selected)) },
                        onClick = { if (selected) choosing = false else save(raw) })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.repeat_custom)) }, enabled = !model.busy,
                    onClick = { choosing = false; custom = true })
                if (task.dueDate == null && task.repeatRule == null) Text(stringResource(R.string.repeat_first_due),
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(enabled = !model.busy, onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) } })
    if (custom) CustomRepeat(rule, board.firstWeekday, !model.busy, { custom = false }, ::save)
}

@Composable
private fun CustomRepeat(rule: MobileRepeatRule?, firstWeekday: Int, enabled: Boolean, close: () -> Unit, save: (String) -> Unit) {
    var unit by rememberSaveable { mutableStateOf(RepeatUnit.entries.find { it.frequency == rule?.frequency } ?: RepeatUnit.Week) }
    var interval by rememberSaveable { mutableStateOf((rule?.interval ?: 1).toString()) }
    var selectedDays by rememberSaveable { mutableIntStateOf(rule?.weekdays.orEmpty().fold(0) { mask, day -> mask or (1 shl (day - 1)) }) }
    var unitsOpen by remember { mutableStateOf(false) }
    val n = interval.toIntOrNull()?.takeIf { it in 1..999 }
    val locale = LocalConfiguration.current.locales[0]
    AlertDialog(onDismissRequest = { if (enabled) close() }, title = { Text(stringResource(R.string.repeat_custom)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(interval, { if (it.length <= 3 && it.all { digit -> digit in '0'..'9' }) interval = it },
                    enabled = enabled, singleLine = true, label = { Text(stringResource(R.string.repeat_every)) },
                    isError = interval.isNotEmpty() && n == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Box {
                    OutlinedButton(enabled = enabled, onClick = { unitsOpen = true }) {
                        Text(stringResource(unit.nameId)); Glyph(R.drawable.ic_expand)
                    }
                    DropdownMenu(unitsOpen, { unitsOpen = false }) {
                        for (option in RepeatUnit.entries) DropdownMenuItem(text = { Text(stringResource(option.nameId)) },
                            onClick = { unit = option; unitsOpen = false })
                    }
                }
                if (unit == RepeatUnit.Week) {
                    Text(stringResource(R.string.repeat_choose_days), style = MaterialTheme.typography.labelLarge)
                    val first = firstWeekday.takeIf { it in 1..7 } ?: WeekFields.of(locale).firstDayOfWeek.value
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(7) { offset ->
                            val day = DayOfWeek.of((first - 1 + offset) % 7 + 1)
                            val bit = 1 shl (day.value - 1)
                            FilterChip(selected = selectedDays and bit != 0, enabled = enabled, onClick = { selectedDays = selectedDays xor bit },
                                label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) },
                                modifier = Modifier.semantics { contentDescription = day.getDisplayName(TextStyle.FULL, locale) })
                        }
                    }
                    if (selectedDays == 0) Text(stringResource(R.string.repeat_due_weekday), style = MaterialTheme.typography.bodySmall)
                }
            }
        }, confirmButton = { TextButton(enabled = enabled && n != null, onClick = {
            val days = weekdayCodes.filterIndexed { i, _ -> selectedDays and (1 shl i) != 0 }
            save(buildString {
                append("FREQ=").append(unit.frequency)
                if (n != 1) append(";INTERVAL=").append(n)
                if (unit == RepeatUnit.Week && days.isNotEmpty()) append(";BYDAY=").append(days.joinToString(","))
            })
        }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(enabled = enabled, onClick = close) { Text(stringResource(R.string.cancel)) } })
}
