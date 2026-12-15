// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.SecurityDraft
import io.github.soloincode.savekey.core.updateGeneral
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseRef
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.remove
import io.github.soloincode.savekey.desktop.resources.browser_connections
import io.github.soloincode.savekey.desktop.resources.browser_connections_footer
import io.github.soloincode.savekey.desktop.browser.BrowserSession
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.change
import io.github.soloincode.savekey.desktop.resources.change_master_key
import io.github.soloincode.savekey.desktop.resources.change_master_key_ellipsis
import io.github.soloincode.savekey.desktop.resources.database_name
import io.github.soloincode.savekey.desktop.resources.database_settings
import io.github.soloincode.savekey.desktop.resources.default_username
import io.github.soloincode.savekey.desktop.resources.description
import io.github.soloincode.savekey.desktop.resources.empty_recycle_bin
import io.github.soloincode.savekey.desktop.resources.empty_recycle_bin_text
import io.github.soloincode.savekey.desktop.resources.empty_recycle_bin_title
import io.github.soloincode.savekey.desktop.resources.entries
import io.github.soloincode.savekey.desktop.resources.file
import io.github.soloincode.savekey.desktop.resources.format
import io.github.soloincode.savekey.desktop.resources.general
import io.github.soloincode.savekey.desktop.resources.groups
import io.github.soloincode.savekey.desktop.resources.history
import io.github.soloincode.savekey.desktop.resources.history_keep_versions
import io.github.soloincode.savekey.desktop.resources.history_max_size
import io.github.soloincode.savekey.desktop.resources.information
import io.github.soloincode.savekey.desktop.resources.master_key
import io.github.soloincode.savekey.desktop.resources.master_key_changed
import io.github.soloincode.savekey.desktop.resources.master_password_footer
import io.github.soloincode.savekey.desktop.resources.new_password
import io.github.soloincode.savekey.desktop.resources.opened_read_only
import io.github.soloincode.savekey.desktop.resources.password
import io.github.soloincode.savekey.desktop.resources.recycle_bin
import io.github.soloincode.savekey.desktop.resources.recycle_bin_footer
import io.github.soloincode.savekey.desktop.resources.remove_unused_icons
import io.github.soloincode.savekey.desktop.resources.save
import io.github.soloincode.savekey.desktop.resources.use_recycle_bin
import org.jetbrains.compose.resources.stringResource

private const val MIB = 1024 * 1024

/** Database settings, as on iPhone and Android: name, Recycle Bin, history, encryption, master key, information. */
@Composable
fun DatabaseSettingsScreen(state: AppState, ref: DatabaseRef, db: Database, onClose: () -> Unit) {
    var changingKey by remember { mutableStateOf(false) }
    if (changingKey) {
        ChangeMasterKey(state, onClose = { changingKey = false })
        return
    }
    val writable = state.isWritable
    val meta = db.meta
    var name by remember { mutableStateOf(meta.databaseName) }
    var description by remember { mutableStateOf(meta.databaseDescription) }
    var defaultUserName by remember { mutableStateOf(meta.defaultUserName) }
    var useBin by remember { mutableStateOf(meta.recycleBinEnabled) }
    var historyItems by remember { mutableIntStateOf(meta.historyMaxItems.coerceIn(0, 100)) }
    var historyMiB by remember { mutableIntStateOf((meta.historyMaxSize / MIB).coerceIn(1, 100)) }
    val original = remember { SecurityDraft.from(db.settings) }
    var security by remember { mutableStateOf(original) }
    var emptyingBin by remember { mutableStateOf(false) }

    fun save() {
        val general = db.updateGeneral(name.trim(), description, defaultUserName, useBin, historyItems, historyMiB * MIB)
        when {
            security != original -> state.updateSettings(security.makeSettings(db.settings))
            general -> state.commit()
        }
        onClose()
    }

    Page(stringResource(Res.string.database_settings), onCancel = onClose,
        action = if (writable) stringResource(Res.string.save) else null, onAction = ::save) {
        if (!writable) Footer(stringResource(Res.string.opened_read_only))
        Section(stringResource(Res.string.general)) {
            Column(Modifier.padding(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(Res.string.database_name)) }, singleLine = true,
                    enabled = writable, modifier = Modifier.fillMaxWidth().testTag("settings name"))
                OutlinedTextField(description, { description = it }, label = { Text(stringResource(Res.string.description)) },
                    minLines = 2, enabled = writable, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                OutlinedTextField(defaultUserName, { defaultUserName = it }, label = { Text(stringResource(Res.string.default_username)) },
                    singleLine = true, enabled = writable, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("default username"))
            }
        }
        Section(stringResource(Res.string.recycle_bin)) {
            Toggle(stringResource(Res.string.use_recycle_bin), useBin) { if (writable) useBin = it }
            if (db.recycleBin != null && writable) {
                Action(stringResource(Res.string.empty_recycle_bin), destructive = true) { emptyingBin = true }
            }
        }
        Footer(stringResource(Res.string.recycle_bin_footer))
        Section(stringResource(Res.string.history)) {
            Stepper(stringResource(Res.string.history_keep_versions, historyItems), historyItems > 0, historyItems < 100, writable,
                { historyItems-- }, { historyItems++ })
            Stepper(stringResource(Res.string.history_max_size, historyMiB), historyMiB > 1, historyMiB < 100, writable,
                { historyMiB-- }, { historyMiB++ })
        }
        SecuritySection(security, enabled = writable) { security = it }
        Section(stringResource(Res.string.master_key)) {
            Action(stringResource(Res.string.change_master_key_ellipsis), enabled = writable, tag = "change master key") { changingKey = true }
        }
        ImportExportSection(state, db, writable)
        // Browsers connected to this database (browser integration, or KeePassXC on another computer).
        val connections = remember(state.changes) { BrowserSession.connections(db) }
        if (connections.isNotEmpty()) {
            Section(stringResource(Res.string.browser_connections)) {
                connections.forEach { name ->
                    Line(modifier = Modifier.testTag("connection $name")) {
                        Text(name, modifier = Modifier.weight(1f))
                        if (writable) {
                            TextButton(onClick = { BrowserSession.removeConnection(db, name); state.commit() },
                                modifier = Modifier.testTag("remove connection $name")) {
                                Text(stringResource(Res.string.remove), color = SK.colors.red)
                            }
                        }
                    }
                }
            }
            Footer(stringResource(Res.string.browser_connections_footer))
        }
        Section(stringResource(Res.string.information)) {
            // Read again when the database changes (merges, removing icons).
            val info = remember(state.changes) {
                listOf(
                    Res.string.file to ref.file.name,
                    Res.string.format to db.settings.versionString,
                    Res.string.entries to db.allEntries.size.toString(),
                    Res.string.groups to (db.allGroups.size - 1).toString(),
                    Res.string.master_key_changed to formatDate(meta.masterKeyChanged),
                )
            }
            info.forEach { (label, value) ->
                Line {
                    Text(stringResource(label), modifier = Modifier.weight(1f))
                    Text(value, color = SK.colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                }
            }
            if (writable && meta.customIcons.isNotEmpty()) {
                Action(stringResource(Res.string.remove_unused_icons)) {
                    db.pruneUnusedCustomIcons()
                    state.commit()
                }
            }
        }
    }

    if (emptyingBin) {
        ConfirmDialog(
            stringResource(Res.string.empty_recycle_bin_title), stringResource(Res.string.empty_recycle_bin_text),
            stringResource(Res.string.empty_recycle_bin), destructive = true,
            onConfirm = { db.emptyRecycleBin(); state.commit() }, onDismiss = { emptyingBin = false },
        )
    }
}

/** "Change master key": a new password and/or key file, saved at once. */
@Composable
private fun ChangeMasterKey(state: AppState, onClose: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var keyFile by remember { mutableStateOf(KeyFileChoice()) }
    var error by remember { mutableStateOf<String?>(null) }
    val canChange = password == confirm && (password.isNotEmpty() || keyFile.data != null)

    fun change() {
        if (!canChange) return
        val key = try {
            CompositeKey.of(password.ifEmpty { null }, keyFile.data)
        } catch (e: Throwable) {
            error = describe(e)
            return
        }
        state.changeMasterKey(key, keyFile.file?.path)
        onClose()
    }

    Page(stringResource(Res.string.change_master_key), onCancel = onClose,
        action = if (canChange) stringResource(Res.string.change) else null, onAction = ::change) {
        NewPasswordSection(
            header = stringResource(Res.string.password),
            password = password, confirm = confirm, onPassword = { password = it }, onConfirm = { confirm = it },
            footer = stringResource(Res.string.master_password_footer),
            passwordLabel = stringResource(Res.string.new_password),
        )
        KeyFileSection(keyFile) { keyFile = it }
        error?.let { SectionError(it) }
    }
}

/** A page with a title, Cancel and one action (Save, Change), over the open database. */
@Composable
private fun Page(title: String, onCancel: () -> Unit, action: String?, onAction: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) }
            if (action != null) SKButton(onClick = onAction, modifier = Modifier.testTag("page action")) { Text(action) }
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                content()
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}
