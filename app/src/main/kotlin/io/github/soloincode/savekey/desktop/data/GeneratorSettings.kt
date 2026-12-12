// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.core.PassphraseOptions
import io.github.soloincode.savekey.core.PasswordOptions
import java.io.File
import java.io.IOException
import java.util.Properties

/**
 * The generator's last settings, kept like the iPhone and Android apps' (they hold no secrets),
 * in generator.properties next to the other settings.
 */
class GeneratorSettings(private val dir: File = AppDirs.config) {
    private val file = File(dir, "generator.properties")

    data class Saved(val usesPassphrase: Boolean, val password: PasswordOptions, val passphrase: PassphraseOptions)

    fun load(): Saved {
        val p = Properties()
        try {
            if (file.isFile) file.reader(Charsets.UTF_8).use { p.load(it) }
        } catch (_: IOException) {
            p.clear()
        }
        fun bool(key: String, default: Boolean) = p.getProperty(key)?.toBooleanStrictOrNull() ?: default
        fun int(key: String, default: Int, range: IntRange) = p.getProperty(key)?.toIntOrNull()?.coerceIn(range) ?: default
        fun text(key: String, default: String) = p.getProperty(key) ?: default
        val d = PasswordOptions()
        val password = PasswordOptions(
            length = int("length", d.length, 4..128),
            uppercase = bool("uppercase", d.uppercase),
            lowercase = bool("lowercase", d.lowercase),
            digits = bool("digits", d.digits),
            minus = bool("minus", d.minus),
            underline = bool("underline", d.underline),
            space = bool("space", d.space),
            special = bool("special", d.special),
            brackets = bool("brackets", d.brackets),
            extendedAscii = bool("extendedAscii", d.extendedAscii),
            excludeAmbiguous = bool("excludeAmbiguous", d.excludeAmbiguous),
            requireEveryGroup = bool("requireEveryGroup", d.requireEveryGroup),
            customCharacters = text("customCharacters", d.customCharacters),
            excludedCharacters = text("excludedCharacters", d.excludedCharacters),
        )
        val dp = PassphraseOptions()
        val passphrase = PassphraseOptions(
            wordCount = int("wordCount", dp.wordCount, 3..12),
            separator = text("separator", dp.separator).take(3),
            capitalization = PassphraseOptions.Capitalization.entries.firstOrNull { it.name == p.getProperty("capitalization") }
                ?: dp.capitalization,
            appendDigit = bool("appendDigit", dp.appendDigit),
        )
        return Saved(bool("passphrase", false), password, passphrase)
    }

    fun save(s: Saved) {
        val p = Properties()
        val o = s.password
        p.setProperty("passphrase", s.usesPassphrase.toString())
        p.setProperty("length", o.length.toString())
        p.setProperty("uppercase", o.uppercase.toString())
        p.setProperty("lowercase", o.lowercase.toString())
        p.setProperty("digits", o.digits.toString())
        p.setProperty("minus", o.minus.toString())
        p.setProperty("underline", o.underline.toString())
        p.setProperty("space", o.space.toString())
        p.setProperty("special", o.special.toString())
        p.setProperty("brackets", o.brackets.toString())
        p.setProperty("extendedAscii", o.extendedAscii.toString())
        p.setProperty("excludeAmbiguous", o.excludeAmbiguous.toString())
        p.setProperty("requireEveryGroup", o.requireEveryGroup.toString())
        p.setProperty("customCharacters", o.customCharacters)
        p.setProperty("excludedCharacters", o.excludedCharacters)
        val pp = s.passphrase
        p.setProperty("wordCount", pp.wordCount.toString())
        p.setProperty("separator", pp.separator)
        p.setProperty("capitalization", pp.capitalization.name)
        p.setProperty("appendDigit", pp.appendDigit.toString())
        try {
            dir.mkdirs()
            val tmp = File(dir, "generator.properties.tmp")
            tmp.writer(Charsets.UTF_8).use { p.store(it, "SaveKey generator settings") }
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (_: IOException) {
            // Used as they are until SaveKey is closed.
        }
    }
}
