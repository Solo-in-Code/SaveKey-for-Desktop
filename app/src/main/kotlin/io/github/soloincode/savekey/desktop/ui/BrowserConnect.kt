// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.data.BrowserIntegration
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.connect
import io.github.soloincode.savekey.desktop.resources.connect_browser_message
import io.github.soloincode.savekey.desktop.resources.connect_browser_title
import io.github.soloincode.savekey.desktop.resources.connection_name
import io.github.soloincode.savekey.desktop.resources.connection_name_taken
import org.jetbrains.compose.resources.stringResource

/**
 * A browser asks to fill passwords from the open database: the user names the connection to allow
 * it (KeePassXC asks the same way), or refuses.
 */
@Composable
fun BrowserConnectDialog(request: BrowserIntegration.PendingConnection) {
    var name by remember(request) { mutableStateOf(request.suggestedName) }
    val taken = request.isTaken(name)
    AlertDialog(
        onDismissRequest = request::refuse,
        title = { Text(stringResource(Res.string.connect_browser_title)) },
        text = {
            Column {
                Text(stringResource(Res.string.connect_browser_message, request.databaseName))
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(Res.string.connection_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("connection name"))
                if (taken) SectionError(stringResource(Res.string.connection_name_taken))
            }
        },
        confirmButton = {
            TextButton(onClick = { request.connect(name) }, enabled = name.isNotBlank() && !taken,
                modifier = Modifier.testTag("connect browser")) {
                Text(stringResource(Res.string.connect))
            }
        },
        dismissButton = { TextButton(onClick = request::refuse, modifier = Modifier.testTag("refuse browser")) { Text(stringResource(Res.string.cancel)) } },
    )
}
