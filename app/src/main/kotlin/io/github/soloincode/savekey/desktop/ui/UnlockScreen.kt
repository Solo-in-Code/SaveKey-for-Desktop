// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseRef
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.data.UnlockError
import io.github.soloincode.savekey.desktop.data.UnlockFailure
import io.github.soloincode.savekey.desktop.data.Unlocker
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.quick_unlock_reason
import io.github.soloincode.savekey.desktop.resources.back
import io.github.soloincode.savekey.desktop.resources.choose
import io.github.soloincode.savekey.desktop.resources.file_unreachable
import io.github.soloincode.savekey.desktop.resources.hide_password
import io.github.soloincode.savekey.desktop.resources.key_file
import io.github.soloincode.savekey.desktop.resources.master_key
import io.github.soloincode.savekey.desktop.resources.no_key_file
import io.github.soloincode.savekey.desktop.resources.not_a_keepass_file
import io.github.soloincode.savekey.desktop.resources.password
import io.github.soloincode.savekey.desktop.resources.remove_key_file
import io.github.soloincode.savekey.desktop.resources.show_password
import io.github.soloincode.savekey.desktop.resources.unlock
import io.github.soloincode.savekey.desktop.resources.unlocking
import io.github.soloincode.savekey.desktop.resources.wrong_password_or_key_file
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.soloincode.savekey.desktop.resources.authentication_cancelled
import io.github.soloincode.savekey.desktop.resources.quick_unlock_not_confirmed
import io.github.soloincode.savekey.desktop.resources.quick_unlock_master_key_changed
import io.github.soloincode.savekey.desktop.resources.quick_unlock_missing
import io.github.soloincode.savekey.desktop.resources.quick_unlock_setup
import io.github.soloincode.savekey.desktop.resources.quick_unlock_footer
import io.github.soloincode.savekey.desktop.resources.quick_unlock_footer_mac
import io.github.soloincode.savekey.desktop.resources.quick_unlock_footer_windows
import io.github.soloincode.savekey.desktop.data.MacQuickUnlock
import io.github.soloincode.savekey.desktop.data.WindowsQuickUnlock
import io.github.soloincode.savekey.desktop.resources.quick_unlock
import org.jetbrains.compose.resources.StringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.produceState
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import io.github.soloincode.savekey.desktop.resources.open_read_only
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.io.File

/** Unlocks a database with its password and/or key file (the key file is remembered unless Settings say not to). */
@Composable
fun UnlockScreen(state: AppState, ref: DatabaseRef, choose: (String) -> File? = { chooseFile(it) }) {
    var password by remember(ref.path) { mutableStateOf("") }
    var visible by remember(ref.path) { mutableStateOf(false) }
    var keyFile by remember(ref.path) { mutableStateOf(ref.keyFilePath?.takeIf { state.settings.rememberKeyFiles }?.let(::File)) }
    var readOnly by remember(ref.path) { mutableStateOf(ref.opensReadOnly) }
    // Quick unlock, as Face ID on iPhone: on when the keyring keeps this database's key.
    var current by remember(ref.path) { mutableStateOf(ref) }
    var useQuickUnlock by remember(ref.path) { mutableStateOf(ref.quickUnlock) }
    val availability by produceState<QuickUnlock.Availability?>(null, ref.path) {
        value = withContext(Dispatchers.IO) { state.quickUnlock.availability() }
    }
    var quickError by remember(ref.path) { mutableStateOf<StringResource?>(null) }
    var busy by remember(ref.path) { mutableStateOf(false) }
    var error by remember(ref.path) { mutableStateOf<UnlockError?>(null) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val keyFileTitle = stringResource(Res.string.key_file)

    fun unlock() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.Default) { Unlocker.open(ref.file, password, keyFile) }
            busy = false
            result.onSuccess {
                password = ""
                // Keep the key for quick unlock (or forget it), as the iPhone app does after an unlock.
                // Nothing changes while quick unlock isn't known to be ready.
                val stored = when {
                    availability != QuickUnlock.Availability.Ready -> current.quickUnlock
                    useQuickUnlock -> {
                        val raw = it.key.rawKey.copyOf()
                        withContext(Dispatchers.IO) { state.quickUnlock.store(ref.path, raw).also { raw.fill(0) } }
                    }
                    else -> {
                        if (current.quickUnlock) withContext(Dispatchers.IO) { state.quickUnlock.delete(ref.path) }
                        false
                    }
                }
                state.unlocked(current, keyFile?.path, it, readOnly = readOnly, quickUnlock = stored)
            }.onFailure { error = (it as? UnlockFailure)?.error ?: UnlockError.Other(it.message ?: "") }
        }
    }

    fun quickUnlock() {
        if (busy) return
        busy = true
        error = null
        quickError = null
        scope.launch {
            val reason = getString(Res.string.quick_unlock_reason)
            val answer = withContext(Dispatchers.IO) { state.quickUnlock.authenticate(reason) }
            if (answer != QuickUnlock.Result.OK) {
                busy = false
                quickError = if (answer == QuickUnlock.Result.CANCELLED) Res.string.authentication_cancelled else Res.string.quick_unlock_not_confirmed
                return@launch
            }
            val raw = withContext(Dispatchers.IO) { state.quickUnlock.load(ref.path) }
            if (raw == null) {
                busy = false
                current = state.store.quickUnlockOff(current)
                useQuickUnlock = false
                quickError = Res.string.quick_unlock_missing
                return@launch
            }
            val key = CompositeKey.fromRawKey(raw)
            raw.fill(0)
            val result = withContext(Dispatchers.Default) { Unlocker.open(ref.file, key) }
            busy = false
            result.onSuccess {
                state.unlocked(current, current.keyFilePath, it, readOnly = readOnly, quickUnlock = true)
            }.onFailure {
                val why = (it as? UnlockFailure)?.error ?: UnlockError.Other(it.message ?: "")
                if (why == UnlockError.Wrong) {
                    // The master key changed elsewhere: the kept key no longer opens it.
                    withContext(Dispatchers.IO) { state.quickUnlock.delete(ref.path) }
                    current = state.store.quickUnlockOff(current)
                    useQuickUnlock = false
                    quickError = Res.string.quick_unlock_master_key_changed
                } else {
                    error = why
                }
            }
        }
    }

    LaunchedEffect(ref.path) { focus.requestFocus() }
    // Asks at once when quick unlock is on, unless "Ask for quick unlock automatically" is off.
    var asked by remember(ref.path) { mutableStateOf(false) }
    LaunchedEffect(ref.path, availability) {
        if (!asked && availability == QuickUnlock.Availability.Ready && current.quickUnlock && state.settings.autoPromptQuickUnlock) {
            asked = true
            quickUnlock()
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(32.dp)) {
            TextButton(onClick = { state.screen = Screen.Databases }) { Text(stringResource(Res.string.back)) }
            Spacer(Modifier.height(8.dp))
            Text(ref.displayName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(ref.path, color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(24.dp))
            Text(stringResource(Res.string.master_key), style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(Res.string.password)) },
                singleLine = true,
                enabled = !busy,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { unlock() }),
                trailingIcon = {
                    TextButton(onClick = { visible = !visible }) {
                        Text(stringResource(if (visible) Res.string.hide_password else Res.string.show_password))
                    }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("password").onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                        unlock(); true
                    } else false
                },
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(keyFileTitle)
                    Text(keyFile?.name ?: stringResource(Res.string.no_key_file), color = SK.colors.secondaryText,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (keyFile != null) {
                    TextButton(onClick = { keyFile = null }, enabled = !busy) { Text(stringResource(Res.string.remove_key_file)) }
                }
                TextButton(onClick = { choose(keyFileTitle)?.let { keyFile = it } }, enabled = !busy) {
                    Text(stringResource(Res.string.choose))
                }
            }
            // Remembered per database, as on iPhone and Android.
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(enabled = !busy) { readOnly = !readOnly }.testTag("open read-only")) {
                Text(stringResource(Res.string.open_read_only), modifier = Modifier.weight(1f))
                Switch(readOnly, onCheckedChange = { readOnly = it }, enabled = !busy, colors = switchColors())
            }
            when (val a = availability) {
                QuickUnlock.Availability.Ready, is QuickUnlock.Availability.NeedsSetup -> {
                    val ready = a == QuickUnlock.Availability.Ready
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(enabled = !busy && ready) { useQuickUnlock = !useQuickUnlock }.testTag("quick unlock switch")) {
                        Text(stringResource(Res.string.quick_unlock), modifier = Modifier.weight(1f))
                        Switch(useQuickUnlock && ready, onCheckedChange = { useQuickUnlock = it }, enabled = !busy && ready, colors = switchColors())
                    }
                    if (a is QuickUnlock.Availability.NeedsSetup) {
                        Text(stringResource(Res.string.quick_unlock_setup), color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
                        SelectionContainer {
                            Text(a.command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp).testTag("quick unlock command"))
                        }
                    } else {
                        Text(stringResource(when (state.quickUnlock) {
                            is WindowsQuickUnlock -> Res.string.quick_unlock_footer_windows
                            is MacQuickUnlock -> Res.string.quick_unlock_footer_mac
                            else -> Res.string.quick_unlock_footer
                        }), color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
                    }
                }
                else -> {}
            }
            Spacer(Modifier.height(20.dp))
            if (availability == QuickUnlock.Availability.Ready && current.quickUnlock) {
                SKButton(onClick = ::quickUnlock, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("quick unlock")) {
                    Text(stringResource(Res.string.quick_unlock))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = ::unlock, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (busy) Res.string.unlocking else Res.string.unlock))
                }
            } else {
                SKButton(onClick = ::unlock, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (busy) Res.string.unlocking else Res.string.unlock))
                }
            }
            quickError?.let {
                Spacer(Modifier.height(10.dp))
                Text(stringResource(it), color = SK.colors.red, modifier = Modifier.testTag("quick unlock error"))
            }
            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(
                    when (it) {
                        UnlockError.Wrong -> stringResource(Res.string.wrong_password_or_key_file)
                        UnlockError.Unreachable -> stringResource(Res.string.file_unreachable)
                        UnlockError.NotKeePass -> stringResource(Res.string.not_a_keepass_file)
                        is UnlockError.Other -> it.message
                    },
                    color = SK.colors.red,
                )
            }
        }
    }
}
