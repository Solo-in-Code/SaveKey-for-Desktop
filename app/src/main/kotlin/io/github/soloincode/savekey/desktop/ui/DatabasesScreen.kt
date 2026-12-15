// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import io.github.soloincode.savekey.desktop.data.PasswordImport
import io.github.soloincode.savekey.desktop.resources.import_from_other
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.desktop.resources.logo
import io.github.soloincode.savekey.desktop.resources.ms_database
import io.github.soloincode.savekey.desktop.resources.ms_description_outline
import org.jetbrains.compose.resources.painterResource
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.resources.new_database
import org.jetbrains.compose.resources.stringResource

/** The start screen: the databases opened before, and opening another one. */
@Composable
fun DatabasesScreen(
    state: AppState,
    choose: (String) -> java.io.File? = { chooseFile(it, "kdbx") },
    chooseImport: (String) -> java.io.File? = ImportExportFiles.chooseImport,
) {
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val importTitle = stringResource(Res.string.import_from_other)
    var removing by remember { mutableStateOf<DatabaseRef?>(null) }
    var generating by remember { mutableStateOf(false) }
    val notKeePass = stringResource(Res.string.not_a_keepass_file)
    val openTitle = stringResource(Res.string.open_existing_database)

    val c = SK.colors
    val open = {
        error = null
        choose(openTitle)?.let { file ->
            val ref = state.store.add(file)
            if (ref == null) error = notKeePass else state.unlock(ref)
        }
        Unit
    }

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
                // As on iPhone and Android: the logo, a title, and the one thing to do.
                Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(Res.drawable.logo), contentDescription = null, modifier = Modifier.size(130.dp))
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(Res.string.no_databases_yet), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(Res.string.no_databases_text), fontSize = 17.sp, color = c.secondaryText, textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(Modifier.clip(RoundedCornerShape(10.dp)).background(c.row).weight(1f, fill = false)) {
                    items(list, key = { it.path }) { ref ->
                        Row(
                            Modifier.fillMaxWidth().clickable { state.unlock(ref) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // The database tile, orange on slate (slate on orange when dark), as on mobile.
                            Box(Modifier.size(44.dp).background(c.iconTile, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                                Icon(painterResource(Res.drawable.ms_database), contentDescription = null, tint = c.iconSymbol,
                                    modifier = Modifier.size(26.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(ref.displayName, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.text,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(ref.path, fontSize = 12.sp, color = c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = { removing = ref }) { Text(stringResource(Res.string.remove_from_list), color = c.red) }
                        }
                        if (ref != list.last()) HorizontalDivider(color = c.separator, modifier = Modifier.padding(start = 72.dp))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = open,
                shape = RoundedCornerShape(12.dp),
                // The logo's orange, pastel, as SaveKey's other filled buttons.
                colors = ButtonDefaults.buttonColors(containerColor = c.buttonFill, contentColor = c.onButtonFill),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Icon(painterResource(Res.drawable.ms_description_outline), contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(openTitle, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { state.screen = Screen.NewDatabase() }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text(stringResource(Res.string.new_database), fontSize = 17.sp, color = c.accent)
            }
            // A new database holding another password manager's export, in one go.
            TextButton(onClick = {
                error = null
                val file = chooseImport(importTitle) ?: return@TextButton
                scope.launch {
                    val read = withContext(Dispatchers.IO) { runCatching { PasswordImport.read(file.readText(Charsets.UTF_8)) } }
                    read.onSuccess { state.screen = Screen.NewDatabase(imported = it) }
                        .onFailure { error = getString(importProblem((it as? PasswordImport.ImportException)?.reason)) }
                }
            }, modifier = Modifier.fillMaxWidth().height(50.dp).testTag("import into new database")) {
                Text(importTitle, fontSize = 17.sp, color = c.accent)
            }
            error?.let { Text(it, color = c.red, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(Res.string.databases_footer), fontSize = 15.sp, color = c.secondaryText,
                modifier = Modifier.padding(horizontal = 18.dp))
        }
    }

    if (generating) GeneratorDialog(state.settings.generator, state.clipboard, onDismiss = { generating = false })
    removing?.let { ref ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(Res.string.remove_from_list_question)) },
            text = { Text(stringResource(Res.string.remove_from_list_text, ref.displayName)) },
            confirmButton = {
                TextButton(onClick = { state.forget(ref); removing = null }) {
                    Text(stringResource(Res.string.remove_from_list), color = SK.colors.red)
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

