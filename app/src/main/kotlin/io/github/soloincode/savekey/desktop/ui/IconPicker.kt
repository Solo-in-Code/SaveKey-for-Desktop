// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.soloincode.savekey.core.CustomIcon
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.desktop.data.IconImage
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.add_icon_from_picture
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.custom_icons
import io.github.soloincode.savekey.desktop.resources.icon
import io.github.soloincode.savekey.desktop.resources.image_unreadable
import io.github.soloincode.savekey.desktop.resources.ok
import io.github.soloincode.savekey.desktop.resources.standard_icons
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.util.UUID

/**
 * Chooses an entry's icon, as on iPhone and Android: the database's custom icons, a new one from
 * a picture, and the 69 standard icons. [onPick] gets the standard icon id and the custom icon
 * (null for a standard one).
 */
@Composable
fun IconPickerDialog(
    db: Database,
    iconID: Int,
    customIconUUID: UUID?,
    choosePicture: () -> File?,
    onDismiss: () -> Unit,
    onPick: (Int, UUID?) -> Unit,
) {
    var problem by remember { mutableStateOf(false) }
    val customIcons = db.meta.customIcons.toList()
    val c = SK.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.width(560.dp).height(600.dp), shape = RoundedCornerShape(14.dp), color = c.background) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.icon), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                }
                LazyVerticalGrid(GridCells.Adaptive(minSize = 56.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    if (customIcons.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { GridHeader(stringResource(Res.string.custom_icons)) }
                        items(customIcons, key = { "c" + it.uuid }) { icon ->
                            Cell(customIconUUID == icon.uuid, "custom icon", { onPick(iconID, icon.uuid) }) { KeePassIcon(0, icon, size = 40.dp) }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        TextButton(onClick = {
                            val file = choosePicture() ?: return@TextButton
                            val png = IconImage.fromPicture(file)
                            if (png == null) {
                                problem = true
                            } else {
                                // Added to the database at once (as on iPhone); saved with the entry.
                                val icon = CustomIcon(data = png)
                                db.meta.customIcons.add(icon)
                                onPick(iconID, icon.uuid)
                            }
                        }) { Text(stringResource(Res.string.add_icon_from_picture)) }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { GridHeader(stringResource(Res.string.standard_icons)) }
                    items((0 until KeePassIcons.count).toList(), key = { "s$it" }) { id ->
                        Cell(customIconUUID == null && iconID == id, "icon $id", { onPick(id, null) }) { KeePassIcon(id, null, size = 40.dp) }
                    }
                }
            }
        }
    }
    if (problem) {
        AlertDialog(
            onDismissRequest = { problem = false },
            title = { Text(stringResource(Res.string.icon)) },
            text = { Text(stringResource(Res.string.image_unreadable)) },
            confirmButton = { TextButton(onClick = { problem = false }) { Text(stringResource(Res.string.ok)) } },
        )
    }
}

@Composable
private fun GridHeader(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
}

@Composable
private fun Cell(selected: Boolean, tag: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.padding(4.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.clip(RoundedCornerShape(12.dp))
                .border(3.dp, if (selected) SK.colors.accent else Color.Transparent, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick).padding(5.dp).testTag(tag),
        ) { content() }
    }
}
