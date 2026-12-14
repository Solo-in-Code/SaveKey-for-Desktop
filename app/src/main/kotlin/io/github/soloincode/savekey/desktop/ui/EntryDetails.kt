// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.copy_named
import io.github.soloincode.savekey.desktop.resources.created
import io.github.soloincode.savekey.desktop.resources.details
import io.github.soloincode.savekey.desktop.resources.entry_expired
import io.github.soloincode.savekey.desktop.resources.expires
import io.github.soloincode.savekey.desktop.resources.fields
import io.github.soloincode.savekey.desktop.resources.hide_named
import io.github.soloincode.savekey.desktop.resources.modified
import io.github.soloincode.savekey.desktop.resources.no_title
import io.github.soloincode.savekey.desktop.resources.notes
import io.github.soloincode.savekey.desktop.resources.one_time_code
import io.github.soloincode.savekey.desktop.resources.open_in_browser
import io.github.soloincode.savekey.desktop.resources.password
import io.github.soloincode.savekey.desktop.resources.show_named
import io.github.soloincode.savekey.desktop.resources.url
import io.github.soloincode.savekey.desktop.resources.username
import org.jetbrains.compose.resources.stringResource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.style.TextOverflow
import io.github.soloincode.savekey.core.Attachment
import io.github.soloincode.savekey.core.CustomIcon
import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import io.github.soloincode.savekey.desktop.resources.attachment_not_saved
import io.github.soloincode.savekey.desktop.resources.attachment_saved
import io.github.soloincode.savekey.desktop.resources.attachments
import io.github.soloincode.savekey.desktop.resources.no_app_opens_desktop
import io.github.soloincode.savekey.desktop.resources.open
import io.github.soloincode.savekey.desktop.resources.save_to
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import io.github.soloincode.savekey.desktop.resources.history
import io.github.soloincode.savekey.desktop.resources.delete
import io.github.soloincode.savekey.desktop.resources.note
import io.github.soloincode.savekey.desktop.resources.note_expired
import io.github.soloincode.savekey.desktop.resources.copy_note
import java.util.Locale

/**
 * One entry: its fields, with copy and show buttons, the one-time code, notes and dates.
 * [version] is AppState.changes: an edited entry is the same object, so without it Compose would
 * keep showing what it drew before. It must be used (here, to read the OTP settings again):
 * Compose ignores unused parameters when deciding whether to redraw.
 */
@Composable
fun EntryDetails(
    entry: KPEntry,
    customIcon: CustomIcon?,
    version: Int,
    clipboard: SecureClipboard,
    showByDefault: Boolean = false,
    /** A secure note: its text first, copied like a password (cleared later), as on iPhone. */
    isNote: Boolean = false,
    onAdvanceOtp: (() -> Unit)? = null,
    onShowVersion: ((KPEntry) -> Unit)? = null,
    onDeleteVersion: ((KPEntry) -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KeePassIcon(entry.iconID, customIcon, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Text(entry.title.ifBlank { stringResource(Res.string.no_title) }, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
        }
        if (entry.times.isExpired) {
            Text(stringResource(if (isNote) Res.string.note_expired else Res.string.entry_expired, formatDate(entry.times.expiry)), color = SK.colors.red)
        }
        Spacer(Modifier.height(16.dp))
        if (isNote && entry.notes.isNotBlank()) {
            val noteLabel = stringResource(Res.string.note)
            Section {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
                    SelectionContainer(Modifier.weight(1f)) { Text(entry.notes, modifier = Modifier.testTag("note text")) }
                    TextButton(onClick = { clipboard.copy(entry.notes, noteLabel) }, modifier = Modifier.testTag("copy note")) {
                        Text(stringResource(Res.string.copy_note))
                    }
                }
            }
        }
        if (entry.userName.isNotEmpty() || entry.password.isNotEmpty() || entry.url.isNotEmpty()) {
            Section {
                val rows = buildList {
                    if (entry.userName.isNotEmpty()) add(Field(stringResource(Res.string.username), entry.userName, false))
                    if (entry.password.isNotEmpty()) add(Field(stringResource(Res.string.password), entry.password, true))
                    if (entry.url.isNotEmpty()) add(Field(stringResource(Res.string.url), entry.url, false, isUrl = true))
                }
                rows.forEachIndexed { i, f ->
                    FieldRow(f, clipboard, entry, showByDefault)
                    if (i < rows.lastIndex) HorizontalDivider(color = SK.colors.separator)
                }
            }
        }
        val otpConfig = remember(entry, version) { OTPConfig.from(entry) }
        val files = remember(entry, version) { entry.attachments.toList() }
        otpConfig?.let { otp ->
            val label = stringResource(Res.string.one_time_code)
            Heading(label)
            Section { OtpCode(otp, onCopy = { clipboard.copy(it, label) }, onAdvance = onAdvanceOtp) }
        }
        val custom = entry.customFields.filter { !OTPConfig.isOtpField(it.key) }
        if (custom.isNotEmpty()) {
            Heading(stringResource(Res.string.fields))
            Section {
                custom.forEachIndexed { i, f ->
                    FieldRow(Field(f.key, f.value, f.isProtected), clipboard, entry, showByDefault)
                    if (i < custom.lastIndex) HorizontalDivider(color = SK.colors.separator)
                }
            }
        }
        if (files.isNotEmpty()) {
            Heading(stringResource(Res.string.attachments))
            Section { AttachmentList(files) }
        }
        if (!isNote && entry.notes.isNotBlank()) {
            Heading(stringResource(Res.string.notes))
            Section { SelectionContainer { Text(entry.notes, modifier = Modifier.padding(12.dp)) } }
        }
        Heading(stringResource(Res.string.details))
        Section {
            DateRow(stringResource(Res.string.created), entry.times.creation)
            HorizontalDivider(color = SK.colors.separator)
            DateRow(stringResource(Res.string.modified), entry.times.lastModification)
            if (entry.times.expires) {
                HorizontalDivider(color = SK.colors.separator)
                DateRow(stringResource(Res.string.expires), entry.times.expiry)
            }
        }
        // Previous versions, newest first, as on iPhone: each opens read-only, with Restore.
        val versions = remember(entry, version) { entry.history.reversed() }
        if (onShowVersion != null && versions.isNotEmpty()) {
            Heading(stringResource(Res.string.history) + " (${versions.size})")
            Section {
                versions.forEachIndexed { i, v ->
                    Row(Modifier.fillMaxWidth().clickable { onShowVersion(v) }.padding(horizontal = 12.dp, vertical = 6.dp).testTag("version $i"),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(v.title.ifBlank { stringResource(Res.string.no_title) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatDate(v.times.lastModification), color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
                        }
                        if (onDeleteVersion != null) {
                            TextButton(onClick = { onDeleteVersion(v) }, modifier = Modifier.testTag("delete version $i")) {
                                Text(stringResource(Res.string.delete), color = SK.colors.red)
                            }
                        }
                    }
                    if (i < versions.lastIndex) HorizontalDivider(color = SK.colors.separator)
                }
            }
        }
    }
}

private data class Field(val label: String, val value: String, val hidden: Boolean, val isUrl: Boolean = false)

@Composable
private fun FieldRow(f: Field, clipboard: SecureClipboard, entry: KPEntry, showByDefault: Boolean) {
    var shown by remember(entry.uuid, f.label, showByDefault) { mutableStateOf(showByDefault) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(f.label, color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
            if (f.hidden && !shown) {
                Text("•".repeat(minOf(f.value.length, 12)))
            } else {
                SelectionContainer {
                    Text(f.value, fontFamily = if (f.hidden) FontFamily.Monospace else FontFamily.Default)
                }
            }
        }
        if (f.isUrl) TextButton(onClick = { openInBrowser(f.value) }) { Text(stringResource(Res.string.open_in_browser)) }
        if (f.hidden) {
            TextButton(onClick = { shown = !shown }) {
                Text(stringResource(if (shown) Res.string.hide_named else Res.string.show_named, f.label))
            }
        }
        TextButton(onClick = { clipboard.copy(f.value, f.label) }, modifier = Modifier.testTag("copy ${f.label}")) {
            Text(stringResource(Res.string.copy_named, f.label))
        }
    }
}

@Composable
private fun DateRow(label: String, time: Instant) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, modifier = Modifier.weight(1f))
        Text(formatDate(time), color = SK.colors.secondaryText)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
        modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(SK.colors.row)) { content() }
}

/** The day only, as on iPhone for a note in a list. */
fun formatDay(time: Instant): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).withZone(ZoneId.systemDefault()).format(time)

fun formatDate(time: Instant): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(Locale.getDefault()).withZone(ZoneId.systemDefault()).format(time)

/** The entry's attachments, each with Open (in the app the system uses for it) and Save to…. */
@Composable
private fun AttachmentList(files: List<Attachment>) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val saveTitle = stringResource(Res.string.save_to)
    val savedText = stringResource(Res.string.attachment_saved, "%s")
    val notSavedText = stringResource(Res.string.attachment_not_saved, "%s")
    val noAppText = stringResource(Res.string.no_app_opens_desktop, "%s")
    LaunchedEffect(message) {
        if (message != null) {
            delay(5000)
            message = null
        }
    }
    files.forEachIndexed { i, a ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(fileSize(a.data.size.toLong()), color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = {
                scope.launch {
                    val opened = withContext(Dispatchers.IO) { openFile(TemporaryFiles.write(a.name, a.data)) }
                    if (!opened) message = noAppText.replace("%s", a.name)
                }
            }, modifier = Modifier.testTag("open ${a.name}")) { Text(stringResource(Res.string.open)) }
            TextButton(onClick = {
                val target = chooseSaveFile(saveTitle, TemporaryFiles.safeName(a.name)) ?: return@TextButton
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { target.writeBytes(a.data) }.isSuccess }
                    message = (if (ok) savedText else notSavedText).replace("%s", a.name)
                }
            }) { Text(saveTitle) }
        }
        if (i < files.lastIndex) HorizontalDivider(color = SK.colors.separator)
    }
    message?.let { Text(it, color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp)) }
}

/** "820 B", "12.4 KB", "3.1 MB", in the language's number format. */
fun fileSize(bytes: Long): String = when {
    bytes < 1000 -> "$bytes B"
    bytes < 1_000_000 -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1000.0)
    else -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1_000_000.0)
}
