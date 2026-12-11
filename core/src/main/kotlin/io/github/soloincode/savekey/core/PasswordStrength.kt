// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import kotlin.math.abs
import kotlin.math.ln

/** Password strength classes, as in the iPhone app (`PasswordStrength` in PasswordGenerator.swift). */
enum class PasswordStrength {
    VERY_WEAK, WEAK, FAIR, STRONG, VERY_STRONG;

    companion object {
        fun of(bits: Double): PasswordStrength = when {
            bits < 28 -> VERY_WEAK
            bits < 45 -> WEAK
            bits < 64 -> FAIR
            bits < 100 -> STRONG
            else -> VERY_STRONG
        }

        /**
         * Rough entropy estimate in bits: character-pool size, discounted for repeated characters
         * and simple sequences ("abc", "321"). Same formula as the iPhone app.
         */
        fun estimateBits(password: String): Double {
            if (password.isEmpty()) return 0.0
            val cps = password.codePoints().toArray()
            var pool = 0
            if (cps.any { it in 'a'.code..'z'.code }) pool += 26
            if (cps.any { it in 'A'.code..'Z'.code }) pool += 26
            if (cps.any { it in '0'.code..'9'.code }) pool += 10
            if (cps.any { it < 128 && !Character.isLetterOrDigit(it) }) pool += 33
            if (cps.any { it >= 128 }) pool += 100
            var effective = 0.0
            for (i in cps.indices) {
                val c = cps[i]
                if (i > 0 && cps[i - 1] == c) {
                    effective += 0.25
                    continue
                }
                if (i > 1) {
                    val a = cps[i - 2]
                    val b = cps[i - 1]
                    if (a < 128 && b < 128 && c < 128 && b - a == c - b && abs(c - b) == 1) {
                        effective += 0.5
                        continue
                    }
                }
                effective += 1.0
            }
            return effective * (ln(maxOf(pool, 1).toDouble()) / ln(2.0))
        }
    }
}
