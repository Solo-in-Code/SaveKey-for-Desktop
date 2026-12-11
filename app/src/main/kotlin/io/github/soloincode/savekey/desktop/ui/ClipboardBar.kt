// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.clear_now
import io.github.soloincode.savekey.desktop.resources.copied
import io.github.soloincode.savekey.desktop.resources.copied_clears_in
import io.github.soloincode.savekey.desktop.resources.duration_minutes
import io.github.soloincode.savekey.desktop.resources.duration_seconds
import org.jetbrains.compose.resources.stringResource

/** "Password copied · clears in 59 s", with "Clear now", while a copied value is pending. */
@Composable
fun ClipboardBar(clipboard: SecureClipboard) {
    val copied = clipboard.copied ?: return
    Row(
        Modifier.fillMaxWidth().background(SK.colors.row).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val left = copied.secondsLeft
        val text = if (left == null) {
            stringResource(Res.string.copied, copied.label)
        } else {
            val duration = if (left >= 120) stringResource(Res.string.duration_minutes, (left + 59) / 60)
            else stringResource(Res.string.duration_seconds, left)
            stringResource(Res.string.copied_clears_in, copied.label, duration)
        }
        Text(text, modifier = Modifier.weight(1f).testTag("copied"))
        TextButton(onClick = clipboard::clearNow) { Text(stringResource(Res.string.clear_now)) }
    }
}
