// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.DatabaseStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DatabaseStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun fixture(name: String): File =
        tmp.newFile(name).apply { writeBytes(DatabaseStoreTest::class.java.getResourceAsStream("/$name")!!.readBytes()) }

    @Test
    fun onlyKeePassFilesAreAdded() {
        val store = DatabaseStore(tmp.newFolder("config"))
        assertNull(store.add(tmp.newFile("notes.txt").apply { writeText("not a database") }))
        assertNull(store.add(File(tmp.root, "missing.kdbx")))
        assertEquals("test4_argon2id", store.add(fixture("test4_argon2id.kdbx"))!!.displayName)
    }

    @Test
    fun theListIsKeptNewestFirstWithItsKeyFile() {
        val config = tmp.newFolder("config")
        val store = DatabaseStore(config)
        val a = store.add(fixture("test4_argon2id.kdbx"))!!
        val b = store.add(fixture("test4_blankpass.kdbx"))!!
        assertEquals(listOf(b.path, a.path), store.databases.map { it.path })
        store.unlocked(a, "/keys/test4.key", now = 1234)

        val again = DatabaseStore(config)
        assertEquals(listOf(a.path, b.path), again.databases.map { it.path })
        assertEquals("/keys/test4.key", again.databases[0].keyFilePath)
        assertEquals(1234L, again.databases[0].lastOpened)

        again.remove(again.databases[0])
        assertEquals(listOf(b.path), DatabaseStore(config).databases.map { it.path })
    }

    @Test
    fun openReadOnlyIsRememberedPerDatabase() {
        val config = tmp.newFolder("config")
        val store = DatabaseStore(config)
        val a = store.add(fixture("test4_argon2id.kdbx"))!!
        val b = store.add(fixture("test4_blankpass.kdbx"))!!
        store.unlocked(a, null, readOnly = true)
        store.unlocked(b, null)
        val again = DatabaseStore(config).databases.associateBy { it.path }
        assertEquals(true, again.getValue(a.path).opensReadOnly)
        assertEquals(false, again.getValue(b.path).opensReadOnly)
        DatabaseStore(config).unlocked(again.getValue(a.path), null, readOnly = false)
        assertEquals(false, DatabaseStore(config).databases.single { it.path == a.path }.opensReadOnly)
    }

    @Test
    fun addingTheSameFileTwiceKeepsOneRow() {
        val store = DatabaseStore(tmp.newFolder("config"))
        val file = fixture("test4_argon2id.kdbx")
        store.add(file)
        store.add(file)
        assertEquals(1, store.databases.size)
    }
}
