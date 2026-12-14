// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.add_icon_from_picture
import io.github.soloincode.savekey.desktop.resources.group_name
import io.github.soloincode.savekey.desktop.resources.include_in_search
import io.github.soloincode.savekey.desktop.resources.inherit
import io.github.soloincode.savekey.desktop.resources.no
import io.github.soloincode.savekey.desktop.resources.notes
import io.github.soloincode.savekey.desktop.resources.save
import io.github.soloincode.savekey.desktop.resources.yes
import org.jetbrains.compose.resources.stringResource
import java.util.UUID

/** What the group dialog edits, as the iPhone's group editor: name, icon, notes and "Include in search" (null = inherit). */
data class GroupForm(
    val name: String = "",
    val iconID: Int = 48,
    val customIconUUID: UUID? = null,
    val notes: String = "",
    val searching: Boolean? = null,
) {
    fun applyTo(g: KPGroup) {
        g.name = name.trim()
        g.iconID = iconID
        g.customIconUUID = customIconUUID
        g.notes = notes
        g.enableSearching = searching
        g.times.touch(modified = true)
    }

    companion object {
        fun of(g: KPGroup) = GroupForm(g.name, g.iconID, g.customIconUUID, g.notes, g.enableSearching)
    }
}

/** "New group" / "Edit group": the group's name, icon, notes and whether its entries are searched. */
@Composable
fun GroupDialog(title: String, db: Database, initial: GroupForm, onSave: (GroupForm) -> Unit, onDismiss: () -> Unit) {
    var form by remember { mutableStateOf(initial) }
    var pickingIcon by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val pictureTitle = stringResource(Res.string.add_icon_from_picture)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.widthIn(min = 380.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable { pickingIcon = true }.padding(4.dp).testTag("group icon")) {
                        KeePassIcon(form.iconID, db.meta.customIcon(form.customIconUUID), size = 40.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(form.name, { form = form.copy(name = it) }, label = { Text(stringResource(Res.string.group_name)) },
                        singleLine = true, modifier = Modifier.weight(1f).focusRequester(focus).testTag("name"))
                }
                OutlinedTextField(form.notes, { form = form.copy(notes = it) }, label = { Text(stringResource(Res.string.notes)) },
                    minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("group notes"))
                // In the normal text colour: a dialog's text area dims its content.
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    Picker(
                        stringResource(Res.string.include_in_search), "include in search",
                        listOf(null to stringResource(Res.string.inherit), true to stringResource(Res.string.yes), false to stringResource(Res.string.no)),
                        form.searching,
                    ) { form = form.copy(searching = it) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(form); onDismiss() }, enabled = form.name.isNotBlank(), modifier = Modifier.testTag("confirm")) {
                Text(stringResource(Res.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
    if (pickingIcon) {
        IconPickerDialog(db, form.iconID, form.customIconUUID, choosePicture = { chooseFile(pictureTitle) },
            onDismiss = { pickingIcon = false }) { id, custom ->
            form = form.copy(iconID = id, customIconUUID = custom)
            pickingIcon = false
        }
    }
}
