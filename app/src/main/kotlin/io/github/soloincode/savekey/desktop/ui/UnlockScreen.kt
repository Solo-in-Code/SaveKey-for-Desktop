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
import androidx.compose.material3.Button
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
import io.github.soloincode.savekey.desktop.resources.open_read_only
import org.jetbrains.compose.resources.stringResource
import java.io.File

/** Unlocks a database with its password and/or key file (the key file is remembered unless Settings say not to). */
@Composable
fun UnlockScreen(state: AppState, ref: DatabaseRef, choose: (String) -> File? = { chooseFile(it) }) {
    var password by remember(ref.path) { mutableStateOf("") }
    var visible by remember(ref.path) { mutableStateOf(false) }
    var keyFile by remember(ref.path) { mutableStateOf(ref.keyFilePath?.takeIf { state.settings.rememberKeyFiles }?.let(::File)) }
    var readOnly by remember(ref.path) { mutableStateOf(ref.opensReadOnly) }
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
                state.unlocked(ref, keyFile?.path, it, readOnly = readOnly)
            }.onFailure { error = (it as? UnlockFailure)?.error ?: UnlockError.Other(it.message ?: "") }
        }
    }

    LaunchedEffect(ref.path) { focus.requestFocus() }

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
                Switch(readOnly, onCheckedChange = { readOnly = it }, enabled = !busy)
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = ::unlock, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (busy) Res.string.unlocking else Res.string.unlock))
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
