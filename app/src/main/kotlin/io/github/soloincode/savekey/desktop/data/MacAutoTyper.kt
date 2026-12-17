// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey

/**
 * macOS: types through System Events (AppleScript's `keystroke` and `key code`), which come with
 * every Mac: no third-party code. macOS asks once for two permissions, as GNOME asks on Wayland:
 * Accessibility (to press keys) and Automation of System Events (to be told to). The second needs
 * NSAppleEventsUsageDescription in SaveKey's Info.plist; without it macOS refuses without asking.
 * The script, with what is typed, goes to `osascript` on standard input, never on its command line.
 */
class MacAutoTyper(
    private val commands: QuickUnlock.Commands = QuickUnlock.Commands.System,
    /** Pause between key presses, in seconds. */
    private val keyDelay: String = "0.012",
    /** Makes macOS check SaveKey itself for the Accessibility permission; tests use a stand-in. */
    private val askAsSaveKey: () -> Unit = ::pressShift,
) : AutoTyper {
    override fun isAvailable() = true

    /**
     * Asks macOS, while SaveKey is still in front, whether it may press keys (Accessibility) and
     * tell System Events to (Automation); the first time, macOS shows its own dialog for each.
     */
    override fun prepare(): AutoTyper.Result {
        val (code, output) = commands.run(
            listOf("osascript", "-l", "JavaScript", "-e",
                "ObjC.import('ApplicationServices'); " +
                    "var keys = \$.AXIsProcessTrustedWithOptions(\$({AXTrustedCheckOptionPrompt: true})); " +
                    "var events = true; try { Application('System Events').name(); } catch (e) { events = false; } " +
                    "(keys ? 'keys' : 'no-keys') + ' ' + (events ? 'events' : 'no-events')"),
            null, interactive = true,
        ) ?: return AutoTyper.Result.UNAVAILABLE
        if (code != 0) return AutoTyper.Result.UNAVAILABLE
        val answer = String(output).trim()
        // osascript asked on SaveKey's behalf; if macOS didn't take that as SaveKey asking (no dialog,
        // SaveKey not in the list), SaveKey asks itself: a key it presses makes macOS check SaveKey,
        // show its dialog and list SaveKey. Without the permission, macOS drops the key.
        if (answer.startsWith("no-keys")) askAsSaveKey()
        return if (answer == "keys events") AutoTyper.Result.OK else AutoTyper.Result.NOT_ALLOWED
    }

    /** Opens System Settings at Privacy & Security › Accessibility, where SaveKey's switch is. */
    fun openPrivacySettings() {
        commands.run(listOf("open", "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility"), null, false)
    }

    override fun type(actions: List<Action>): AutoTyper.Result {
        val script = script(actions).toByteArray(Charsets.UTF_8)
        val result = commands.run(listOf("osascript", "-"), script, interactive = true)
        script.fill(0)
        val (code, output) = result ?: return AutoTyper.Result.UNAVAILABLE
        val answer = String(output, Charsets.UTF_8).trim()
        output.fill(0)
        return when {
            code == 0 && answer == "ok" -> AutoTyper.Result.OK
            // 1002: not allowed to send keystrokes; -1743: not allowed to control System Events.
            answer == "error 1002" || answer == "error -1743" -> AutoTyper.Result.NOT_ALLOWED
            else -> AutoTyper.Result.UNAVAILABLE
        }
    }

    /** The AppleScript: one command per key, inside System Events, with any error returned as "error <number>". */
    fun script(actions: List<Action>): String {
        val out = StringBuilder("try\ntell application \"System Events\"\n")
        fun using(m: Set<Modifier>) = if (m.isEmpty()) "" else " using {" + m.joinToString(", ") {
            when (it) {
                Modifier.SHIFT -> "shift down"
                Modifier.CTRL -> "control down"
                Modifier.ALT -> "option down"
            }
        } + "}"
        fun pause() = out.append("delay $keyDelay\n")
        for (a in actions) {
            when (a) {
                is Action.Text -> for (c in a.text) {
                    when (c) {
                        '\n' -> out.append("key code 36\n")
                        '\t' -> out.append("key code 48\n")
                        '\r' -> continue
                        else -> out.append("keystroke ").append(quote(c.toString())).append('\n')
                    }
                    pause()
                }
                is Action.Key -> { out.append("key code ${keyCode(a.key)}${using(a.modifiers)}\n"); pause() }
                is Action.Chord -> { out.append("keystroke ${quote(a.char.toString())}${using(a.modifiers)}\n"); pause() }
                is Action.Delay -> out.append("delay ${a.millis.coerceIn(0, 10_000) / 1000.0}\n")
            }
        }
        out.append("end tell\nreturn \"ok\"\non error number n\nreturn \"error \" & n\nend try\n")
        return out.toString()
    }

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** macOS virtual key codes (the ANSI keyboard's positions; these keys are the same on every layout). */
    private fun keyCode(k: SpecialKey): Int = when (k) {
        SpecialKey.TAB -> 48
        SpecialKey.ENTER -> 36
        SpecialKey.SPACE -> 49
        SpecialKey.BACKSPACE -> 51
        SpecialKey.DELETE -> 117
        SpecialKey.INSERT -> 114
        SpecialKey.ESCAPE -> 53
        SpecialKey.UP -> 126
        SpecialKey.DOWN -> 125
        SpecialKey.LEFT -> 123
        SpecialKey.RIGHT -> 124
        SpecialKey.HOME -> 115
        SpecialKey.END -> 119
        SpecialKey.PAGE_UP -> 116
        SpecialKey.PAGE_DOWN -> 121
        SpecialKey.F1 -> 122
        SpecialKey.F2 -> 120
        SpecialKey.F3 -> 99
        SpecialKey.F4 -> 118
        SpecialKey.F5 -> 96
        SpecialKey.F6 -> 97
        SpecialKey.F7 -> 98
        SpecialKey.F8 -> 100
        SpecialKey.F9 -> 101
        SpecialKey.F10 -> 109
        SpecialKey.F11 -> 103
        SpecialKey.F12 -> 111
        SpecialKey.F13 -> 105
        SpecialKey.F14 -> 107
        SpecialKey.F15 -> 113
        SpecialKey.F16 -> 106
    }
}

/** Presses and releases Shift from SaveKey's own process (Java's Robot), which nothing reacts to. */
private fun pressShift() {
    try {
        java.awt.Robot().apply {
            keyPress(java.awt.event.KeyEvent.VK_SHIFT)
            keyRelease(java.awt.event.KeyEvent.VK_SHIFT)
        }
    } catch (_: java.awt.AWTException) {
    } catch (_: java.awt.HeadlessException) {
    } catch (_: SecurityException) {
    }
}
