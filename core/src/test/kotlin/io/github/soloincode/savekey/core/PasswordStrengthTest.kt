// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PasswordStrengthTest {
    private fun bits(p: String) = PasswordStrength.estimateBits(p)

    @Test
    fun estimates() {
        assertEquals(0.0, bits(""), 0.0)
        // 8 lowercase letters: 8 × log2(26)
        assertEquals(8 * 4.700439718, bits("qwzxmvbn"), 1e-6)
        // Repeats count a quarter, sequences half
        assertEquals((1 + 0.25 + 0.25) * 4.700439718, bits("aaa"), 1e-6)
        assertEquals((1 + 1 + 0.5) * 4.700439718, bits("abc"), 1e-6)
        // Mixed pools: lower + upper + digit + symbol = 95
        assertEquals(4 * 6.569855608, bits("aB3$"), 1e-6)
    }

    @Test
    fun classes() {
        assertEquals(PasswordStrength.VERY_WEAK, PasswordStrength.of(bits("abc123")))
        assertEquals(PasswordStrength.WEAK, PasswordStrength.of(bits("password")))
        assertEquals(PasswordStrength.STRONG, PasswordStrength.of(bits("Tr0ub4dor&3xyz")))
        assertEquals(PasswordStrength.VERY_STRONG, PasswordStrength.of(bits("kT9#vQ2!mZ7@pL4\$wX8&")))
    }
}
