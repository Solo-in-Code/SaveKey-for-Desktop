// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SecurityDraftTest {
    private val cheap = SecurityDraft(kdf = KdfChoice.AES, aesRounds = 1_000)

    @Test
    fun defaultsAreTheIPhones() {
        val s = SecurityDraft().makeSettings(null)
        assertEquals(Cipher.AES256, s.cipher)
        val k = s.kdf as KdfParameters.Argon2
        assertEquals(Argon2Variant.ID, k.variant)
        assertEquals(4L, k.iterations)
        assertEquals(64L * 1024 * 1024, k.memoryBytes)
        assertEquals(2, k.parallelism)
        assertEquals(SecurityDraft(), SecurityDraft.from(s))
    }

    /** Unchanged key derivation keeps its salt (no new key to derive); a change gets a new one. */
    @Test
    fun saltIsKeptOnlyWhenTheKdfIsUnchanged() {
        val base = cheap.makeSettings(null)
        val sameKdf = SecurityDraft.from(base).copy(cipher = Cipher.CHACHA20, compression = false).makeSettings(base)
        assertSame(base.kdf, sameKdf.kdf)
        assertEquals(Cipher.CHACHA20, sameKdf.cipher)
        assertFalse(sameKdf.compression)
        val more = SecurityDraft.from(base).copy(aesRounds = 2_000).makeSettings(base)
        assertNotEquals(base.kdf, more.kdf)
        assertEquals(2_000L, (more.kdf as KdfParameters.Aes).rounds)
    }

    /** Every combination the screens offer saves and opens again. */
    @Test
    fun everyChoiceRoundTrips() {
        val drafts = listOf(
            cheap,
            cheap.copy(cipher = Cipher.CHACHA20, compression = false),
            SecurityDraft(kdf = KdfChoice.ARGON2D, iterations = 1, memoryMiB = 1, parallelism = 1),
            SecurityDraft(cipher = Cipher.CHACHA20, iterations = 1, memoryMiB = 2, parallelism = 2),
        )
        for (d in drafts) {
            val db = Database.create("Draft", d.makeSettings(null))
            db.createEntry(db.root).title = "Entry"
            val key = CompositeKey.of("pw", null)
            val reopened = Kdbx.open(Kdbx.save(db, key), key)
            assertEquals(d, SecurityDraft.from(reopened.settings))
            assertEquals(listOf("Entry"), reopened.allEntries.map { it.title })
        }
    }

    @Test
    fun changingTheMasterKey() {
        val db = Database.create("Key", cheap.makeSettings(null))
        val old = CompositeKey.of("old", null)
        Kdbx.save(db, old)
        val salt = (db.settings.kdf as KdfParameters.Aes).seed
        val keyFile = KeyFile.generate()
        val new = CompositeKey.of("new", keyFile)
        db.noteMasterKeyChanged()
        assertFalse(salt.contentEquals((db.settings.kdf as KdfParameters.Aes).seed))
        val data = Kdbx.save(db, new)
        assertEquals("Key", Kdbx.open(data, CompositeKey.of("new", keyFile)).meta.databaseName)
        try {
            Kdbx.open(data, old)
            fail("the old key still opens it")
        } catch (_: KdbxException.InvalidCredentials) {
        }
    }

    @Test
    fun generalSettingsAreSavedAndCountAsChanges() {
        val db = Database.create("Before", cheap.makeSettings(null))
        assertFalse(db.updateGeneral("Before", "", "", true, 10, 6 * 1024 * 1024))
        assertTrue(db.updateGeneral("After", "Desc", "me@example.com", false, 3, 1024 * 1024))
        val key = CompositeKey.of("pw", null)
        val m = Kdbx.open(Kdbx.save(db, key), key).meta
        assertEquals(listOf("After", "Desc", "me@example.com"), listOf(m.databaseName, m.databaseDescription, m.defaultUserName))
        assertFalse(m.recycleBinEnabled)
        assertEquals(3, m.historyMaxItems)
        assertEquals(1024 * 1024, m.historyMaxSize)
    }

    @Test
    fun calibrationGivesAUsableCost() {
        val aes = cheap.calibrated()
        assertTrue(aes.aesRounds >= 1_000)
        val argon = SecurityDraft(memoryMiB = 1, parallelism = 1).calibrated()
        assertTrue(argon.iterations in 1..100)
        assertArrayEquals(intArrayOf(1, 1), intArrayOf(argon.memoryMiB, argon.parallelism))
    }
}
