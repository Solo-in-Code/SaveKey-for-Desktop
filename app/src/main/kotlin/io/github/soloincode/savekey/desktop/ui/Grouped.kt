// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Grouped rows on rounded cards, as in the iPhone's Settings and forms: Settings, New database,
 * Database settings.
 */

/** A titled group of rows on a rounded card, as in the iPhone's Settings. */
@Composable
fun Section(title: String?, rows: @Composable ColumnScope.() -> Unit) {
    if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 6.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(SK.colors.row), content = rows)
}

@Composable
fun Footer(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = SK.colors.secondaryText,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
}

@Composable
fun Line(onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Line(onClick = { onChange(!checked) }, modifier = Modifier.testTag(label)) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked, onCheckedChange = onChange, colors = switchColors())
    }
}

/** The current choice; clicking opens the list of choices (like an iOS menu picker). */
/** A drop-down menu in the app's look: the colour of the rows (as the username field's) and their rounded corners. */
@Composable
fun SKDropdownMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(10.dp),
        containerColor = SK.colors.row,
        tonalElevation = 0.dp,
        content = content,
    )
}

@Composable
fun <T> Picker(label: String, tag: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Line(onClick = { open = true }, modifier = Modifier.testTag(tag)) {
            Text(label, modifier = Modifier.weight(1f))
            Text(options.firstOrNull { it.first == selected }?.second.orEmpty(), color = SK.colors.secondaryText)
            Text("  ▾", color = SK.colors.secondaryText)
        }
        // Anchored at the row's bottom right, so the choices open under the current one.
        Box(Modifier.align(Alignment.BottomEnd)) {
            SKDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for ((value, text) in options) {
                    DropdownMenuItem(
                        text = { Text(text) },
                        leadingIcon = { Text(if (value == selected) "✓" else "", modifier = Modifier.width(16.dp)) },
                        onClick = {
                            open = false
                            onSelect(value)
                        },
                    )
                }
            }
        }
    }
}

/** A row with a label and − / + buttons, like an iOS stepper. */
@Composable
fun Stepper(label: String, canMinus: Boolean, canPlus: Boolean, enabled: Boolean = true, onMinus: () -> Unit, onPlus: () -> Unit) {
    Line {
        Text(label, modifier = Modifier.weight(1f))
        TextButton(onClick = onMinus, enabled = enabled && canMinus) { Text("−", fontSize = 20.sp) }
        TextButton(onClick = onPlus, enabled = enabled && canPlus) { Text("+", fontSize = 20.sp) }
    }
}

/** A row that does something when clicked, in the accent colour (red when [destructive]). */
@Composable
fun Action(label: String, enabled: Boolean = true, destructive: Boolean = false, tag: String = label, onClick: () -> Unit) {
    val c = SK.colors
    Line(onClick = if (enabled) onClick else null, modifier = Modifier.testTag(tag)) {
        Text(label, color = if (!enabled) c.tertiaryText else if (destructive) c.red else c.accent)
    }
}

/** An error under a section, in red. */
@Composable
fun SectionError(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = SK.colors.red,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
}
