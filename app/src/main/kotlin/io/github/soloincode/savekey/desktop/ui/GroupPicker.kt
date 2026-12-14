// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.database_top_group
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.unnamed
import org.jetbrains.compose.resources.stringResource

/**
 * Chooses a group (Move to…), as on iPhone and Android: the tree without the Recycle Bin, with the
 * current group checked and groups that can't be chosen (a group's own subgroups) dimmed.
 */
@Composable
fun GroupPickerDialog(db: Database, title: String, current: KPGroup?, allowed: (KPGroup) -> Boolean, onDismiss: () -> Unit, onPick: (KPGroup) -> Unit) {
    val c = SK.colors
    val rows = remember(db) {
        buildList {
            fun walk(g: KPGroup, depth: Int) {
                if (g === db.recycleBin) return
                add(g to depth)
                g.groups.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }).forEach { walk(it, depth + 1) }
            }
            walk(db.root, 0)
        }
    }
    val topGroup = stringResource(Res.string.database_top_group)
    val unnamed = stringResource(Res.string.unnamed)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.width(480.dp).heightIn(max = 600.dp), shape = RoundedCornerShape(14.dp), color = c.background) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                }
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    Section(null) {
                        LazyColumn {
                            items(rows, key = { it.first.uuid }) { (g, depth) ->
                                val ok = allowed(g)
                                Line(onClick = if (ok) ({ onPick(g) }) else null, modifier = Modifier.testTag("group ${g.name}")) {
                                    Spacer(Modifier.width((depth * 16).dp))
                                    KeePassIcon(g.iconID, db.meta.customIcon(g.customIconUUID), size = 26.dp, dimmed = !ok)
                                    Spacer(Modifier.width(12.dp))
                                    val name = if (g === db.root) topGroup else g.name.ifEmpty { unnamed }
                                    Text(name, color = if (ok) c.text else c.tertiaryText, modifier = Modifier.weight(1f))
                                    if (g === current) Text("✓", color = c.accent)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}
