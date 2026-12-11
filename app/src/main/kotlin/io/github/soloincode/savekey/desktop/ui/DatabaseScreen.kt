// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseRef
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.clear_search
import io.github.soloincode.savekey.desktop.resources.entries
import io.github.soloincode.savekey.desktop.resources.groups
import io.github.soloincode.savekey.desktop.resources.lock
import io.github.soloincode.savekey.desktop.resources.n_results
import io.github.soloincode.savekey.desktop.resources.no_matching_entries
import io.github.soloincode.savekey.desktop.resources.no_title
import io.github.soloincode.savekey.desktop.resources.one_result
import io.github.soloincode.savekey.desktop.resources.recycle_bin_is_empty
import io.github.soloincode.savekey.desktop.resources.search_all_entries
import io.github.soloincode.savekey.desktop.resources.this_group_is_empty
import io.github.soloincode.savekey.desktop.resources.unnamed
import org.jetbrains.compose.resources.stringResource
import java.util.UUID

/** The open database: groups, the entries of the chosen group (or of a search), and an entry. */
@Composable
fun DatabaseScreen(state: AppState, ref: DatabaseRef, db: Database) {
    var groupId by remember(db) { mutableStateOf(db.root.uuid) }
    var entryId by remember(db) { mutableStateOf<UUID?>(null) }
    var query by remember(db) { mutableStateOf("") }
    val group = db.group(groupId) ?: db.root
    val searching = query.isNotBlank()
    val entries = if (searching) db.search(query) else group.entries.sortedBy { it.title.lowercase() }
    val entry = entryId?.let { db.entry(it) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(db.meta.databaseName.ifBlank { ref.displayName }, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; entryId = null },
                placeholder = { Text(stringResource(Res.string.search_all_entries)) },
                singleLine = true,
                trailingIcon = if (searching) {
                    { TextButton(onClick = { query = "" }) { Text(stringResource(Res.string.clear_search)) } }
                } else null,
                modifier = Modifier.width(360.dp).testTag("search"),
            )
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = state::lock) { Text(stringResource(Res.string.lock)) }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Pane(stringResource(Res.string.groups), Modifier.width(240.dp)) {
                val rows = remember(db, state.database) { flatten(db.root, 0) }
                LazyColumn {
                    items(rows, key = { it.first.uuid }) { (g, depth) ->
                        ListRow(selected = !searching && g.uuid == group.uuid, onClick = { groupId = g.uuid; query = ""; entryId = null }) {
                            Text(groupName(g, db), modifier = Modifier.padding(start = (depth * 16).dp), maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            VerticalDivider(color = SK.colors.separator)
            val title = if (searching) {
                if (entries.size == 1) stringResource(Res.string.one_result) else stringResource(Res.string.n_results, entries.size)
            } else stringResource(Res.string.entries)
            Pane(title, Modifier.width(320.dp)) {
                if (entries.isEmpty()) {
                    val empty = when {
                        searching -> Res.string.no_matching_entries
                        db.isInRecycleBin(group) -> Res.string.recycle_bin_is_empty
                        else -> Res.string.this_group_is_empty
                    }
                    Text(stringResource(empty), color = SK.colors.secondaryText, modifier = Modifier.padding(16.dp))
                } else {
                    LazyColumn(Modifier.testTag("entries")) {
                        items(entries, key = { it.uuid }) { e ->
                            ListRow(selected = e.uuid == entryId, onClick = { entryId = e.uuid }) {
                                Column {
                                    Text(e.title.ifBlank { stringResource(Res.string.no_title) }, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (e.userName.isNotBlank()) {
                                        Text(e.userName, color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            VerticalDivider(color = SK.colors.separator)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (entry != null) EntryDetails(entry, state.clipboard)
            }
        }
        ClipboardBar(state.clipboard)
    }
}

/** The groups as a tree: each group with its depth, children under their parent. */
private fun flatten(group: KPGroup, depth: Int): List<Pair<KPGroup, Int>> =
    listOf(group to depth) + group.groups.flatMap { flatten(it, depth + 1) }

@Composable
private fun groupName(g: KPGroup, db: Database): String =
    g.name.ifBlank { if (g === db.root) db.meta.databaseName.ifBlank { stringResource(Res.string.unnamed) } else stringResource(Res.string.unnamed) }

@Composable
private fun Pane(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxHeight()) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        content()
    }
}

@Composable
private fun ListRow(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().background(if (selected) SK.colors.selected else SK.colors.background)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) { content() }
}
