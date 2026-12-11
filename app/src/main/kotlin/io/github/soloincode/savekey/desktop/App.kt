// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.ui.DatabaseScreen
import io.github.soloincode.savekey.desktop.ui.DatabasesScreen
import io.github.soloincode.savekey.desktop.ui.SaveKeyTheme
import io.github.soloincode.savekey.desktop.ui.UnlockScreen

/** The main window's content. */
@Composable
fun App(state: AppState) {
    SaveKeyTheme {
        Surface(Modifier.fillMaxSize()) {
            when (val screen = state.screen) {
                Screen.Databases -> DatabasesScreen(state)
                is Screen.Unlock -> UnlockScreen(state, screen.ref)
                is Screen.Open -> {
                    val db = state.database
                    if (db == null) DatabasesScreen(state) else DatabaseScreen(state, screen.ref, db)
                }
            }
        }
    }
}
