// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseRef
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.databases
import io.github.soloincode.savekey.desktop.resources.databases_footer
import io.github.soloincode.savekey.desktop.resources.no_databases_text
import io.github.soloincode.savekey.desktop.resources.no_databases_yet
import io.github.soloincode.savekey.desktop.resources.not_a_keepass_file
import io.github.soloincode.savekey.desktop.resources.open_existing_database
import io.github.soloincode.savekey.desktop.resources.remove_from_list
import io.github.soloincode.savekey.desktop.resources.generator
import io.github.soloincode.savekey.desktop.resources.settings
import io.github.soloincode.savekey.desktop.resources.remove_from_list_question
import io.github.soloincode.savekey.desktop.resources.remove_from_list_text
import org.jetbrains.compose.resources.stringResource

/** The start screen: the databases opened before, and opening another one. */
@Composable
fun DatabasesScreen(state: AppState, choose: (String) -> java.io.File? = { chooseFile(it, "kdbx") }) {
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<DatabaseRef?>(null) }
    var generating by remember { mutableStateOf(false) }
    val notKeePass = stringResource(Res.string.not_a_keepass_file)
    val openTitle = stringResource(Res.string.open_existing_database)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.databases), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { generating = true }) { Text(stringResource(Res.string.generator)) }
                TextButton(onClick = { state.showingSettings = true }) { Text(stringResource(Res.string.settings)) }
            }
            Spacer(Modifier.height(20.dp))
            val list = state.store.databases
            if (list.isEmpty()) {
                Text(stringResource(Res.string.no_databases_yet), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(Res.string.no_databases_text), color = SK.colors.secondaryText)
            } else {
                LazyColumn(Modifier.clip(RoundedCornerShape(10.dp)).background(SK.colors.row).weight(1f, fill = false)) {
                    items(list, key = { it.path }) { ref ->
                        Row(
                            Modifier.fillMaxWidth().clickable { state.unlock(ref) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(ref.displayName, fontWeight = FontWeight.SemiBold)
                                Text(ref.path, color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { removing = ref }) { Text(stringResource(Res.string.remove_from_list)) }
                        }
                        if (ref != list.last()) HorizontalDivider(color = SK.colors.separator)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = {
                error = null
                val file = choose(openTitle) ?: return@Button
                val ref = state.store.add(file)
                if (ref == null) error = notKeePass else state.unlock(ref)
            }) { Text(openTitle) }
            error?.let { Text(it, color = SK.colors.red, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(Res.string.databases_footer), color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (generating) GeneratorDialog(state.settings.generator, state.clipboard, onDismiss = { generating = false })
    removing?.let { ref ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(Res.string.remove_from_list_question)) },
            text = { Text(stringResource(Res.string.remove_from_list_text, ref.displayName)) },
            confirmButton = {
                TextButton(onClick = { state.store.remove(ref); removing = null }) {
                    Text(stringResource(Res.string.remove_from_list), color = SK.colors.red)
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

