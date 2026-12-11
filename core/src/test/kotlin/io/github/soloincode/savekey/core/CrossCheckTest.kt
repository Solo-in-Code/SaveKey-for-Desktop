// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The Android half of the iPhone ↔ Android check (see [CrossCheck]).
 * - Always: writes the samples and reads them back with this engine.
 * - CROSSCHECK_WRITE=dir: writes the samples there for the iPhone engine and KeePassXC.
 * - CROSSCHECK_VERIFY=dir: reads the files the iPhone engine wrote there.
 * - CROSSCHECK_MERGE=androidDir|iphoneDir|out.json: merges the two engines' samples both ways.
 */
class CrossCheckTest {
    @Test
    fun samplesReadBack() {
        val dir = Files.createTempDirectory("crosscheck").toFile()
        try {
            CrossCheck.write(dir, "android")
            assertEquals(emptyList<String>(), CrossCheck.verify(dir))
            // The merge step runs too (both "engines" are Android here).
            CrossCheck.writeMerges(dir, dir, File(dir, "merges.json"))
            assertEquals(CrossCheck.variants.size, dir.listFiles { f -> f.extension == "kdbx" }!!.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun writeForOtherEngines() {
        val dir = System.getenv("CROSSCHECK_WRITE")
        assumeTrue("CROSSCHECK_WRITE not set", !dir.isNullOrEmpty())
        CrossCheck.write(File(dir!!), "android")
    }

    /** CROSSCHECK_MERGE=androidDir|iphoneDir|out.json: both merges, for comparison with the iPhone engine's. */
    @Test
    fun mergeForComparison() {
        val spec = System.getenv("CROSSCHECK_MERGE")
        assumeTrue("CROSSCHECK_MERGE not set", !spec.isNullOrEmpty())
        val (android, iphone, out) = spec!!.split("|")
        CrossCheck.writeMerges(File(android), File(iphone), File(out))
    }

    @Test
    fun verifyIphoneFiles() {
        val dir = System.getenv("CROSSCHECK_VERIFY")
        assumeTrue("CROSSCHECK_VERIFY not set", !dir.isNullOrEmpty())
        val problems = CrossCheck.verify(File(dir!!))
        assertEquals("Files from the iPhone engine read differently:\n" + problems.joinToString("\n\n"), 0, problems.size)
    }
}
