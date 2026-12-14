// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import io.github.soloincode.savekey.desktop.ui.Shortcut
import io.github.soloincode.savekey.desktop.ui.shortcutOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A key press as the window gets it; Ctrl (Cmd on macOS) is the shortcut key. Compose's factory
 * is meant for its own modules; tests may use it, as the Compose version is pinned.
 */
@OptIn(InternalComposeUiApi::class)
fun press(key: Key, primary: Boolean = true, shift: Boolean = false, type: KeyEventType = KeyEventType.KeyDown): KeyEvent {
    val mac = System.getProperty("os.name").orEmpty().startsWith("Mac")
    return KeyEvent(key, type, isCtrlPressed = primary && !mac, isMetaPressed = primary && mac, isShiftPressed = shift)
}

class ShortcutsTest {
    @Test
    fun theKeys() {
        assertEquals(Shortcut.Search, shortcutOf(press(Key.F)))
        assertEquals(Shortcut.AutoType, shortcutOf(press(Key.V, shift = true)))
        assertEquals(null, shortcutOf(press(Key.V)))
        assertEquals(Shortcut.CopyUsername, shortcutOf(press(Key.B)))
        assertEquals(Shortcut.CopyPassword, shortcutOf(press(Key.C)))
        assertEquals(Shortcut.CopyOtp, shortcutOf(press(Key.T)))
        assertEquals(Shortcut.OpenUrl, shortcutOf(press(Key.U)))
        assertEquals(Shortcut.NewEntry, shortcutOf(press(Key.N)))
        assertEquals(Shortcut.EditEntry, shortcutOf(press(Key.E)))
        assertEquals(Shortcut.Generator, shortcutOf(press(Key.G)))
        assertEquals(Shortcut.Lock, shortcutOf(press(Key.L)))
        assertEquals(Shortcut.Escape, shortcutOf(press(Key.Escape, primary = false)))
    }

    @Test
    fun notOtherKeys() {
        assertNull("a letter alone", shortcutOf(press(Key.C, primary = false)))
        assertNull("with Shift", shortcutOf(press(Key.C, shift = true)))
        assertNull("another letter", shortcutOf(press(Key.Q)))
        assertNull("only key presses", shortcutOf(press(Key.C, type = KeyEventType.KeyUp)))
    }
}
