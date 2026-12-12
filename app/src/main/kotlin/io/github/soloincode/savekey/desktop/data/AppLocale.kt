// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import java.util.Locale

/**
 * The language SaveKey is shown in: the one chosen in Settings, or the computer's. Compose reads
 * texts in the JVM's default locale, so choosing a language sets it, and following the computer
 * again puts back the locale SaveKey started with.
 */
object AppLocale {
    private var computer: Locale? = null

    /** Switches to [tag] (null = the computer's language) and returns the locale now in use. */
    fun use(tag: String?): Locale {
        if (tag != null) {
            if (computer == null) computer = Locale.getDefault()
            Locale.setDefault(Locale.forLanguageTag(tag))
        } else {
            computer?.let(Locale::setDefault)
            computer = null
        }
        return Locale.getDefault()
    }
}
