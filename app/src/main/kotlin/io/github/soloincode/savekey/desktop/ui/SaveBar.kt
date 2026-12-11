// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.SaveError
import io.github.soloincode.savekey.desktop.data.SaveState
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.changed_elsewhere_text
import io.github.soloincode.savekey.desktop.resources.file_unreachable
import io.github.soloincode.savekey.desktop.resources.keep_my_version
import io.github.soloincode.savekey.desktop.resources.keep_my_version_text
import io.github.soloincode.savekey.desktop.resources.keep_my_version_title
import io.github.soloincode.savekey.desktop.resources.lock
import io.github.soloincode.savekey.desktop.resources.merged_changes
import io.github.soloincode.savekey.desktop.resources.not_saved
import io.github.soloincode.savekey.desktop.resources.not_saved_changed_elsewhere
import io.github.soloincode.savekey.desktop.resources.opened_read_only
import io.github.soloincode.savekey.desktop.resources.save_not_verified
import io.github.soloincode.savekey.desktop.resources.try_again
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * Above the panes: the database opened read-only, a save that failed (Try again), a version saved
 * elsewhere with another master key (Keep mine, or Lock), or for a few seconds, changes merged in
 * from another device.
 */
@Composable
fun SaveBar(state: AppState) {
    var confirmKeep by remember { mutableStateOf(false) }
    var showMerged by remember { mutableStateOf(false) }
    val merged = state.saver.mergedCount
    LaunchedEffect(merged) {
        if (merged > 0) {
            showMerged = true
            delay(4000)
            showMerged = false
        }
    }
    when (val s = state.saver.state) {
        is SaveState.Failed -> Bar(stringResource(Res.string.not_saved), when (val e = s.error) {
            SaveError.Unreachable -> stringResource(Res.string.file_unreachable)
            SaveError.NotVerified -> stringResource(Res.string.save_not_verified)
            is SaveError.Other -> e.message
        }) {
            TextButton(onClick = { state.saver.save() }) { Text(stringResource(Res.string.try_again)) }
        }
        SaveState.Conflict -> Bar(stringResource(Res.string.not_saved_changed_elsewhere), stringResource(Res.string.changed_elsewhere_text)) {
            TextButton(onClick = { confirmKeep = true }) { Text(stringResource(Res.string.keep_my_version), color = SK.colors.red) }
            TextButton(onClick = state::lock) { Text(stringResource(Res.string.lock)) }
        }
        else -> when {
            !state.isWritable -> Bar(stringResource(Res.string.opened_read_only), null) {}
            showMerged -> Bar(stringResource(Res.string.merged_changes), null) {}
        }
    }
    if (confirmKeep) {
        ConfirmDialog(stringResource(Res.string.keep_my_version_title), stringResource(Res.string.keep_my_version_text),
            stringResource(Res.string.keep_my_version), destructive = true, onConfirm = { state.saver.save(force = true) },
            onDismiss = { confirmKeep = false })
    }
}

@Composable
private fun Bar(title: String, text: String?, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().background(SK.colors.row).padding(horizontal = 16.dp, vertical = 6.dp).testTag("save bar"),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            text?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SK.colors.secondaryText) }
        }
        actions()
    }
}
