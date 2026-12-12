// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordGeneratorTest {
    /** The iPhone app's test. */
    @Test
    fun likeIphone() {
        val o = PasswordOptions(length = 32, special = false)
        repeat(50) {
            val p = PasswordGenerator.generate(o)
            assertEquals(32, p.length)
            assertTrue(p.any { it.isUpperCase() } && p.any { it.isLowerCase() } && p.any { it.isDigit() })
            assertTrue(p.all { it.isLetterOrDigit() })
        }
        // Counted with a space between words: four words in the list have a hyphen of their own
        // (see hyphenatedWords), so splitting a "-" passphrase would sometimes count one word as two.
        assertEquals("-", PassphraseOptions().separator)
        repeat(500) {
            val phrase = PasswordGenerator.generatePassphrase(PassphraseOptions(wordCount = 6, separator = " "))
            assertEquals(6, phrase.split(" ").size)
        }
        assertEquals(7776, PasswordGenerator.wordList.size)
        assertEquals(PasswordStrength.WEAK, PasswordStrength.of(PasswordStrength.estimateBits("password")))
        assertEquals(PasswordStrength.VERY_STRONG, PasswordStrength.of(PasswordStrength.estimateBits(PasswordGenerator.generate(PasswordOptions()))))
    }

    @Test
    fun everyGroupExclusionsAndEmoji() {
        repeat(50) {
            val p = PasswordGenerator.generate(PasswordOptions(length = 8, uppercase = false, lowercase = false, special = false, minus = true, underline = true))
            assertEquals(8, p.length)
            assertTrue(p.contains('-') && p.contains('_') && p.any { it.isDigit() })
        }
        val noLookAlikes = PasswordGenerator.generate(PasswordOptions(length = 200, excludeAmbiguous = true, excludedCharacters = "xyz"))
        assertTrue(noLookAlikes.none { it in "Il1|O0oB8S5Z2`'\"xyz" })
        val emoji = PasswordGenerator.generate(PasswordOptions(length = 10, uppercase = false, lowercase = false, digits = false, special = false, customCharacters = "🔐🗝"))
        assertEquals(10, emoji.codePointCount(0, emoji.length))
        assertTrue(emoji.codePoints().allMatch { it == 0x1F510 || it == 0x1F5DD })
        assertEquals("", PasswordGenerator.generate(PasswordOptions(uppercase = false, lowercase = false, digits = false, special = false)))
    }

    @Test
    fun passphrases() {
        val upper = PasswordGenerator.generatePassphrase(PassphraseOptions(wordCount = 4, separator = " ", capitalization = PassphraseOptions.Capitalization.UPPER, appendDigit = false))
        val words = upper.split(" ")
        assertEquals(4, words.size)
        assertTrue(words.all { it == it.uppercase() && it.lowercase() in PasswordGenerator.wordList })
        assertEquals(5 * 12.925, PasswordGenerator.entropy(PassphraseOptions(appendDigit = false)), 0.01)
    }

    /** The EFF list's own hyphenated words. Each is still one word, so the entropy is unchanged. */
    @Test
    fun hyphenatedWords() {
        assertEquals(listOf("drop-down", "felt-tip", "t-shirt", "yo-yo"), PasswordGenerator.wordList.filter { '-' in it })
        assertTrue(PasswordGenerator.wordList.none { it.any(Char::isWhitespace) })
    }
}
