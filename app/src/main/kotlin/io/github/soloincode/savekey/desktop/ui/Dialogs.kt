// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.soloincode.savekey.desktop.resources.ok
import androidx.compose.ui.platform.testTag
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import org.jetbrains.compose.resources.stringResource

/** A question with one action, which is red when it deletes or discards something. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String?,
    action: String,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismiss: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }, modifier = Modifier.testTag("confirm")) {
                Text(action, color = if (destructive) SK.colors.red else SK.colors.accent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss ?: stringResource(Res.string.cancel)) } },
    )
}

/** A message with OK. */
@Composable
fun MessageDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("ok")) { Text(stringResource(Res.string.ok)) } },
    )
}
