// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.core.OTPConfig

/**
 * What auto-type types, in KeePass's auto-type syntax (as KeePass and KeePassXC write it in the
 * database): placeholders such as {USERNAME} and {PASSWORD}, keys such as {TAB} and {ENTER}, a
 * count ({TAB 3}), {DELAY 500}, the modifiers + (Shift), ^ (Ctrl) and % (Alt) before a key, ~ for
 * Enter, and {+} {^} {%} {~} {(} {)} {[} {]} {{} {}} for those characters themselves. Field values
 * are typed as they are, never read as syntax.
 */
object AutoTypeSequence {
    const val DEFAULT = "{USERNAME}{TAB}{PASSWORD}{ENTER}"

    /**
     * "Fill username" and "Fill password", for logins that ask on two pages (Google's, for example),
     * followed by Enter only if Settings says so.
     */
    fun usernameOnly(enter: Boolean) = "{USERNAME}" + if (enter) "{ENTER}" else ""
    fun passwordOnly(enter: Boolean) = "{PASSWORD}" + if (enter) "{ENTER}" else ""

    /** One thing to do: type text, press a key (with modifiers), or wait. */
    sealed interface Action {
        data class Text(val text: String) : Action
        data class Key(val key: SpecialKey, val modifiers: Set<Modifier> = emptySet()) : Action

        /** A character pressed with modifiers (^a: Ctrl+A). */
        data class Chord(val char: Char, val modifiers: Set<Modifier>) : Action
        data class Delay(val millis: Long) : Action
    }

    enum class Modifier { SHIFT, CTRL, ALT }

    enum class SpecialKey {
        TAB, ENTER, SPACE, BACKSPACE, DELETE, INSERT, ESCAPE, UP, DOWN, LEFT, RIGHT, HOME, END, PAGE_UP, PAGE_DOWN,
        F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12, F13, F14, F15, F16,
    }

    private val keyNames: Map<String, SpecialKey> = buildMap {
        put("TAB", SpecialKey.TAB); put("ENTER", SpecialKey.ENTER); put("SPACE", SpecialKey.SPACE)
        for (n in listOf("BACKSPACE", "BS", "BKSP")) put(n, SpecialKey.BACKSPACE)
        for (n in listOf("DELETE", "DEL")) put(n, SpecialKey.DELETE)
        for (n in listOf("INSERT", "INS")) put(n, SpecialKey.INSERT)
        for (n in listOf("ESC", "ESCAPE")) put(n, SpecialKey.ESCAPE)
        put("UP", SpecialKey.UP); put("DOWN", SpecialKey.DOWN); put("LEFT", SpecialKey.LEFT); put("RIGHT", SpecialKey.RIGHT)
        put("HOME", SpecialKey.HOME); put("END", SpecialKey.END); put("PGUP", SpecialKey.PAGE_UP); put("PGDN", SpecialKey.PAGE_DOWN)
        for (i in 1..16) put("F$i", SpecialKey.valueOf("F$i"))
    }

    private val literal = setOf("+", "^", "%", "~", "(", ")", "[", "]", "{", "}")

    /**
     * The sequence for [entry]: its own, else the nearest group's default, else [DEFAULT]; null when
     * auto-type is turned off for the entry or one of its groups (as KeePass decides).
     */
    fun sequenceFor(entry: KPEntry): String? {
        val node = entry.autoType
        if (node?.child("Enabled")?.text?.trim()?.equals("False", ignoreCase = true) == true) return null
        var group: KPGroup? = entry.parent
        while (group != null) {
            if (group.enableAutoType == false) return null
            group = group.parent
        }
        node?.child("DefaultSequence")?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        group = entry.parent
        while (group != null) {
            group.defaultAutoTypeSequence.trim().takeIf { it.isNotEmpty() }?.let { return it }
            group = group.parent
        }
        return DEFAULT
    }

    /** The actions for [sequence], with [entry]'s values in the placeholders. Unknown {…} are typed as written. */
    fun actions(sequence: String, entry: KPEntry): List<Action> {
        val out = mutableListOf<Action>()
        val text = StringBuilder()
        fun flush() {
            if (text.isNotEmpty()) out += Action.Text(text.toString())
            text.clear()
        }
        val modifiers = mutableSetOf<Modifier>()
        var i = 0
        while (i < sequence.length) {
            val c = sequence[i]
            when {
                c == '+' -> { flush(); modifiers += Modifier.SHIFT; i++ }
                c == '^' -> { flush(); modifiers += Modifier.CTRL; i++ }
                c == '%' -> { flush(); modifiers += Modifier.ALT; i++ }
                c == '~' -> { flush(); out += Action.Key(SpecialKey.ENTER, modifiers.toSet()); modifiers.clear(); i++ }
                c == '{' -> {
                    // "{}}" and "{{}": a brace itself.
                    val end = if (sequence.startsWith("{}}", i)) i + 2 else sequence.indexOf('}', i + 1)
                    if (end < 0) { text.append(sequence.substring(i)); break }
                    val inside = sequence.substring(i + 1, end)
                    i = end + 1
                    val name = inside.substringBefore(' ').substringBefore('=').trim()
                    val arg = inside.substring(name.length).trimStart(' ', '=').trim()
                    val upper = name.uppercase()
                    when {
                        inside in literal -> {
                            if (modifiers.isEmpty()) text.append(inside)
                            else { flush(); out += Action.Chord(inside[0], modifiers.toSet()); modifiers.clear() }
                        }
                        upper == "DELAY" -> {
                            flush()
                            arg.toLongOrNull()?.let { out += Action.Delay(it.coerceIn(0, 10_000)) }
                        }
                        upper in keyNames -> {
                            flush()
                            val times = arg.toIntOrNull()?.coerceIn(1, 100) ?: 1
                            repeat(times) { out += Action.Key(keyNames.getValue(upper), modifiers.toSet()) }
                            modifiers.clear()
                        }
                        else -> {
                            val value = placeholder(inside, entry)
                            if (value != null) {
                                if (modifiers.isNotEmpty()) { flush(); modifiers.clear() }
                                text.append(value)
                            } else {
                                text.append('{').append(inside).append('}')
                            }
                        }
                    }
                }
                else -> {
                    if (modifiers.isNotEmpty()) {
                        flush()
                        out += Action.Chord(c, modifiers.toSet())
                        modifiers.clear()
                    } else {
                        text.append(c)
                    }
                    i++
                }
            }
        }
        flush()
        return out
    }

    /** A placeholder's value, or null if it isn't one. */
    private fun placeholder(name: String, entry: KPEntry): String? {
        if (name.length > 2 && name.substring(0, 2).equals("S:", ignoreCase = true)) {
            return entry.field(name.substring(2))?.value ?: ""
        }
        return when (name.uppercase()) {
            "USERNAME" -> entry.userName
            "PASSWORD" -> entry.password
            "TITLE" -> entry.title
            "URL" -> entry.url
            "NOTES" -> entry.notes
            "TOTP" -> OTPConfig.from(entry)?.code() ?: ""
            else -> null
        }
    }
}
