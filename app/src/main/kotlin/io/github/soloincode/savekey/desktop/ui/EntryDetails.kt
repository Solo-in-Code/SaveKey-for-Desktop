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
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.desktop.resources.card_expired
import androidx.compose.runtime.MutableState
import androidx.compose.ui.graphics.Color
import io.github.soloincode.savekey.core.PasswordStrength
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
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
        // A payment card is shown the way the iPhone app shows it: its picture and its details first.
        val card = remember(entry, version) { PaymentCard.from(entry) }
        val revealCard = remember(entry.uuid) { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            EntryIcon(entry, customIcon, size = 40.dp, dimmed = entry.times.isExpired)
            Spacer(Modifier.width(12.dp))
            Text(entry.title.ifBlank { stringResource(Res.string.no_title) }, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
        }
        // Tags under the title, as on iPhone.
        if (entry.tags.isNotEmpty()) {
            FlowRow(Modifier.padding(start = 52.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tag in entry.tags) {
                    Text(tag, style = MaterialTheme.typography.labelMedium, modifier = Modifier
                        .background(SK.colors.accent.copy(alpha = 0.15f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp).testTag("tag $tag"))
                }
            }
        }
        if (entry.times.isExpired) {
            Text(stringResource(
                when {
                    card != null -> Res.string.card_expired
                    isNote -> Res.string.note_expired
                    else -> Res.string.entry_expired
                },
                formatDate(entry.times.expiry),
            ), color = SK.colors.red)
        }
        Spacer(Modifier.height(16.dp))
        if (card != null) {
            CardPreview(card, entry.title, revealCard)
            CardDetails(entry, card, revealCard, clipboard, showByDefault)
            Spacer(Modifier.height(16.dp))
        }
        if (isNote && entry.notes.isNotBlank()) {
            val noteLabel = stringResource(Res.string.note)
            DetailsSection {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
                    SelectionContainer(Modifier.weight(1f)) { Text(entry.notes, modifier = Modifier.testTag("note text")) }
                    TextButton(onClick = { clipboard.copy(entry.notes, noteLabel) }, modifier = Modifier.testTag("copy note")) {
                        Text(stringResource(Res.string.copy_note))
                    }
                }
            }
        }
        if (entry.userName.isNotEmpty() || entry.password.isNotEmpty() || entry.url.isNotEmpty()) {
            DetailsSection {
                val rows = buildList {
                    if (entry.userName.isNotEmpty()) add(DetailField(stringResource(Res.string.username), entry.userName, false))
                    if (entry.password.isNotEmpty()) add(DetailField(stringResource(Res.string.password), entry.password, true, strength = true))
                    if (entry.url.isNotEmpty()) add(DetailField(stringResource(Res.string.url), entry.url, false, isUrl = true))
                }
                rows.forEachIndexed { i, f ->
                    DetailFieldRow(f, clipboard, entry, showByDefault)
                    if (i < rows.lastIndex) HorizontalDivider(color = SK.colors.separator)
                }
            }
        }
        val otpConfig = remember(entry, version) { OTPConfig.from(entry) }
        // A card's photos are shown with the card.
        val files = remember(entry, version) { entry.attachments.filter { card == null || it.name !in PaymentCard.IMAGE_NAMES } }
        otpConfig?.let { otp ->
            val label = stringResource(Res.string.one_time_code)
            DetailsHeading(label)
            DetailsSection { OtpCode(otp, onCopy = { clipboard.copy(it, label) }, onAdvance = onAdvanceOtp) }
        }
        val cardKeys = card?.fieldKeys.orEmpty()
        val custom = entry.customFields.filter { !OTPConfig.isOtpField(it.key) && it.key !in cardKeys }
        if (custom.isNotEmpty()) {
            DetailsHeading(stringResource(Res.string.fields))
            DetailsSection {
                custom.forEachIndexed { i, f ->
                    DetailFieldRow(DetailField(f.key, f.value, f.isProtected), clipboard, entry, showByDefault)
                    if (i < custom.lastIndex) HorizontalDivider(color = SK.colors.separator)
                }
            }
        }
        if (files.isNotEmpty()) {
            DetailsHeading(stringResource(Res.string.attachments))
            DetailsSection { AttachmentList(files) }
        }
        if (!isNote && entry.notes.isNotBlank()) {
            DetailsHeading(stringResource(Res.string.notes))
            DetailsSection { SelectionContainer { Text(entry.notes, modifier = Modifier.padding(12.dp)) } }
        }
        DetailsHeading(stringResource(Res.string.details))
        DetailsSection {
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
            DetailsHeading(stringResource(Res.string.history) + " (${versions.size})")
            DetailsSection {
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

/** A row of the details: [display] is how a shown value is written (a card number in groups). */
internal data class DetailField(
    val label: String,
    val value: String,
    val hidden: Boolean,
    val isUrl: Boolean = false,
    val display: String? = null,
    /** How it is written while hidden (a card number: "•••• 1111"). */
    val hiddenDisplay: String? = null,
    /** Show the strength under it (the password, as on iPhone). */
    val strength: Boolean = false,
    val copyable: Boolean = true,
    val warning: Boolean = false,
)

/** A field with Copy, and Show/Hide when hidden. [reveal], if given, is shared with something else (a card's picture). */
@Composable
internal fun DetailFieldRow(f: DetailField, clipboard: SecureClipboard, entry: KPEntry, showByDefault: Boolean,
    reveal: MutableState<Boolean>? = null) {
    val own = remember(entry.uuid, f.label, showByDefault) { mutableStateOf(showByDefault) }
    var shown by (reveal ?: own)
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.label, color = if (f.warning) SK.colors.red else SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
                if (f.hidden && !shown) {
                    Text(f.hiddenDisplay ?: "•".repeat(minOf(f.value.length, 12)))
                } else {
                    SelectionContainer {
                        // A shown secret has its digits and symbols in colour, as on iPhone and Android.
                        if (f.hidden && f.display == null) {
                            Text(colouredPassword(f.value, SK.colors), fontFamily = FontFamily.Monospace, modifier = Modifier.testTag("shown ${f.label}"))
                        } else {
                            Text(f.display ?: f.value, fontFamily = if (f.hidden) FontFamily.Monospace else FontFamily.Default,
                                color = if (f.warning) SK.colors.red else Color.Unspecified)
                        }
                    }
                }
            }
            if (f.isUrl) TextButton(onClick = { openInBrowser(f.value) }) { Text(stringResource(Res.string.open_in_browser)) }
            if (f.hidden) {
                TextButton(onClick = { shown = !shown }) {
                    Text(stringResource(if (shown) Res.string.hide_named else Res.string.show_named, f.label))
                }
            }
            if (f.copyable) {
                TextButton(onClick = { clipboard.copy(f.value, f.label) }, modifier = Modifier.testTag("copy ${f.label}")) {
                    Text(stringResource(Res.string.copy_named, f.label))
                }
            }
        }
        if (f.strength) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp).testTag("strength ${f.label}")) {
                StrengthBar(PasswordStrength.estimateBits(f.value))
            }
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
internal fun DetailsHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
        modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
}

@Composable
internal fun DetailsSection(content: @Composable () -> Unit) {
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
