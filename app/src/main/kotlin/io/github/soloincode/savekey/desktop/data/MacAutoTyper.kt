// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey
import java.io.File
import java.util.Base64

/**
 * macOS: types through SaveKey's own helper, `savekey-type` (tools/macos/savekey-type.swift, built
 * into SaveKey.app). The helper hides SaveKey, as ⌘H does, so the app used before it comes back to
 * the front, and posts keyboard events to that app; it stops if another app comes to the front.
 * macOS lets it once the person has allowed SaveKey to control the Mac (Accessibility before macOS
 * 27.3), or from 27.3 to control the Mac or chosen apps (System & App Protection Override).
 * Characters go as Unicode, whatever the keyboard layout. What is typed goes to the helper on
 * standard input, never on its command line.
 */
class MacAutoTyper(
    private val commands: QuickUnlock.Commands = QuickUnlock.Commands.System,
    /** The helper; in the packaged app, in its resources. */
    private val helper: File? = System.getProperty("compose.application.resources.dir")?.let { File(it, "savekey-type") },
    /** Where a runnable copy goes when the app's own isn't marked runnable (the packaging drops that mark). */
    private val cache: File = File(AppDirs.cache, "bin"),
    /** SaveKey's own process, which the helper hides while it types. */
    private val saveKey: Long = ProcessHandle.current().pid(),
) : AutoTyper {
    /** After a refusal: the app macOS doesn't let SaveKey control (macOS 27.3 and later), when known. */
    @Volatile
    var refusedApp: String? = null
        private set

    override val hidesSaveKey get() = true

    /** The helper as it can be run: the app's own, or a copy only this user can read and run. */
    private fun runnable(): File? {
        val h = helper?.takeIf { it.isFile } ?: return null
        if (h.canExecute()) return h
        return try {
            val copy = File(cache, h.name)
            if (!copy.isFile || !copy.readBytes().contentEquals(h.readBytes())) {
                cache.mkdirs()
                cache.setReadable(false, false); cache.setReadable(true, true)
                cache.setWritable(false, false); cache.setWritable(true, true)
                cache.setExecutable(false, false); cache.setExecutable(true, true)
                val tmp = File(cache, h.name + ".tmp")
                h.copyTo(tmp, overwrite = true)
                tmp.setReadable(false, false); tmp.setReadable(true, true)
                tmp.setExecutable(true, true)
                if (!tmp.renameTo(copy)) { copy.delete(); tmp.renameTo(copy) }
            }
            copy.takeIf { it.canExecute() }
        } catch (_: java.io.IOException) {
            null
        }
    }

    override fun isAvailable() = helper?.isFile == true

    /** Before SaveKey steps aside: whether macOS lets SaveKey type at all (the helper with nothing to type). */
    override fun prepare() = run(ByteArray(0))

    override fun type(actions: List<Action>): AutoTyper.Result {
        val script = ("away $saveKey\n" + script(actions)).toByteArray(Charsets.UTF_8)
        return try { run(script) } finally { script.fill(0) }
    }

    private fun run(script: ByteArray): AutoTyper.Result {
        refusedApp = null
        val path = runnable() ?: return AutoTyper.Result.UNAVAILABLE
        val (code, output) = commands.run(listOf(path.path), script, interactive = true) ?: return AutoTyper.Result.UNAVAILABLE
        val answer = String(output, Charsets.UTF_8).trim()
        return when {
            code == 0 && answer == "ok" -> AutoTyper.Result.OK
            answer == "noaccess" -> AutoTyper.Result.NOT_ALLOWED
            answer.startsWith("noaccess ") -> {
                refusedApp = answer.removePrefix("noaccess ").trim().ifEmpty { null }
                AutoTyper.Result.NOT_ALLOWED
            }
            answer == "stopped" -> AutoTyper.Result.STOPPED
            else -> AutoTyper.Result.UNAVAILABLE
        }
    }

    /**
     * The Mac's settings page where SaveKey is allowed (Privacy & Security › Accessibility; from
     * macOS 27.3 this opens System & App Protection Override).
     */
    fun openPrivacySettings() {
        commands.run(listOf("open", "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility"), null, false)
    }

    /** The helper's commands, one per line (see savekey-type.swift). */
    fun script(actions: List<Action>): String {
        val out = StringBuilder()
        fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))
        fun flags(m: Set<Modifier>) = m.joinToString("") {
            when (it) {
                Modifier.SHIFT -> "s"
                Modifier.CTRL -> "c"
                Modifier.ALT -> "a"
            }
        }
        for (a in actions) {
            when (a) {
                is Action.Text -> if (a.text.isNotEmpty()) out.append("text ").append(b64(a.text)).append('\n')
                is Action.Key -> out.append("key ${keyCode(a.key)} ${flags(a.modifiers)}".trimEnd()).append('\n')
                is Action.Chord -> {
                    val code = LETTERS[a.char.lowercaseChar()]
                    if (code != null) out.append("key $code ${flags(a.modifiers)}".trimEnd()).append('\n')
                    else out.append("char ${b64(a.char.toString())} ${flags(a.modifiers)}".trimEnd()).append('\n')
                }
                is Action.Delay -> out.append("delay ${a.millis.coerceIn(0, 10_000)}\n")
            }
        }
        return out.toString()
    }

    /** macOS virtual key codes (the keys' positions; these keys are the same on every layout). */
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

    private companion object {
        /** Letter and digit keys by position (ANSI), for chords such as Ctrl+A. */
        val LETTERS = mapOf(
            'a' to 0, 's' to 1, 'd' to 2, 'f' to 3, 'h' to 4, 'g' to 5, 'z' to 6, 'x' to 7, 'c' to 8, 'v' to 9,
            'b' to 11, 'q' to 12, 'w' to 13, 'e' to 14, 'r' to 15, 'y' to 16, 't' to 17, '1' to 18, '2' to 19,
            '3' to 20, '4' to 21, '6' to 22, '5' to 23, '9' to 25, '7' to 26, '8' to 28, '0' to 29, 'o' to 31,
            'u' to 32, 'i' to 34, 'p' to 35, 'l' to 37, 'j' to 38, 'k' to 40, 'n' to 45, 'm' to 46,
        )
    }
}
