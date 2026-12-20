// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.logo
import org.jetbrains.compose.resources.painterResource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.data.AppSettings
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseSaver
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Desktop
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
    }

    // Attachments left from a run that didn't end normally.
    TemporaryFiles.clear()
    // Before Compose starts: Swing's look, set where a failure can be caught (the Flatpak on GNOME).
    SwingLook.setUp()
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
            // The title bar and taskbar on Windows and Linux (the Mac's Dock uses the app's icon).
            icon = painterResource(Res.drawable.logo),
            state = windowState,
        ) {
            state.minimizeWindow = { windowState.isMinimized = true }
            state.bringToFront = {
                windowState.isMinimized = false
                // On macOS SaveKey may be hidden (auto-type): the app itself comes back to the front.
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) {
                    Desktop.getDesktop().requestForeground(true)
                }
                window.toFront()
                window.requestFocus()
            }
            App(state)
        }
    }
}
