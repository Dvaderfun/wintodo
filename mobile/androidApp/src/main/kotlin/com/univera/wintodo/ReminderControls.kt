package com.univera.wintodo

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.univera.wintodo.shared.TaskItem
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private enum class ReminderPicker { Choices, Date, Time }

// A picker date is a civil day, not midnight in UTC. During a DST gap there is
// no valid instant; during a fold prefer the first occurrence still in the future.
internal fun futureReminder(date: LocalDate, time: LocalTime, clock: Clock): Instant? {
    val local = date.atTime(time)
    val now = clock.instant()
    return clock.zone.rules.getValidOffsets(local).map(local::toInstant).firstOrNull { it > now }
}

@Composable
internal fun ReminderRow(task: TaskItem, model: TasksViewModel, firstWeekday: Int) {
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val zone = ZoneId.systemDefault()
    val clock = remember(zone) { Clock.system(zone) }
    val is24Hour = !preview && DateFormat.is24HourFormat(context)
    val locale = LocalConfiguration.current.locales[0]
    val timeFormat = remember(locale, is24Hour, zone) {
        java.time.format.DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm"), locale)
    }
    var picker by rememberSaveable(task.id) { mutableStateOf<ReminderPicker?>(null) }
    var pickedDay by rememberSaveable(task.id) { mutableStateOf("") }
    var pickedMinute by rememberSaveable(task.id) { mutableIntStateOf(9 * 60) }
    var invalidTime by rememberSaveable(task.id) { mutableStateOf(false) }
    var notificationsOn by remember { mutableStateOf(true) }
    val at = task.reminderAtMillis
    val owner = LocalLifecycleOwner.current
    if (at != null && !preview) DisposableEffect(context, owner) {
        fun update() { notificationsOn = ReminderDelivery.notificationsEnabled(context) }
        update()
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) update() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = ReminderDelivery.notificationsEnabled(context)
    }
    fun save(instant: Instant) {
        if (instant <= clock.instant()) { invalidTime = true; return }
        model.submit(onSuccess = {
            picker = null
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else notificationsOn = ReminderDelivery.notificationsEnabled(context)
        }) { setReminder(task.id, instant.toEpochMilli()) }
    }
    val storedLocal = at?.let { Instant.ofEpochMilli(it).atZone(zone) }
    val label = storedLocal?.let { stringResource(R.string.reminder_at, timeFormat.format(it)) }
        ?: stringResource(R.string.remind_me)
    ScheduleRow(R.drawable.ic_remind, label, enabled = !model.busy && !task.isCompleted, open = {
        invalidTime = false; picker = ReminderPicker.Choices
    }, removeLabel = if (at != null) stringResource(R.string.remove_reminder) else null,
        remove = { model.submit { setReminder(task.id, null) } }, removeEnabled = !model.busy,
        support = listOfNotNull(storedLocal?.let { displayDate(it.toLocalDate().toString()) },
            if (task.isCompleted) stringResource(R.string.reminder_completed_hint) else null).joinToString("\n").ifEmpty { null })
    if (at != null && !task.isCompleted) {
        if (!notificationsOn) TextButton(onClick = { context.startActivity(ReminderDelivery.settingsIntent(context)) }) {
            Text(stringResource(R.string.reminder_notifications_off))
        } else if (model.reminderScheduleFailed) TextButton(enabled = !model.busy, onClick = model::refresh) {
            Text(stringResource(R.string.reminder_schedule_retry))
        }
    }
    when (picker) {
        null -> Unit
        ReminderPicker.Choices -> AlertDialog(onDismissRequest = { if (!model.busy) picker = null },
            title = { Text(stringResource(R.string.remind_me)) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DropdownMenuItem(enabled = !model.busy, text = { Text(stringResource(R.string.remind_in_hour)) },
                        onClick = { save(clock.instant().truncatedTo(ChronoUnit.MINUTES).plus(1, ChronoUnit.HOURS)) })
                    val tomorrow = LocalDate.now(clock).plusDays(1).atTime(9, 0).atZone(zone)
                    DropdownMenuItem(enabled = !model.busy, text = { Text(stringResource(R.string.remind_tomorrow, timeFormat.format(tomorrow))) },
                        onClick = { save(tomorrow.toInstant()) })
                    DropdownMenuItem(enabled = !model.busy, text = { Text(stringResource(R.string.pick_date_time)) }, onClick = {
                        val initial = storedLocal?.takeIf { it.toInstant() > clock.instant() } ?: tomorrow
                        pickedDay = initial.toLocalDate().toString()
                        pickedMinute = initial.hour * 60 + initial.minute
                        invalidTime = false; picker = ReminderPicker.Date
                    })
                    Text(stringResource(R.string.reminder_delivery_hint), Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }, confirmButton = { TextButton(enabled = !model.busy, onClick = { picker = null }) { Text(stringResource(R.string.cancel)) } })
        ReminderPicker.Date -> {
            TaskDatePickerDialog(pickedDay, pickedDay, firstWeekday, onDismiss = { picker = null }, onConfirm = {
                pickedDay = it; invalidTime = false; picker = ReminderPicker.Time
            }, confirmLabel = R.string.pick_time)
        }
        ReminderPicker.Time -> {
            // Material's saver retains the last valid time, but not a visible invalid edit.
            val saver = remember(is24Hour) {
                listSaver<TimePickerState, Int>(save = {
                    listOf(it.hour, it.minute, it.hourInput, it.minuteInput, if (it.selection == TimePickerSelectionMode.Minute) 1 else 0)
                }, restore = {
                    TimePickerState(it[0], it[1], is24Hour,
                        if (it[4] == 1) TimePickerSelectionMode.Minute else TimePickerSelectionMode.Hour).apply {
                        hourInput = it[2]; minuteInput = it[3]
                    }
                })
            }
            val time = rememberSaveable(saver = saver) { TimePickerState(pickedMinute / 60, pickedMinute % 60, is24Hour) }
            val canAcceptTime = !model.busy && time.isInputValid
            AlertDialog(onDismissRequest = { if (!model.busy) picker = null },
                title = { Text(stringResource(R.string.remind_me)) }, text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = canAcceptTime, onClick = {
                            pickedMinute = time.hour * 60 + time.minute; picker = ReminderPicker.Date
                        }) { Text(displayDate(pickedDay, full = true)) }
                        TimeInput(time)
                        if (!time.isInputValid || invalidTime) Text(
                            stringResource(if (time.isInputValid) R.string.reminder_invalid_time else R.string.reminder_invalid_input),
                            color = MaterialTheme.colorScheme.error)
                    }
                }, confirmButton = { TextButton(enabled = canAcceptTime, onClick = {
                    val instant = futureReminder(LocalDate.parse(pickedDay), LocalTime.of(time.hour, time.minute), clock)
                    if (instant == null) invalidTime = true else save(instant)
                }) { Text(stringResource(R.string.save)) } },
                dismissButton = { TextButton(enabled = !model.busy, onClick = { picker = null }) { Text(stringResource(R.string.cancel)) } })
        }
    }
}
