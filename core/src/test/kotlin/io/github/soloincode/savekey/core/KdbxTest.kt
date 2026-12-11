// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Port of the iOS `KDBXTests`. The fixtures and their `.json` dumps are copied unchanged from
 * SaveKey's `Packages/KeePassCore/Tests/KeePassCoreTests/Fixtures`: if this engine reads every
 * file into the same JSON, it reads databases the way the iPhone app does.
 */
class KdbxTest {
    data class Fixture(val name: String, val password: String?, val keyFile: String?)

    private val fixtures = listOf(
        Fixture("test3", "password", "test3.key"),
        Fixture("test4", "password", "test4.key"),
        Fixture("test4_aes", "password", "test4.key"),
        Fixture("test4_aeskdf", "password", "test4.key"),
        Fixture("test4_chacha20", "password", "test4.key"),
        Fixture("test4_hex", "password", "test4_hex.key"),
        Fixture("test4_aes_uncompressed", "password", null),
        Fixture("test4_chacha20_uncompressed", "password", null),
        Fixture("test4_argon2id", "password", null),
        Fixture("test4_blankpass", "", "test4.key"),
        Fixture("test4_keyx", "password", "test4_keyx.keyx"),
    )

    private fun resource(name: String): ByteArray =
        javaClass.getResourceAsStream("/fixtures/$name")?.use { it.readBytes() } ?: error("missing fixture $name")

    private fun key(f: Fixture) = CompositeKey.of(f.password, f.keyFile?.let(::resource))

    private fun dump(db: Database, includeVersion: Boolean = true) = Dump.dump(db, includeVersion)

    private fun canonical(v: Any?) = Dump.canonical(v)

    private fun expected(name: String) = MiniJson.parse(String(resource("$name.json"), Charsets.UTF_8))

    // MARK: - Tests

    @Test
    fun readAllFixturesMatchPyKeePass() {
        for (f in fixtures) {
            val db = Kdbx.open(resource(f.name + ".kdbx"), key(f))
            assertEquals("Mismatch reading ${f.name}", canonical(expected(f.name)), canonical(dump(db)))
        }
    }

    @Test
    fun saveAndReopenAllFixtures() {
        for (f in fixtures) {
            val k = key(f)
            val db = Kdbx.open(resource(f.name + ".kdbx"), k)
            val before = canonical(dump(db, includeVersion = false))
            val saved = Kdbx.save(db, k)
            val reopened = Kdbx.open(saved, k)
            assertEquals("Round trip changed ${f.name}", before, canonical(dump(reopened, includeVersion = false)))
            assertEquals(4L, reopened.settings.formatVersion shr 16)
        }
    }

    @Test
    fun wrongPasswordIsRejected() {
        assertThrows(KdbxException.InvalidCredentials) {
            Kdbx.open(resource("test4_argon2id.kdbx"), CompositeKey.of("nope", null))
        }
        assertThrows(KdbxException.InvalidCredentials) {
            Kdbx.open(resource("test3.kdbx"), CompositeKey.of("password", null))
        }
    }

    @Test
    fun twofishReportsUnsupported() {
        assertThrows(KdbxException.UnsupportedCipher("Twofish")) {
            Kdbx.open(resource("test4_twofish.kdbx"), CompositeKey.of("password", resource("test4.key")))
        }
    }

    @Test
    fun notAKeePassFile() {
        assertFalse(Kdbx.isKeePassFile("hello".toByteArray()))
        assertTrue(Kdbx.isKeePassFile(resource("test4.kdbx")))
        assertThrows(KdbxException.NotAKeePassFile) {
            Kdbx.open("not a database at all".toByteArray(), CompositeKey.of("x", null))
        }
    }

    @Test
    fun keyFiles() {
        val generated = KeyFile.generate()
        val k1 = KeyFile.key(generated)
        assertEquals(32, k1.size)
        assertFalse("XML v2 key file must be parsed, not hashed", k1.contentEquals(Hash.sha256(generated)))
        val tampered = String(generated, Charsets.UTF_8).replace(Regex("Hash=\"[0-9A-F]{8}\""), "Hash=\"00000000\"")
        assertThrows(KdbxException.InvalidKeyFile) { KeyFile.key(tampered.toByteArray()) }
        val raw32 = SecureRandom.bytes(32)
        assertArrayEquals(raw32, KeyFile.key(raw32))
        val other = "some arbitrary file content".toByteArray()
        assertArrayEquals(Hash.sha256(other), KeyFile.key(other))
    }

    @Test
    fun createEditSaveAllSettings() {
        val combos = listOf(
            Triple(Cipher.AES256, KdfParameters.defaultArgon2id(), true),
            Triple(
                Cipher.CHACHA20,
                KdfParameters.Argon2(Argon2Variant.D, SecureRandom.bytes(32), 2, 16L * 1024 * 1024, 2),
                true,
            ),
            Triple(Cipher.AES256, KdfParameters.Aes(1000, SecureRandom.bytes(32)), false),
        )
        val keyFile = KeyFile.generate()
        for ((cipher, kdf, compression) in combos) {
            val db = Database.create("Unit Test DB", DatabaseSettings(cipher = cipher, compression = compression, kdf = kdf))
            val internet = db.root.groups.first { it.name == "Internet" }
            val e = db.createEntry(internet)
            e.title = "Example <&> \"quoted\""
            e.userName = "alice@example.com"
            e.password = "pä\$\$wörd 🔐 <xml>&"
            e.url = "https://example.com/login"
            e.notes = "line one\nline two\ttabbed"
            e.tags = listOf("work", "web")
            e.setValue("12345", "PIN", protected = true)
            e.setValue("plain value", "Plain")
            e.attachments.add(Attachment("hello.txt", "hello world".toByteArray()))
            e.attachments.add(Attachment("copy.txt", "hello world".toByteArray()))
            e.backupToHistory(db.meta.historyMaxItems)
            e.password = "changed"
            val sub = db.createGroup("Sub group", internet)
            db.createEntry(sub).title = "Second"
            val trash = db.createEntry(db.root)
            trash.title = "To delete"
            db.delete(trash)
            assertTrue(db.isInRecycleBin(trash))

            val k = CompositeKey.of("correct horse", keyFile)
            val reopened = Kdbx.open(Kdbx.save(db, k), k)
            assertEquals(canonical(dump(db)), canonical(dump(reopened)))
            val re = reopened.entry(e.uuid)
            assertNotNull(re)
            assertEquals("changed", re!!.password)
            assertEquals(true, re.field("PIN")?.isProtected)
            assertEquals("pä\$\$wörd 🔐 <xml>&", re.history.first().password)
            assertEquals(cipher, reopened.settings.cipher)
            assertEquals(kdf, reopened.settings.kdf)
            assertEquals("To delete", reopened.recycleBin?.entries?.first()?.title)
            assertEquals(listOf(e.uuid), reopened.search("ALICE").map { it.uuid })
            assertTrue("recycle bin must be excluded from search", reopened.search("delete").isEmpty())
        }
    }

    @Test
    fun searchIgnoresCaseAndAccents() {
        val db = Database.create("x")
        val e = db.createEntry(db.root)
        e.title = "Café Crème"
        assertEquals(listOf(e.uuid), db.search("cafe creme").map { it.uuid })
        assertEquals(listOf(e.uuid), db.search("CAFÉ").map { it.uuid })
        assertTrue(db.search("tea").isEmpty())
    }

    @Test
    fun starterGroups() {
        assertEquals(listOf("General", "Email", "Internet", "Banking", "Notes"), Database.create("Default").root.groups.map { it.name })
        val db = Database.create("Translated", groups = listOf("Geral" to 48, "Notas" to 7))
        assertEquals(listOf("Geral", "Notas"), db.root.groups.map { it.name })
    }

    private fun assertThrows(expected: KdbxException, block: () -> Unit) {
        try {
            block()
            fail("expected $expected")
        } catch (e: KdbxException) {
            assertEquals(expected, e)
        }
    }
}
