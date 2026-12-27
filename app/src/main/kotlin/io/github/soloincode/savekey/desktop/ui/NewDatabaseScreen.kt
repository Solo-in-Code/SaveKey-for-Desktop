// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import io.github.soloincode.savekey.desktop.data.PasswordImport
import io.github.soloincode.savekey.desktop.resources.import_action
import io.github.soloincode.savekey.desktop.resources.import_into_new
import io.github.soloincode.savekey.desktop.resources.import_passkeys
import io.github.soloincode.savekey.desktop.resources.import_delete_file
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.PasswordGenerator
import io.github.soloincode.savekey.core.PasswordOptions
import io.github.soloincode.savekey.core.SecurityDraft
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseFile
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.data.Unlocked
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.create
import io.github.soloincode.savekey.desktop.resources.customize_encryption
import io.github.soloincode.savekey.desktop.resources.database_name
import io.github.soloincode.savekey.desktop.resources.default_encryption
import io.github.soloincode.savekey.desktop.resources.group_banking
import io.github.soloincode.savekey.desktop.resources.group_email
import io.github.soloincode.savekey.desktop.resources.group_general
import io.github.soloincode.savekey.desktop.resources.group_internet
import io.github.soloincode.savekey.desktop.resources.master_password
import io.github.soloincode.savekey.desktop.resources.master_password_footer
import io.github.soloincode.savekey.desktop.resources.name
import io.github.soloincode.savekey.desktop.resources.new_database
import io.github.soloincode.savekey.desktop.resources.notes
import io.github.soloincode.savekey.desktop.resources.passwords
import io.github.soloincode.savekey.desktop.resources.sample_entry
import io.github.soloincode.savekey.desktop.resources.sample_entry_notes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.io.File

/**
 * A new database, as on iPhone and Android: a name, the master password and/or a key file, and
 * optionally the encryption. It gets the starter folders and a sample entry in SaveKey's language.
 * [chooseTarget] asks where to save it (a .kdbx file); then it is written there and opened.
 */
@Composable
fun NewDatabaseScreen(
    state: AppState,
    /** Another password manager's export to put in it, instead of the starter folders and sample entry. */
    imported: PasswordImport.Result? = null,
    chooseTarget: (title: String, name: String) -> File? = ::chooseSaveFile,
) {
    val scope = rememberCoroutineScope()
    val defaultName = stringResource(Res.string.passwords)
    var name by remember { mutableStateOf(defaultName) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var keyFile by remember { mutableStateOf(KeyFileChoice()) }
    var security by remember { mutableStateOf(SecurityDraft()) }
    var customize by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val canCreate = name.isNotBlank() && password == confirm && (password.isNotEmpty() || keyFile.data != null) && !working

    // Starter folders and the sample entry in SaveKey's language, as on iPhone.
    val groups = listOf(
        stringResource(Res.string.group_general) to 48,
        stringResource(Res.string.group_email) to 19,
        stringResource(Res.string.group_internet) to 1,
        stringResource(Res.string.group_banking) to 37,
        stringResource(Res.string.notes) to 7,
    )
    val sampleTitle = stringResource(Res.string.sample_entry)
    val sampleNotes = stringResource(Res.string.sample_entry_notes)
    val title = stringResource(Res.string.new_database)

    fun create() {
        if (!canCreate) return
        val dbName = name.trim()
        val chosen = chooseTarget(title, dbName.replace('/', '-').replace('\\', '-') + ".kdbx") ?: return
        val file = if (chosen.name.lowercase().endsWith(".kdbx")) chosen else File(chosen.parentFile, chosen.name + ".kdbx")
        error = null
        working = true
        val settings = security.makeSettings(null)
        val pw = password
        val kf = keyFile
        scope.launch {
            try {
                val unlocked = withContext(Dispatchers.Default) {
                    val key = CompositeKey.of(pw.ifEmpty { null }, kf.data)
                    val db = if (imported != null) {
                        // The export's own folders become the groups, at the top.
                        Database.create(dbName, settings, emptyList()).also { PasswordImport.addInto(it, imported, it.root) }
                    } else {
                        Database.create(dbName, settings, groups).also { db ->
                            val internet = db.root.groups.firstOrNull { it.iconID == 1 } ?: db.root
                            db.createEntry(internet).also { e ->
                                e.title = sampleTitle
                                e.userName = "user@example.com"
                                e.password = PasswordGenerator.generate(PasswordOptions())
                                e.url = "https://keepass.info"
                                e.notes = sampleNotes
                            }
                        }
                    }
                    val data = Kdbx.save(db, key)
                    withContext(Dispatchers.IO) { DatabaseFile.replace(file, data) }
                    Unlocked(db, key, DatabaseFile.sha256(data))
                }
                // The list of databases changes only on the window's thread.
                val ref = state.store.add(file) ?: error("not a KeePass file")
                working = false
                state.unlocked(ref, kf.file?.path, unlocked)
            } catch (e: Throwable) {
                working = false
                error = describe(e)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { state.screen = Screen.Databases }, enabled = !working) { Text(stringResource(Res.string.cancel)) }
            if (working) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(horizontal = 18.dp).size(22.dp))
            } else {
                SKButton(onClick = ::create, enabled = canCreate, modifier = Modifier.testTag("create")) { Text(stringResource(Res.string.create)) }
            }
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                if (imported != null) {
                    Section(stringResource(Res.string.import_action)) {
                        Text(stringResource(Res.string.import_into_new, imported.items.size, imported.source.displayName),
                            modifier = Modifier.padding(12.dp).testTag("import summary"))
                        if (imported.passkeyCount > 0) {
                            Text(stringResource(Res.string.import_passkeys, imported.passkeyCount, imported.source.displayName),
                                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp).testTag("import passkeys"))
                        }
                    }
                    Footer(stringResource(Res.string.import_delete_file))
                }
                Section(stringResource(Res.string.name)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(Res.string.database_name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("database name"))
                }
                NewPasswordSection(
                    header = stringResource(Res.string.master_password),
                    password = password, confirm = confirm, onPassword = { password = it }, onConfirm = { confirm = it },
                    footer = stringResource(Res.string.master_password_footer),
                    passwordLabel = stringResource(Res.string.master_password),
                )
                KeyFileSection(keyFile) { keyFile = it }
                Spacer(Modifier.height(16.dp))
                Section(null) {
                    Toggle(stringResource(Res.string.customize_encryption), customize) { customize = it }
                }
                if (customize) SecuritySection(security) { security = it } else Footer(stringResource(Res.string.default_encryption))
                error?.let { SectionError(it) }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}
