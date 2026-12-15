// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.soloincode.savekey.desktop.data.AppLocale
import io.github.soloincode.savekey.desktop.data.AppSettings
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.ui.DatabaseScreen
import io.github.soloincode.savekey.desktop.ui.DatabasesScreen
import io.github.soloincode.savekey.desktop.ui.NewDatabaseScreen
import io.github.soloincode.savekey.desktop.ui.SaveKeyTheme
import io.github.soloincode.savekey.desktop.ui.BrowserConnectDialog
import io.github.soloincode.savekey.desktop.ui.SettingsScreen
import io.github.soloincode.savekey.desktop.ui.UnlockScreen
import io.github.soloincode.savekey.desktop.ui.LocalWebsiteIcons
import androidx.compose.runtime.CompositionLocalProvider

/** The main window's content. */
@Composable
fun App(state: AppState) {
    val settings = state.settings
    state.clipboard.timeoutSeconds = settings.clipboardTimeout
    val language = settings.language
    val locale = remember(language) { AppLocale.use(language) }
    val dark = when (settings.appearance) {
        AppSettings.Appearance.SYSTEM -> isSystemInDarkTheme()
        AppSettings.Appearance.LIGHT -> false
        AppSettings.Appearance.DARK -> true
    }
    // A new language draws everything again, in that language.
    key(locale) {
        SaveKeyTheme(dark, orange = settings.colours == AppSettings.Colours.ORANGE) {
            // Website logos only while "Show website icons" is on.
            CompositionLocalProvider(LocalWebsiteIcons provides if (settings.showWebsiteIcons) state.websiteIcons else null) {
            Surface(Modifier.fillMaxSize()) {
                if (state.showingSettings) {
                    SettingsScreen(state)
                } else {
                    when (val screen = state.screen) {
                        Screen.Databases -> DatabasesScreen(state)
                        Screen.NewDatabase -> NewDatabaseScreen(state)
                        is Screen.Unlock -> UnlockScreen(state, screen.ref)
                        is Screen.Open -> {
                            val db = state.database
                            if (db == null) DatabasesScreen(state) else DatabaseScreen(state, screen.ref, db)
                        }
                    }
                }
                // A browser asks to be connected (browser integration), whatever screen is shown.
                state.browser.pending?.let { BrowserConnectDialog(it) }
            }
            }
        }
    }
}
