// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import kotlin.math.ln

/** Settings of the character-set generator. Same defaults as the iPhone app. */
data class PasswordOptions(
    val length: Int = 20,
    val uppercase: Boolean = true,
    val lowercase: Boolean = true,
    val digits: Boolean = true,
    val minus: Boolean = false,
    val underline: Boolean = false,
    val space: Boolean = false,
    val special: Boolean = true,
    val brackets: Boolean = false,
    val extendedAscii: Boolean = false,
    val excludeAmbiguous: Boolean = false,
    val requireEveryGroup: Boolean = true,
    val customCharacters: String = "",
    val excludedCharacters: String = "",
)

/** Settings of the passphrase generator (EFF large word list). */
data class PassphraseOptions(
    val wordCount: Int = 5,
    val separator: String = "-",
    val capitalization: Capitalization = Capitalization.TITLE,
    val appendDigit: Boolean = true,
) {
    enum class Capitalization { LOWER, TITLE, UPPER }
}

/** The iPhone app's PasswordGenerator, with the same character groups and rules. */
object PasswordGenerator {
    private fun chars(s: String): List<String> = s.codePoints().toArray().map { String(Character.toChars(it)) }

    private val upperSet = chars("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
    private val lowerSet = chars("abcdefghijklmnopqrstuvwxyz")
    private val digitSet = chars("0123456789")
    private val specialSet = chars("!\"#\$%&'*+,./:;=?@\\^`|~")
    private val bracketSet = chars("[]{}()<>")
    private val extendedSet = (0xA1..0xFF).map { it.toChar().toString() }
    private val ambiguous = chars("Il1|O0oB8S5Z2`'\"").toSet()

    /** A password; empty if no character group is left. Works on code points, so emoji count as one. */
    fun generate(o: PasswordOptions): String {
        val excluded = chars(o.excludedCharacters).toSet() + (if (o.excludeAmbiguous) ambiguous else emptySet())
        var groups = buildList {
            if (o.uppercase) add(upperSet)
            if (o.lowercase) add(lowerSet)
            if (o.digits) add(digitSet)
            if (o.minus) add(listOf("-"))
            if (o.underline) add(listOf("_"))
            if (o.space) add(listOf(" "))
            if (o.special) add(specialSet)
            if (o.brackets) add(bracketSet)
            if (o.extendedAscii) add(extendedSet)
            if (o.customCharacters.isNotEmpty()) add(chars(o.customCharacters).distinct())
        }
        groups = groups.map { g -> g.filter { it !in excluded } }.filter { it.isNotEmpty() }
        if (groups.isEmpty() || o.length <= 0) return ""

        val pool = groups.flatten().distinct()
        val result = mutableListOf<String>()
        if (o.requireEveryGroup && o.length >= groups.size) {
            for (g in groups) result.add(g[SecureRandom.uniform(g.size)])
        }
        while (result.size < o.length) result.add(pool[SecureRandom.uniform(pool.size)])
        // Fisher–Yates shuffle with the secure generator.
        for (i in result.size - 1 downTo 1) {
            val j = SecureRandom.uniform(i + 1)
            val t = result[i]
            result[i] = result[j]
            result[j] = t
        }
        return result.joinToString("")
    }

    /** The EFF large word list (7,776 words), © Electronic Frontier Foundation, CC BY 3.0 US. */
    val wordList: List<String> by lazy {
        // An absolute path: still found when the release build (R8) renames or moves classes.
        PasswordGenerator::class.java.getResourceAsStream("/io/github/soloincode/savekey/core/eff_large_wordlist.txt")
            ?.bufferedReader(Charsets.UTF_8)?.use { r -> r.readLines().map { it.trim() }.filter { it.isNotEmpty() } }
            .orEmpty()
    }

    fun generatePassphrase(o: PassphraseOptions): String {
        val words = wordList
        if (words.isEmpty() || o.wordCount <= 0) return ""
        val parts = MutableList(o.wordCount) {
            val w = words[SecureRandom.uniform(words.size)]
            when (o.capitalization) {
                PassphraseOptions.Capitalization.LOWER -> w
                PassphraseOptions.Capitalization.UPPER -> w.uppercase()
                PassphraseOptions.Capitalization.TITLE -> w.replaceFirstChar { it.uppercase() }
            }
        }
        if (o.appendDigit) {
            val i = SecureRandom.uniform(parts.size)
            parts[i] = parts[i] + SecureRandom.uniform(10)
        }
        return parts.joinToString(o.separator)
    }

    /** Entropy in bits of a passphrase made with these options. */
    fun entropy(o: PassphraseOptions): Double =
        o.wordCount * log2(maxOf(wordList.size, 1).toDouble()) + (if (o.appendDigit) log2(10.0) else 0.0)

    private fun log2(x: Double) = ln(x) / ln(2.0)
}
