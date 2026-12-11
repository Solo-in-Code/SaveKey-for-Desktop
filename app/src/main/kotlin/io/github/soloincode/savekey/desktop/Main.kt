// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.unit.dp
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
        Window(
            onCloseRequest = ::exitApplication,
            title = "SaveKey",
            state = rememberWindowState(width = 1100.dp, height = 720.dp),
        ) {
            App()
        }
    }
}
