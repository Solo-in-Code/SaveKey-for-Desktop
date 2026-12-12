// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.PassphraseOptions
import io.github.soloincode.savekey.core.PasswordOptions
import io.github.soloincode.savekey.desktop.data.GeneratorSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GeneratorSettingsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun theDefaultsFirst() {
        val s = GeneratorSettings(tmp.newFolder()).load()
        assertFalse(s.usesPassphrase)
        assertEquals(PasswordOptions(), s.password)
        assertEquals(PassphraseOptions(), s.passphrase)
    }

    @Test
    fun keptForNextTime() {
        val dir = tmp.newFolder()
        val saved = GeneratorSettings.Saved(
            usesPassphrase = true,
            password = PasswordOptions(length = 32, special = false, brackets = true, excludeAmbiguous = true,
                customCharacters = "€£", excludedCharacters = "xyz"),
            passphrase = PassphraseOptions(wordCount = 7, separator = " ", capitalization = PassphraseOptions.Capitalization.UPPER,
                appendDigit = false),
        )
        GeneratorSettings(dir).save(saved)
        assertEquals(saved, GeneratorSettings(dir).load())
    }

    @Test
    fun valuesOutOfRangeAreBroughtBack() {
        val dir = tmp.newFolder()
        File(dir, "generator.properties").writeText("length=4000\nwordCount=1\ncapitalization=WAVY\nseparator=-----\n")
        val s = GeneratorSettings(dir).load()
        assertEquals(128, s.password.length)
        assertEquals(3, s.passphrase.wordCount)
        assertEquals(PassphraseOptions.Capitalization.TITLE, s.passphrase.capitalization)
        assertEquals("---", s.passphrase.separator)
    }
}
