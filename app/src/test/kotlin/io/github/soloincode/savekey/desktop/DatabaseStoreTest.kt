// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.DatabaseFile
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun removingADatabaseDeletesItsBackupCopyButNotTheFile() {
        val config = tmp.newFolder("config")
        val backups = File(config, "backups")
        val store = DatabaseStore(config)
        val a = store.add(fixture("test4_argon2id.kdbx"))!!
        val b = store.add(fixture("test4_blankpass.kdbx"))!!
        DatabaseFile.backup(a.file, a.file.readBytes(), backups)
        DatabaseFile.backup(b.file, b.file.readBytes(), backups)
        val copyA = DatabaseFile.backupOf(a.file, backups)
        val copyB = DatabaseFile.backupOf(b.file, backups)
        assertTrue(copyA.isFile && copyB.isFile)

        store.remove(a)
        assertFalse("the removed database's copy is gone", copyA.exists())
        assertTrue("the database itself stays", a.file.isFile)
        assertTrue("other databases keep theirs", copyB.isFile)
    }

    @Test
    fun copiesLeftByDatabasesNoLongerListedAreDeletedAtStart() {
        val config = tmp.newFolder("config")
        val backups = File(config, "backups")
        val kept = DatabaseStore(config).add(fixture("test4_argon2id.kdbx"))!!
        DatabaseFile.backup(kept.file, kept.file.readBytes(), backups)
        // As 1.0.1 left them: a database removed from the list, and a moved one under its old place.
        val gone = File(tmp.root, "removed.kdbx")
        DatabaseFile.backup(gone, kept.file.readBytes(), backups)
        val halfWritten = File(backups, "." + DatabaseFile.backupOf(gone, backups).name + ".123.savekey-tmp").apply { writeText("x") }
        val notOurs = File(backups, "notes.txt").apply { writeText("someone else's") }

        DatabaseStore(config)
        assertTrue("a listed database keeps its copy", DatabaseFile.backupOf(kept.file, backups).isFile)
        assertFalse(DatabaseFile.backupOf(gone, backups).exists())
        assertFalse(halfWritten.exists())
        assertTrue("files that aren't SaveKey's copies stay", notOurs.isFile)
    }
}
