// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.Cipher
import io.github.soloincode.savekey.core.KdfChoice
import io.github.soloincode.savekey.core.KeyFile
import io.github.soloincode.savekey.core.PasswordStrength
import io.github.soloincode.savekey.core.SecurityDraft
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.calibrate
import io.github.soloincode.savekey.desktop.resources.compression
import io.github.soloincode.savekey.desktop.resources.confirm_password
import io.github.soloincode.savekey.desktop.resources.encryption
import io.github.soloincode.savekey.desktop.resources.generate_key_file
import io.github.soloincode.savekey.desktop.resources.hide
import io.github.soloincode.savekey.desktop.resources.kdf_iterations
import io.github.soloincode.savekey.desktop.resources.kdf_memory
import io.github.soloincode.savekey.desktop.resources.kdf_parallelism
import io.github.soloincode.savekey.desktop.resources.kdf_rounds
import io.github.soloincode.savekey.desktop.resources.key_derivation
import io.github.soloincode.savekey.desktop.resources.key_file_footer
import io.github.soloincode.savekey.desktop.resources.key_file_optional
import io.github.soloincode.savekey.desktop.resources.no_key_file
import io.github.soloincode.savekey.desktop.resources.passwords_dont_match
import io.github.soloincode.savekey.desktop.resources.remove_key_file
import io.github.soloincode.savekey.desktop.resources.security
import io.github.soloincode.savekey.desktop.resources.security_footer
import io.github.soloincode.savekey.desktop.resources.show
import io.github.soloincode.savekey.desktop.resources.use_existing_key_file
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.text.NumberFormat

/** A key file for a new master key: an existing file, or a new one saved where the user chose. */
class KeyFileChoice(val data: ByteArray? = null, val file: File? = null)

/** New password, confirmation and strength; [footer] is shown unless the two differ. */
@Composable
fun NewPasswordSection(header: String, password: String, confirm: String, onPassword: (String) -> Unit, onConfirm: (String) -> Unit,
                       footer: String?, passwordLabel: String) {
    var show by remember { mutableStateOf(false) }
    val transformation = if (show) VisualTransformation.None else PasswordVisualTransformation()
    val style = TextStyle(fontFamily = if (show) FontFamily.Monospace else FontFamily.Default)
    Section(header) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            OutlinedTextField(password, onPassword, label = { Text(passwordLabel) }, singleLine = true, visualTransformation = transformation,
                textStyle = style, trailingIcon = {
                    TextButton(onClick = { show = !show }) { Text(stringResource(if (show) Res.string.hide else Res.string.show)) }
                }, modifier = Modifier.fillMaxWidth().testTag("new password"))
            if (password.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                StrengthBar(PasswordStrength.estimateBits(password))
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(confirm, onConfirm, label = { Text(stringResource(Res.string.confirm_password)) }, singleLine = true,
                visualTransformation = transformation, textStyle = style, modifier = Modifier.fillMaxWidth().testTag("confirm password"))
        }
    }
    when {
        confirm.isNotEmpty() && confirm != password -> SectionError(stringResource(Res.string.passwords_dont_match))
        footer != null -> Footer(footer)
    }
}

/** "Key file (optional)", as on iPhone: an existing file, or a new one generated and saved. */
@Composable
fun KeyFileSection(choice: KeyFileChoice, onChange: (KeyFileChoice) -> Unit) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val chooseTitle = stringResource(Res.string.use_existing_key_file)
    val generateTitle = stringResource(Res.string.generate_key_file)
    Section(stringResource(Res.string.key_file_optional)) {
        Line {
            Text(choice.file?.name ?: stringResource(Res.string.no_key_file), maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (choice.file == null) SK.colors.secondaryText else SK.colors.text, modifier = Modifier.weight(1f))
            if (choice.data != null) {
                TextButton(onClick = { onChange(KeyFileChoice()) }) { Text(stringResource(Res.string.remove_key_file)) }
            }
        }
        Action(chooseTitle) {
            val file = chooseFile(chooseTitle) ?: return@Action
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { file.readBytes().also { KeyFile.key(it) } } // checks it can be used
                }
                result.onSuccess { error = null; onChange(KeyFileChoice(it, file)) }.onFailure { error = describe(it) }
            }
        }
        Action(generateTitle) {
            val target = chooseSaveFile(generateTitle, "SaveKey.keyx") ?: return@Action
            val data = KeyFile.generate()
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { target.writeBytes(data) } }
                result.onSuccess { error = null; onChange(KeyFileChoice(data, target)) }.onFailure { error = describe(it) }
            }
        }
    }
    val e = error
    if (e != null) SectionError(e) else Footer(stringResource(Res.string.key_file_footer))
}

/** Encryption: cipher, key derivation and its cost, "Calibrate for 1 second", compression (the iPhone's SecuritySettingsSection). */
@Composable
fun SecuritySection(draft: SecurityDraft, enabled: Boolean = true, onChange: (SecurityDraft) -> Unit) {
    val scope = rememberCoroutineScope()
    var calibrating by remember { mutableStateOf(false) }
    Section(stringResource(Res.string.security)) {
        Picker(stringResource(Res.string.encryption), "cipher", Cipher.entries.map { it to it.displayName }, draft.cipher) {
            if (enabled) onChange(draft.copy(cipher = it))
        }
        Picker(stringResource(Res.string.key_derivation), "kdf", KdfChoice.entries.map { it to it.displayName }, draft.kdf) {
            if (enabled) onChange(draft.copy(kdf = it))
        }
        if (draft.kdf != KdfChoice.AES) {
            Stepper(stringResource(Res.string.kdf_iterations, draft.iterations), draft.iterations > 1, draft.iterations < 100, enabled,
                { onChange(draft.copy(iterations = draft.iterations - 1)) }, { onChange(draft.copy(iterations = draft.iterations + 1)) })
            // As on iPhone: steps of 1 MiB up to 16 MiB, then 16 MiB.
            Stepper(stringResource(Res.string.kdf_memory, draft.memoryMiB), draft.memoryMiB > 1, draft.memoryMiB < 512, enabled,
                { onChange(draft.copy(memoryMiB = (draft.memoryMiB - if (draft.memoryMiB <= 16) 1 else 16).coerceAtLeast(1))) },
                { onChange(draft.copy(memoryMiB = (draft.memoryMiB + if (draft.memoryMiB < 16) 1 else 16).coerceAtMost(512))) })
            Stepper(stringResource(Res.string.kdf_parallelism, draft.parallelism), draft.parallelism > 1, draft.parallelism < 8, enabled,
                { onChange(draft.copy(parallelism = draft.parallelism - 1)) }, { onChange(draft.copy(parallelism = draft.parallelism + 1)) })
        } else {
            val rounds = remember(draft.aesRounds) { NumberFormat.getIntegerInstance().format(draft.aesRounds) }
            Stepper(stringResource(Res.string.kdf_rounds, rounds), draft.aesRounds > 1_000, draft.aesRounds < 100_000_000, enabled,
                { onChange(draft.copy(aesRounds = (draft.aesRounds - 500_000).coerceAtLeast(1_000))) },
                { onChange(draft.copy(aesRounds = (draft.aesRounds + 500_000).coerceAtMost(100_000_000))) })
        }
        Line(onClick = if (enabled && !calibrating) ({
            calibrating = true
            scope.launch {
                val result = withContext(Dispatchers.Default) { runCatching { draft.calibrated() }.getOrNull() }
                calibrating = false
                if (result != null) onChange(result)
            }
        }) else null) {
            Text(stringResource(Res.string.calibrate), color = if (enabled && !calibrating) SK.colors.accent else SK.colors.tertiaryText,
                modifier = Modifier.weight(1f))
            if (calibrating) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        }
        Toggle(stringResource(Res.string.compression), draft.compression) { if (enabled) onChange(draft.copy(compression = it)) }
    }
    Footer(stringResource(Res.string.security_footer))
}

/** What went wrong, for a form: the engine's message (a key file it can't use), as on Android. */
fun describe(e: Throwable): String = e.message ?: e.javaClass.simpleName
