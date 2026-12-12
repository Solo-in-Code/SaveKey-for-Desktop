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
import androidx.compose.material3.Button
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
import io.github.soloincode.savekey.core.PasswordGenerator
import io.github.soloincode.savekey.core.PasswordOptions
import io.github.soloincode.savekey.desktop.resources.Res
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
import org.jetbrains.compose.resources.stringResource

/**
 * Edits a draft of an entry (a new one or a copy of an existing one): the standard fields, a
 * generated password, tags, custom fields and notes. [onSave] is offered only when the draft can
 * be saved.
 */
@Composable
fun EntryEditor(
    showByDefault: Boolean,
    heading: String,
    draft: EntryDraft,
    onChange: (EntryDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    var showPassword by remember { mutableStateOf(showByDefault) }
    val problem = draft.problem()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(heading, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) }
            Button(onClick = onSave, enabled = problem == null, modifier = Modifier.testTag("save")) { Text(stringResource(Res.string.save)) }
        }
        Spacer(Modifier.height(16.dp))
        Field(stringResource(Res.string.title), draft.title, "edit title") { onChange(draft.copy(title = it)) }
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
        TextButton(onClick = { onChange(draft.copy(password = PasswordGenerator.generate(PasswordOptions()))); showPassword = true },
            modifier = Modifier.testTag("generate")) {
            Text(stringResource(Res.string.generate_password))
        }
        Field(stringResource(Res.string.url), draft.url, "edit url") { onChange(draft.copy(url = it)) }
        OutlinedTextField(draft.tags, { onChange(draft.copy(tags = it)) }, label = { Text(stringResource(Res.string.tags)) },
            placeholder = { Text(stringResource(Res.string.tags_placeholder)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))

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
                    is EntryDraft.Problem.DuplicateAttachment -> stringResource(Res.string.field_name_twice, it.name)
                },
                color = SK.colors.red,
            )
        }

        OutlinedTextField(draft.notes, { onChange(draft.copy(notes = it)) }, label = { Text(stringResource(Res.string.notes)) },
            minLines = 4, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("edit notes"))
    }
}

@Composable
private fun Field(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(tag))
}
