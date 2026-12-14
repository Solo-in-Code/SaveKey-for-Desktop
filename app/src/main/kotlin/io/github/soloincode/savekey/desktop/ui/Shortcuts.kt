// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * Keyboard shortcuts of the open database, as in other KeePass apps (KeePassXC): Ctrl, or Cmd on
 * macOS, with F search, B/C/T copy the username, password and one-time code, U open the URL,
 * N new entry, E edit, G generator, L lock; Esc closes the editor or clears the search. The
 * window gets only keys the focused field didn't use, so typing never triggers them.
 */
enum class Shortcut { Search, CopyUsername, CopyPassword, CopyOtp, OpenUrl, NewEntry, EditEntry, Generator, Lock, Escape, AutoType }

private val isMac = System.getProperty("os.name").orEmpty().startsWith("Mac")

fun shortcutOf(e: KeyEvent): Shortcut? {
    if (e.type != KeyEventType.KeyDown) return null
    val primary = if (isMac) e.isMetaPressed else e.isCtrlPressed
    val other = (if (isMac) e.isCtrlPressed else e.isMetaPressed) || e.isAltPressed || e.isShiftPressed
    if (e.key == Key.Escape) return if (primary || other) null else Shortcut.Escape
    // Ctrl+Shift+V: auto-type, as in KeePassXC.
    if (primary && e.isShiftPressed && !e.isAltPressed && e.key == Key.V) return Shortcut.AutoType
    if (!primary || other) return null
    return when (e.key) {
        Key.F -> Shortcut.Search
        Key.B -> Shortcut.CopyUsername
        Key.C -> Shortcut.CopyPassword
        Key.T -> Shortcut.CopyOtp
        Key.U -> Shortcut.OpenUrl
        Key.N -> Shortcut.NewEntry
        Key.E -> Shortcut.EditEntry
        Key.G -> Shortcut.Generator
        Key.L -> Shortcut.Lock
        else -> null
    }
}
