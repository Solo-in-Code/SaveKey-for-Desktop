// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import org.jetbrains.compose.resources.StringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.PasswordExport
import io.github.soloincode.savekey.desktop.data.PasswordImport
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.export_as_bitwarden
import io.github.soloincode.savekey.desktop.resources.export_as_csv
import io.github.soloincode.savekey.desktop.resources.export_bitwarden_footer
import io.github.soloincode.savekey.desktop.resources.export_csv_footer
import io.github.soloincode.savekey.desktop.resources.export_ellipsis
import io.github.soloincode.savekey.desktop.resources.export_failed
import io.github.soloincode.savekey.desktop.resources.export_warning
import io.github.soloincode.savekey.desktop.resources.exported
import io.github.soloincode.savekey.desktop.resources.import_action
import io.github.soloincode.savekey.desktop.resources.import_and_export
import io.github.soloincode.savekey.desktop.resources.import_delete_file
import io.github.soloincode.savekey.desktop.resources.import_done
import io.github.soloincode.savekey.desktop.resources.import_passkeys
import io.github.soloincode.savekey.desktop.resources.import_empty
import io.github.soloincode.savekey.desktop.resources.import_encrypted
import io.github.soloincode.savekey.desktop.resources.import_footer
import io.github.soloincode.savekey.desktop.resources.import_found
import io.github.soloincode.savekey.desktop.resources.import_from_other
import io.github.soloincode.savekey.desktop.resources.import_unknown
import io.github.soloincode.savekey.desktop.resources.imported_from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.LocalDate

/**
 * Database settings › Import and export: reads another password manager's export into a new group,
 * and writes the database for others (after a warning: those files are unencrypted).
 * [chooseImport] and [chooseExport] are the file dialogs (tests answer them through [ImportExportFiles]).
 */
@Composable
fun ImportExportSection(
    state: AppState,
    db: Database,
    writable: Boolean,
    chooseImport: (String) -> File? = ImportExportFiles.chooseImport,
    chooseExport: (String, String) -> File? = ImportExportFiles.chooseExport,
) {
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<PasswordImport.Result?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val importTitle = stringResource(Res.string.import_from_other)
    val exportTitle = stringResource(Res.string.export_ellipsis).removeSuffix("…")
    var groupName by remember { mutableStateOf("") }

    Section(stringResource(Res.string.import_and_export)) {
        Action(importTitle, enabled = writable, tag = "import") {
            val file = chooseImport(importTitle) ?: return@Action
            scope.launch {
                val read = withContext(Dispatchers.IO) {
                    runCatching { PasswordImport.read(file.readBytes()) }
                }
                read.onSuccess {
                    groupName = getString(Res.string.imported_from, it.source.displayName) + " (" + LocalDate.now() + ")"
                    preview = it
                }.onFailure {
                    message = getString(importProblem((it as? PasswordImport.ImportException)?.reason))
                }
            }
        }
        Action(stringResource(Res.string.export_ellipsis), tag = "export") { exporting = true }
    }
    Footer(stringResource(Res.string.import_footer))

    preview?.let { result ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(importTitle.removeSuffix("…")) },
            text = {
                Column(Modifier.widthIn(max = 460.dp)) {
                    Text(stringResource(Res.string.import_found, result.items.size, result.source.displayName, groupName))
                    if (result.passkeyCount > 0) {
                        Text(stringResource(Res.string.import_passkeys, result.passkeyCount, result.source.displayName),
                            modifier = Modifier.padding(top = 12.dp).testTag("import passkeys"))
                    }
                    Text(stringResource(Res.string.import_delete_file), color = SK.colors.secondaryText,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    PasswordImport.addTo(db, result, groupName)
                    state.commit()
                    preview = null
                    scope.launch { message = getString(Res.string.import_done, result.items.size, groupName) }
                }, modifier = Modifier.testTag("confirm import")) { Text(stringResource(Res.string.import_action)) }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }

    if (exporting) {
        AlertDialog(
            onDismissRequest = { exporting = false },
            title = { Text(exportTitle) },
            text = {
                Column(Modifier.widthIn(max = 460.dp)) {
                    Text(stringResource(Res.string.export_warning), color = SK.colors.red)
                    Section(null) {
                        Action(stringResource(Res.string.export_as_bitwarden), tag = "export bitwarden") {
                            exporting = false
                            val file = chooseExport(exportTitle, "SaveKey export.json") ?: return@Action
                            scope.launch { message = write(file, PasswordExport.bitwardenJson(db)) }
                        }
                    }
                    Footer(stringResource(Res.string.export_bitwarden_footer))
                    Section(null) {
                        Action(stringResource(Res.string.export_as_csv), tag = "export csv") {
                            exporting = false
                            val file = chooseExport(exportTitle, "SaveKey export.csv") ?: return@Action
                            scope.launch { message = write(file, PasswordExport.csv(db)) }
                        }
                    }
                    Footer(stringResource(Res.string.export_csv_footer))
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { exporting = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }

    message?.let { MessageDialog(stringResource(Res.string.import_and_export), it, onDismiss = { message = null }) }
}

/** The file dialogs for import and export; tests replace them. */
/** What to tell the person when an export can't be read. */
fun importProblem(reason: PasswordImport.Reason?): StringResource = when (reason) {
    PasswordImport.Reason.ENCRYPTED -> Res.string.import_encrypted
    PasswordImport.Reason.EMPTY -> Res.string.import_empty
    else -> Res.string.import_unknown
}

object ImportExportFiles {
    var chooseImport: (String) -> File? = { chooseFile(it) }
    var chooseExport: (String, String) -> File? = { title, name -> chooseSaveFile(title, name) }
}

/** Writes the export readable only by its owner (rw-------), as SaveKey's own files. */
private suspend fun write(file: File, export: PasswordExport.Export): String {
    val written = withContext(Dispatchers.IO) {
        runCatching {
            val path = file.toPath()
            Files.deleteIfExists(path)
            // Not on Windows (no POSIX permissions): there the file gets the folder's.
            runCatching { Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))) }
            Files.writeString(path, export.text)
        }.isSuccess
    }
    return if (written) getString(Res.string.exported, export.count, file.name) else getString(Res.string.export_failed)
}
