// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.desktop.AppInfo
import io.github.soloincode.savekey.desktop.data.AppSettings
import io.github.soloincode.savekey.desktop.data.BrowserIntegration
import io.github.soloincode.savekey.desktop.data.AppState
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import io.github.soloincode.savekey.desktop.resources.prompt_quick_unlock_automatically
import io.github.soloincode.savekey.desktop.resources.browser_integration
import io.github.soloincode.savekey.desktop.resources.fill_in_browsers
import io.github.soloincode.savekey.desktop.resources.browser_set_up_in
import io.github.soloincode.savekey.desktop.resources.no_browser_found
import io.github.soloincode.savekey.desktop.resources.get_browser_extension
import io.github.soloincode.savekey.desktop.resources.browser_not_packaged
import io.github.soloincode.savekey.desktop.resources.browser_other_instance
import io.github.soloincode.savekey.desktop.resources.browser_integration_footer
import io.github.soloincode.savekey.desktop.resources.browser_keepassxc_kept_aside
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.colour_orange
import io.github.soloincode.savekey.desktop.resources.colour_blue
import io.github.soloincode.savekey.desktop.resources.colours
import io.github.soloincode.savekey.desktop.resources.website_icons_footer
import io.github.soloincode.savekey.desktop.resources.delete_downloaded_icons
import io.github.soloincode.savekey.desktop.resources.show_website_icons
import io.github.soloincode.savekey.desktop.resources.website_icons
import io.github.soloincode.savekey.desktop.resources.about
import io.github.soloincode.savekey.desktop.resources.about_eff
import io.github.soloincode.savekey.desktop.resources.about_free_software
import io.github.soloincode.savekey.desktop.resources.about_kdbx
import io.github.soloincode.savekey.desktop.resources.about_logo
import io.github.soloincode.savekey.desktop.resources.appearance
import io.github.soloincode.savekey.desktop.resources.appearance_automatic
import io.github.soloincode.savekey.desktop.resources.appearance_dark
import io.github.soloincode.savekey.desktop.resources.appearance_light
import io.github.soloincode.savekey.desktop.resources.clear_clipboard_after
import io.github.soloincode.savekey.desktop.resources.clear_clipboard_when_locking
import io.github.soloincode.savekey.desktop.resources.created
import io.github.soloincode.savekey.desktop.resources.display
import io.github.soloincode.savekey.desktop.resources.done
import io.github.soloincode.savekey.desktop.resources.duration_hours
import io.github.soloincode.savekey.desktop.resources.duration_minutes
import io.github.soloincode.savekey.desktop.resources.duration_seconds
import io.github.soloincode.savekey.desktop.resources.immediately
import io.github.soloincode.savekey.desktop.resources.language
import io.github.soloincode.savekey.desktop.resources.language_footer_desktop
import io.github.soloincode.savekey.desktop.resources.last_modified
import io.github.soloincode.savekey.desktop.resources.license
import io.github.soloincode.savekey.desktop.resources.lock_in_background_after
import io.github.soloincode.savekey.desktop.resources.lock_in_background_footer
import io.github.soloincode.savekey.desktop.resources.never
import io.github.soloincode.savekey.desktop.resources.remember_key_files
import io.github.soloincode.savekey.desktop.resources.same_as_computer
import io.github.soloincode.savekey.desktop.resources.security
import io.github.soloincode.savekey.desktop.resources.settings
import io.github.soloincode.savekey.desktop.resources.show_passwords_by_default
import io.github.soloincode.savekey.desktop.resources.show_recycle_bin
import io.github.soloincode.savekey.desktop.resources.sort_entries_by
import io.github.soloincode.savekey.desktop.resources.source_code
import io.github.soloincode.savekey.desktop.resources.title
import io.github.soloincode.savekey.desktop.resources.username
import io.github.soloincode.savekey.desktop.resources.version
import io.github.soloincode.savekey.desktop.resources.view_the_license
import org.jetbrains.compose.resources.stringResource

private const val COPYRIGHT = "© 2026 the SaveKey contributors"
private const val LICENSE_URL = "https://www.gnu.org/licenses/agpl-3.0.html"
private const val BROWSER_EXTENSION_URL = "https://keepassxc.org/download/#browser"
private const val SOURCE_URL = "https://github.com/Solo-in-Code/SaveKey-for-Desktop"

/** Settings, laid out like the iPhone and Android apps'. Every change applies at once. */
@Composable
fun SettingsScreen(state: AppState) {
    val s = state.settings
    val quickUnlockHere by produceState(false) {
        value = withContext(Dispatchers.IO) { state.quickUnlock.availability() } != QuickUnlock.Availability.Unsupported
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.settings), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            TextButton(onClick = { state.showingSettings = false }, modifier = Modifier.testTag("settings done")) {
                Text(stringResource(Res.string.done))
            }
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                Section(stringResource(Res.string.security)) {
                    Picker(stringResource(Res.string.clear_clipboard_after), "clipboard timeout",
                        AppSettings.clipboardTimeouts.map { it to if (it == 0) stringResource(Res.string.never) else duration(it) },
                        s.clipboardTimeout, s::changeClipboardTimeout)
                    Toggle(stringResource(Res.string.clear_clipboard_when_locking), s.clearClipboardOnLock, s::changeClearClipboardOnLock)
                    Picker(stringResource(Res.string.lock_in_background_after), "lock timeout",
                        AppSettings.lockTimeouts.map {
                            it to when (it) {
                                0 -> stringResource(Res.string.immediately)
                                -1 -> stringResource(Res.string.never)
                                else -> duration(it)
                            }
                        },
                        s.lockTimeout, s::changeLockTimeout)
                    Toggle(stringResource(Res.string.remember_key_files), s.rememberKeyFiles, s::changeRememberKeyFiles)
                    Toggle(stringResource(Res.string.show_passwords_by_default), s.showPasswordsByDefault, s::changeShowPasswordsByDefault)
                    // Only where this computer has quick unlock.
                    if (quickUnlockHere) {
                        Toggle(stringResource(Res.string.prompt_quick_unlock_automatically), s.autoPromptQuickUnlock, s::changeAutoPromptQuickUnlock)
                    }
                }
                Footer(stringResource(Res.string.lock_in_background_footer))

                Section(stringResource(Res.string.display)) {
                    Picker(stringResource(Res.string.appearance), "appearance",
                        listOf(
                            AppSettings.Appearance.SYSTEM to stringResource(Res.string.appearance_automatic),
                            AppSettings.Appearance.LIGHT to stringResource(Res.string.appearance_light),
                            AppSettings.Appearance.DARK to stringResource(Res.string.appearance_dark),
                        ),
                        s.appearance, s::changeAppearance)
                    Picker(stringResource(Res.string.colours), "colours",
                        listOf(
                            AppSettings.Colours.BLUE to stringResource(Res.string.colour_blue),
                            AppSettings.Colours.ORANGE to stringResource(Res.string.colour_orange),
                        ),
                        s.colours, s::changeColours)
                    Toggle(stringResource(Res.string.show_recycle_bin), s.showRecycleBin, s::changeShowRecycleBin)
                    Picker(stringResource(Res.string.sort_entries_by), "sort",
                        listOf(
                            AppSettings.EntrySort.TITLE to stringResource(Res.string.title),
                            AppSettings.EntrySort.MODIFIED to stringResource(Res.string.last_modified),
                            AppSettings.EntrySort.CREATED to stringResource(Res.string.created),
                            AppSettings.EntrySort.USERNAME to stringResource(Res.string.username),
                        ),
                        s.entrySort, s::changeEntrySort)
                }

                Section(stringResource(Res.string.website_icons)) {
                    Toggle(stringResource(Res.string.show_website_icons), s.showWebsiteIcons, s::changeShowWebsiteIcons)
                    if (s.showWebsiteIcons) {
                        Line(onClick = { state.websiteIcons.clearCache() }, modifier = Modifier.testTag("delete icons")) {
                            Text(stringResource(Res.string.delete_downloaded_icons), color = SK.colors.red)
                        }
                    }
                }
                Footer(stringResource(Res.string.website_icons_footer))

                Section(stringResource(Res.string.browser_integration)) {
                    Toggle(stringResource(Res.string.fill_in_browsers), s.browserIntegration, state::changeBrowserIntegration)
                    if (s.browserIntegration && state.browser.problem == null) {
                        Line {
                            Text(stringResource(Res.string.browser_set_up_in), modifier = Modifier.weight(1f))
                            Text(state.browser.browsers.joinToString(", ").ifEmpty { stringResource(Res.string.no_browser_found) },
                                color = SK.colors.secondaryText, modifier = Modifier.testTag("browsers set up"))
                        }
                    }
                    Link(stringResource(Res.string.get_browser_extension), BROWSER_EXTENSION_URL)
                }
                when (state.browser.problem) {
                    BrowserIntegration.Problem.NOT_PACKAGED -> SectionError(stringResource(Res.string.browser_not_packaged))
                    BrowserIntegration.Problem.OTHER_INSTANCE -> SectionError(stringResource(Res.string.browser_other_instance))
                    null -> {}
                }
                Footer(stringResource(Res.string.browser_integration_footer))
                if (state.browser.keptAsideKeePassXc) Footer(stringResource(Res.string.browser_keepassxc_kept_aside))

                Section(stringResource(Res.string.language)) {
                    Picker(stringResource(Res.string.language), "language",
                        listOf<Pair<String?, String>>(null to stringResource(Res.string.same_as_computer)) +
                            AppSettings.languages.map { it to AppSettings.languageName(it) },
                        s.language, s::changeLanguage)
                }
                Footer(stringResource(Res.string.language_footer_desktop))

                Section(stringResource(Res.string.about)) {
                    Line {
                        Text(stringResource(Res.string.version), modifier = Modifier.weight(1f))
                        Text(AppInfo.version, color = SK.colors.secondaryText)
                    }
                }
                Footer(stringResource(Res.string.about_kdbx))
                Footer(stringResource(Res.string.about_eff))

                Section(stringResource(Res.string.license)) {
                    Link(stringResource(Res.string.view_the_license), LICENSE_URL)
                    Link(stringResource(Res.string.source_code), SOURCE_URL)
                }
                Footer(COPYRIGHT)
                Footer(stringResource(Res.string.about_free_software))
                Footer(stringResource(Res.string.about_logo))
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

/** "30 s", "5 min", "1 h". */
@Composable
private fun duration(seconds: Int): String = when {
    seconds < 60 -> stringResource(Res.string.duration_seconds, seconds)
    seconds < 3600 -> stringResource(Res.string.duration_minutes, seconds / 60)
    else -> stringResource(Res.string.duration_hours, seconds / 3600)
}

@Composable
private fun Link(label: String, url: String) {
    Line(onClick = { openInBrowser(url) }) {
        Text(label, color = SK.colors.accent)
    }
}
