package com.univera.wintodo

import android.widget.DatePicker as AndroidDatePicker
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale

// The Unicode fw keyword changes week order without changing the language, region or date format.
private val weekdayKeywords = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

@Composable
internal fun TaskDatePickerDialog(selected: String?, displayed: String, firstWeekday: Int,
    onDismiss: () -> Unit, onConfirm: (String) -> Unit, onClear: (() -> Unit)? = null,
    enabled: Boolean = true, @StringRes confirmLabel: Int = R.string.okay) {
    val deviceLocale = LocalConfiguration.current.locales[0]
    val locale = remember(deviceLocale, firstWeekday) {
        weekdayKeywords.getOrNull(firstWeekday - 1)?.let {
            Locale.Builder().setLocale(deviceLocale).setUnicodeLocaleKeyword("fw", it).build()
        } ?: deviceLocale
    }
    val years = pickerYears(displayed)
    val saver = remember(locale, years) {
        mapSaver(save = { state: DatePickerState ->
            mapOf("date" to state.selectedDateMillis, "month" to state.displayedMonthMillis,
                "input" to (state.displayMode == DisplayMode.Input))
        }, restore = {
            DatePickerState(locale, it["date"] as Long?, it["month"] as Long, years,
                if (it["input"] == true) DisplayMode.Input else DisplayMode.Picker)
        })
    }
    val state = rememberSaveable(locale, saver = saver) {
        DatePickerState(locale, selected?.let(::dateMillis), dateMillis(displayed), years)
    }
    val materialHonorsWeekStart = remember(locale, firstWeekday) {
        firstWeekday == 0 || WeekFields.of(locale).firstDayOfWeek.value == firstWeekday
    }
    DatePickerDialog(onDismissRequest = { if (enabled) onDismiss() }, confirmButton = {
        TextButton(enabled = enabled && state.selectedDateMillis != null, onClick = {
            state.selectedDateMillis?.let { onConfirm(civilDate(it)) }
        }) { Text(stringResource(confirmLabel)) }
    }, dismissButton = {
        TextButton(enabled = enabled, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    }) {
        if (materialHonorsWeekStart && onClear == null) DatePicker(state)
        else {
            val title: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DatePickerDefaults.DatePickerTitle(state.displayMode, Modifier.weight(1f))
                    if (onClear != null) TextButton(enabled = enabled, onClick = onClear) { Text(stringResource(R.string.clear_date)) }
                }
            }
            if (materialHonorsWeekStart) DatePicker(state, title = title)
            else Column {
                // Older Android WeekFields implementations ignore fw. The platform picker can
                // honor the explicit first day without changing the user's language or region.
                if (onClear != null) title()
                LegacyWeekDatePicker(state, displayed, firstWeekday)
            }
        }
    }
}

@Composable
private fun LegacyWeekDatePicker(state: DatePickerState, displayed: String, firstWeekday: Int) {
    AndroidView(modifier = Modifier.fillMaxWidth(), factory = { context ->
        AndroidDatePicker(context).apply {
            id = android.R.id.input
            val zone = ZoneId.systemDefault()
            val years = state.yearRange
            minDate = LocalDate.of(years.first, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
            maxDate = LocalDate.of(years.last, 12, 31).atStartOfDay(zone).toInstant().toEpochMilli()
            firstDayOfWeek = firstWeekday % 7 + 1 // Android Calendar uses Sunday = 1.
            val date = LocalDate.parse(state.selectedDateMillis?.let(::civilDate) ?: displayed)
            init(date.year, date.monthValue - 1, date.dayOfMonth) { _, year, month, day ->
                state.selectedDateMillis = dateMillis(LocalDate.of(year, month + 1, day).toString())
            }
        }
    })
}
