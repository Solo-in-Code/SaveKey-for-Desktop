// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.browser.BrowserChannel
import io.github.soloincode.savekey.desktop.data.AppSettings
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseSaver
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.KeyboardFocusManager
import java.beans.PropertyChangeListener
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    // These two run without a display, so install.sh and the CI package tests can use them.
    when {
        "--version" in args -> {
            println("SaveKey ${AppInfo.version} (Java ${System.getProperty("java.version")})")
            return
        }
        "--self-test" in args -> exitProcess(if (SelfTest.run(::println)) 0 else 1)
        "--browser-self-test" in args -> {
            val ok = SelfTest.browserRelay(::println)
            println(if (ok) "ok   Browser integration: the relay, started as a browser starts it" else "FAIL Browser integration: the relay")
            exitProcess(if (ok) 0 else 1)
        }
        // Started by a browser (browser integration): relays between it and the running SaveKey.
        "--browser-proxy" in args -> {
            val stdout = java.io.FileOutputStream(java.io.FileDescriptor.out)
            val code = BrowserChannel.relay(args.toList(), System.`in`, stdout, onAppClosed = { exitProcess(0) })
            exitProcess(code)
        }
    }

    // Attachments left from a run that didn't end normally.
    TemporaryFiles.clear()
    application {
        val scope = rememberCoroutineScope()
        val state = remember { AppState(DatabaseStore(), SecureClipboard(scope), DatabaseSaver(scope), AppSettings(), scope) }
        // SaveKey is in the background when none of its windows (the main one, a dialog) is active.
        DisposableEffect(Unit) {
            val focus = KeyboardFocusManager.getCurrentKeyboardFocusManager()
            val listener = PropertyChangeListener { e -> state.inBackground(e.newValue == null) }
            focus.addPropertyChangeListener("activeWindow", listener)
            onDispose { focus.removePropertyChangeListener("activeWindow", listener) }
        }
        val windowState = rememberWindowState(width = 1200.dp, height = 760.dp)
        Window(
            // Closing the window locks: the database and a copied password don't outlive it.
            onCloseRequest = { state.quit(); exitApplication() },
            onKeyEvent = { state.shortcuts?.invoke(it) == true },
            title = "SaveKey",
            state = windowState,
        ) {
            state.minimizeWindow = { windowState.isMinimized = true }
            state.bringToFront = {
                windowState.isMinimized = false
                window.toFront()
                window.requestFocus()
            }
            App(state)
        }
    }
}
