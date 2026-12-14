// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.expires_on
import io.github.soloincode.savekey.desktop.resources.next
import io.github.soloincode.savekey.desktop.resources.ok
import org.jetbrains.compose.resources.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

/** The date, then the time, an entry expires on, as Android picks them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpiryPicker(initial: Instant, onDismiss: () -> Unit, onPick: (Instant) -> Unit) {
    val zone = ZoneId.systemDefault()
    val start = initial.atZone(zone)
    var date by remember { mutableStateOf<LocalDate?>(null) }
    val chosen = date
    if (chosen == null) {
        // The date picker counts days as UTC midnights.
        val dateState = rememberDatePickerState(initialSelectedDateMillis = start.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                }, enabled = dateState.selectedDateMillis != null, modifier = Modifier.testTag("expiry date next")) { Text(stringResource(Res.string.next)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        ) {
            DatePicker(dateState, modifier = Modifier.testTag("expiry date"))
        }
    } else {
        val timeState = rememberTimePickerState(start.hour, start.minute, is24Hour = uses24Hours(Locale.getDefault()))
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(Res.string.expires_on)) },
            text = {
                // In SaveKey's blue, not Material's purple.
                val c = SK.colors
                TimePicker(timeState, colors = TimePickerDefaults.colors(
                    selectorColor = c.accent,
                    clockDialColor = c.secondaryText.copy(alpha = 0.12f),
                    timeSelectorSelectedContainerColor = c.accent.copy(alpha = 0.18f),
                    timeSelectorSelectedContentColor = c.accent,
                    periodSelectorSelectedContainerColor = c.accent.copy(alpha = 0.18f),
                    periodSelectorSelectedContentColor = c.accent,
                    periodSelectorBorderColor = c.secondaryText.copy(alpha = 0.4f),
                ))
            },
            confirmButton = {
                TextButton(onClick = {
                    onPick(chosen.atTime(LocalTime.of(timeState.hour, timeState.minute)).atZone(zone).toInstant())
                }, modifier = Modifier.testTag("expiry time ok")) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

/** Whether the language writes times on a 24-hour clock. */
private fun uses24Hours(locale: Locale): Boolean =
    !DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale).contains('a')
