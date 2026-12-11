// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseSaver
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    // These two run without a display, so install.sh and the CI package tests can use them.
    when {
        "--version" in args -> {
            println("SaveKey ${AppInfo.version} (Java ${System.getProperty("java.version")})")
            return
        }
        "--self-test" in args -> exitProcess(if (SelfTest.run(::println)) 0 else 1)
    }

    application {
        val scope = rememberCoroutineScope()
        val state = remember { AppState(DatabaseStore(), SecureClipboard(scope), DatabaseSaver(scope)) }
        Window(
            // Closing the window locks: the database and a copied password don't outlive it.
            onCloseRequest = { state.lock(); exitApplication() },
            title = "SaveKey",
            state = rememberWindowState(width = 1200.dp, height = 760.dp),
        ) {
            App(state)
        }
    }
}
