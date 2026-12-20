// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.EntryDraft
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.SystemClipboard
import io.github.soloincode.savekey.core.PasswordStrength
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.expires_on
import io.github.soloincode.savekey.desktop.resources.expires
import io.github.soloincode.savekey.desktop.resources.expiration
import io.github.soloincode.savekey.desktop.resources.saved_in
import io.github.soloincode.savekey.desktop.resources.note
import io.github.soloincode.savekey.desktop.resources.otp_choose_picture
import io.github.soloincode.savekey.desktop.resources.otp_summary_totp
import io.github.soloincode.savekey.desktop.resources.otp_summary_hotp
import io.github.soloincode.savekey.desktop.resources.otp_remove
import io.github.soloincode.savekey.desktop.resources.otp_set_up
import io.github.soloincode.savekey.desktop.resources.one_time_password
import io.github.soloincode.savekey.desktop.resources.edit
import io.github.soloincode.savekey.desktop.resources.add_field
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.custom_fields
import io.github.soloincode.savekey.desktop.resources.field_name
import io.github.soloincode.savekey.desktop.resources.field_name_reserved
import io.github.soloincode.savekey.desktop.resources.field_name_twice
import io.github.soloincode.savekey.desktop.resources.field_needs_name
import io.github.soloincode.savekey.desktop.resources.generate_password
import io.github.soloincode.savekey.desktop.resources.hide
import io.github.soloincode.savekey.desktop.resources.not_protected_value
import io.github.soloincode.savekey.desktop.resources.notes
import io.github.soloincode.savekey.desktop.resources.password
import io.github.soloincode.savekey.desktop.resources.protected_value
import io.github.soloincode.savekey.desktop.resources.remove_field
import io.github.soloincode.savekey.desktop.resources.save
import io.github.soloincode.savekey.desktop.resources.show
import io.github.soloincode.savekey.desktop.resources.tags
import io.github.soloincode.savekey.desktop.resources.tags_placeholder
import io.github.soloincode.savekey.desktop.resources.title
import io.github.soloincode.savekey.desktop.resources.url
import io.github.soloincode.savekey.desktop.resources.username
import io.github.soloincode.savekey.desktop.resources.value
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import io.github.soloincode.savekey.desktop.resources.add_attachment
import io.github.soloincode.savekey.desktop.resources.add_icon_from_picture
import io.github.soloincode.savekey.desktop.resources.attachment_name_twice
import io.github.soloincode.savekey.desktop.resources.attachment_unreadable
import io.github.soloincode.savekey.desktop.resources.attachments
import io.github.soloincode.savekey.desktop.resources.ok
import io.github.soloincode.savekey.desktop.resources.remove_attachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import io.github.soloincode.savekey.desktop.data.AutoTypeChoice
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence
import io.github.soloincode.savekey.desktop.resources.auto_type
import io.github.soloincode.savekey.desktop.resources.fill
import io.github.soloincode.savekey.desktop.resources.auto_type_one_page
import io.github.soloincode.savekey.desktop.resources.auto_type_two_pages
import io.github.soloincode.savekey.desktop.resources.auto_type_own
import io.github.soloincode.savekey.desktop.resources.auto_type_sequence
import io.github.soloincode.savekey.desktop.resources.auto_type_one_page_footer
import io.github.soloincode.savekey.desktop.resources.auto_type_two_pages_footer
import io.github.soloincode.savekey.desktop.resources.auto_type_own_footer

/**
 * Edits a draft of an entry (a new one or a copy of an existing one): the standard fields, a
 * generated password, tags, custom fields and notes. [onSave] is offered only when the draft can
 * be saved.
 */
@Composable
fun EntryEditor(
    state: AppState,
    showByDefault: Boolean,
    heading: String,
    /** A secure note (in the Notes folder): the note first; the login and one-time password only as [showsCredentials], [showsOtp]. */
    note: Boolean = false,
    showsCredentials: Boolean = true,
    showsOtp: Boolean = true,
    /** For a new note made outside the Notes folder: the folder it goes into. */
    savedIn: String? = null,
    draft: EntryDraft,
    onChange: (EntryDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    /** How Fill types this entry (Desktop only); null hides the section (notes, or no auto-type here). */
    autoType: AutoTypeChoice? = null,
    onAutoTypeChange: (AutoTypeChoice) -> Unit = {},
) {
    var pickingExpiry by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(showByDefault) }
    var generating by remember { mutableStateOf(false) }
    var settingUpOtp by remember { mutableStateOf(false) }
    var pickingIcon by remember { mutableStateOf(false) }
    var unreadable by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val db = state.database
    val problem = draft.problem()
    val pictureTitle = stringResource(Res.string.otp_choose_picture)
    val addTitle = stringResource(Res.string.add_attachment)
    val iconPictureTitle = stringResource(Res.string.add_icon_from_picture)
    // The title with Cancel and Save stays in place; the fields scroll under it.
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(heading, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) }
            SKButton(onClick = onSave, enabled = problem == null, modifier = Modifier.testTag("save")) { Text(stringResource(Res.string.save)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable { pickingIcon = true }.padding(4.dp).testTag("change icon")) {
                    KeePassIcon(draft.iconID, db?.meta?.customIcon(draft.customIconUUID), size = 44.dp)
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    Field(stringResource(Res.string.title), draft.title, "edit title") { onChange(draft.copy(title = it)) }
                }
            }
            if (note) {
                OutlinedTextField(draft.notes, { onChange(draft.copy(notes = it)) }, label = { Text(stringResource(Res.string.note)) },
                    minLines = 10, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("edit note"))
            }
            if (showsCredentials) {
                Field(stringResource(Res.string.username), draft.userName, "edit username") { onChange(draft.copy(userName = it)) }
                OutlinedTextField(
                    draft.password, { onChange(draft.copy(password = it)) },
                    label = { Text(stringResource(Res.string.password)) }, singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    textStyle = TextStyle(fontFamily = if (showPassword) FontFamily.Monospace else FontFamily.Default),
                    trailingIcon = {
                        TextButton(onClick = { showPassword = !showPassword }) {
                            Text(stringResource(if (showPassword) Res.string.hide else Res.string.show))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("edit password"),
                )
                // The strength as it is typed, as on iPhone.
                if (draft.password.isNotEmpty()) {
                    Column(Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp).testTag("editor strength")) {
                        StrengthBar(PasswordStrength.estimateBits(draft.password))
                    }
                }
                TextButton(onClick = { generating = true }, modifier = Modifier.testTag("generate")) {
                    Text(stringResource(Res.string.generate_password))
                }
                Field(stringResource(Res.string.url), draft.url, "edit url") { onChange(draft.copy(url = it)) }
            }
            OutlinedTextField(draft.tags, { onChange(draft.copy(tags = it)) }, label = { Text(stringResource(Res.string.tags)) },
                placeholder = { Text(stringResource(Res.string.tags_placeholder)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))

            // Expiration, as on iPhone and Android: a new expiry starts six months ahead.
            Section(stringResource(Res.string.expiration)) {
                Toggle(stringResource(Res.string.expires), draft.expires) { onChange(draft.copy(expires = it)) }
                if (draft.expires) {
                    Line(onClick = { pickingExpiry = true }, modifier = Modifier.testTag("edit expiry")) {
                        Text(stringResource(Res.string.expires_on), modifier = Modifier.weight(1f))
                        Text(formatDate(draft.expiry), color = SK.colors.accent)
                    }
                }
            }
            if (pickingExpiry) {
                ExpiryPicker(draft.expiry, onDismiss = { pickingExpiry = false }) {
                    pickingExpiry = false
                    onChange(draft.copy(expiry = it))
                }
            }

            // How Fill types this entry: one page (as KeePass does), two pages (Google's login, for
            // example), or the entry's own KeePass sequence.
            if (autoType != null) {
                Section(stringResource(Res.string.auto_type)) {
                    Picker(stringResource(Res.string.fill), "auto-type mode",
                        listOf(
                            AutoTypeChoice.Mode.ONE_PAGE to stringResource(Res.string.auto_type_one_page),
                            AutoTypeChoice.Mode.TWO_PAGES to stringResource(Res.string.auto_type_two_pages),
                            AutoTypeChoice.Mode.OWN to stringResource(Res.string.auto_type_own),
                        ),
                        autoType.mode,
                    ) { mode ->
                        // An own sequence starts from KeePass's default, to change rather than to write.
                        val sequence = if (mode == AutoTypeChoice.Mode.OWN && autoType.sequence.isBlank()) AutoTypeSequence.DEFAULT else autoType.sequence
                        onAutoTypeChange(autoType.copy(mode = mode, sequence = sequence))
                    }
                }
                if (autoType.mode == AutoTypeChoice.Mode.OWN) {
                    OutlinedTextField(autoType.sequence, { onAutoTypeChange(autoType.copy(sequence = it)) },
                        label = { Text(stringResource(Res.string.auto_type_sequence)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("auto-type sequence"))
                }
                Footer(stringResource(when (autoType.mode) {
                    AutoTypeChoice.Mode.ONE_PAGE -> Res.string.auto_type_one_page_footer
                    AutoTypeChoice.Mode.TWO_PAGES -> Res.string.auto_type_two_pages_footer
                    AutoTypeChoice.Mode.OWN -> Res.string.auto_type_own_footer
                }))
            }

            if (showsOtp) {
                Text(stringResource(Res.string.one_time_password), style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                val otp = draft.otp
                if (otp == null) {
                    TextButton(onClick = { settingUpOtp = true }, modifier = Modifier.testTag("otp set up")) { Text(stringResource(Res.string.otp_set_up)) }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(listOf(otp.issuer, otp.account).filter { it.isNotEmpty() }.joinToString(" · ")
                                .ifEmpty { stringResource(Res.string.one_time_password) })
                            Text(otpSummary(otp), color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { settingUpOtp = true }) { Text(stringResource(Res.string.edit)) }
                        TextButton(onClick = { onChange(draft.copy(otp = null)) }) {
                            Text(stringResource(Res.string.otp_remove), color = SK.colors.red)
                        }
                    }
                }
            }

            Text(stringResource(Res.string.custom_fields), style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            draft.fields.forEach { f ->
                fun update(changed: EntryDraft.Field) = onChange(draft.copy(fields = draft.fields.map { if (it.id == f.id) changed else it }))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    OutlinedTextField(f.key, { update(f.copy(key = it)) }, label = { Text(stringResource(Res.string.field_name)) },
                        singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(f.value, { update(f.copy(value = it)) }, label = { Text(stringResource(Res.string.value)) },
                        singleLine = true, modifier = Modifier.weight(1.5f),
                        visualTransformation = if (f.isProtected) PasswordVisualTransformation() else VisualTransformation.None)
                }
                Row {
                    TextButton(onClick = { update(f.copy(isProtected = !f.isProtected)) }) {
                        Text(stringResource(if (f.isProtected) Res.string.protected_value else Res.string.not_protected_value))
                    }
                    TextButton(onClick = { onChange(draft.copy(fields = draft.fields.filter { it.id != f.id })) }) {
                        Text(stringResource(Res.string.remove_field), color = SK.colors.red)
                    }
                }
            }
            TextButton(onClick = { onChange(draft.withField()) }) { Text(stringResource(Res.string.add_field)) }
            problem?.let {
                Text(
                    when (it) {
                        EntryDraft.Problem.FieldWithoutName -> stringResource(Res.string.field_needs_name)
                        is EntryDraft.Problem.ReservedName -> stringResource(Res.string.field_name_reserved, it.name)
                        is EntryDraft.Problem.DuplicateName -> stringResource(Res.string.field_name_twice, it.name)
                        is EntryDraft.Problem.DuplicateAttachment -> stringResource(Res.string.attachment_name_twice, it.name)
                    },
                    color = SK.colors.red,
                )
            }

            Text(stringResource(Res.string.attachments), style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            draft.attachments.forEach { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(fileSize(a.data.size.toLong()), color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { onChange(draft.copy(attachments = draft.attachments.filter { it !== a })) }) {
                        Text(stringResource(Res.string.remove_attachment, a.name), color = SK.colors.red)
                    }
                }
            }
            TextButton(onClick = {
                val files = chooseFiles(addTitle)
                if (files.isEmpty()) return@TextButton
                scope.launch {
                    var d = draft
                    for (f in files) {
                        val data = withContext(Dispatchers.IO) { runCatching { f.readBytes() }.getOrNull() }
                        if (data == null) unreadable = true else d = d.withAttachment(f.name, data)
                    }
                    onChange(d)
                }
            }, modifier = Modifier.testTag("add attachment")) { Text(addTitle) }

            if (!note) {
                OutlinedTextField(draft.notes, { onChange(draft.copy(notes = it)) }, label = { Text(stringResource(Res.string.notes)) },
                    minLines = 4, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("edit notes"))
            }
            savedIn?.let {
                Text(stringResource(Res.string.saved_in, it), color = SK.colors.secondaryText, modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
    if (generating) {
        GeneratorDialog(state.settings.generator, state.clipboard, onDismiss = { generating = false }) {
            onChange(draft.copy(password = it))
            showPassword = true
            generating = false
        }
    }
    if (pickingIcon && db != null) {
        IconPickerDialog(db, draft.iconID, draft.customIconUUID, choosePicture = { chooseFile(iconPictureTitle) },
            onDismiss = { pickingIcon = false }) { id, custom ->
            onChange(draft.copy(iconID = id, customIconUUID = custom))
            pickingIcon = false
        }
    }
    if (unreadable) {
        AlertDialog(
            onDismissRequest = { unreadable = false },
            text = { Text(stringResource(Res.string.attachment_unreadable)) },
            confirmButton = { TextButton(onClick = { unreadable = false }) { Text(stringResource(Res.string.ok)) } },
        )
    }
    if (settingUpOtp) {
        OtpSetupDialog(
            draft.otp, issuer = draft.title, account = draft.userName,
            choosePicture = { chooseFile(pictureTitle) },
            readClipboard = { SystemClipboard.get() },
            onDismiss = { settingUpOtp = false },
        ) {
            onChange(draft.copy(otp = it))
            settingUpOtp = false
        }
    }
}


@Composable
private fun Field(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(tag))
}

@Composable
private fun otpSummary(otp: OTPConfig): String = when (val k = otp.kind) {
    OTPConfig.Kind.Steam -> "Steam"
    is OTPConfig.Kind.Hotp -> stringResource(Res.string.otp_summary_hotp, otp.digits, k.counter)
    OTPConfig.Kind.Totp -> stringResource(Res.string.otp_summary_totp, otp.digits, otp.period)
}
