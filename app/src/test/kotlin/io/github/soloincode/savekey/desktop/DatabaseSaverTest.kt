// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.Argon2Variant
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdfParameters
import io.github.soloincode.savekey.desktop.data.DatabaseFile
import io.github.soloincode.savekey.desktop.data.DatabaseSaver
import io.github.soloincode.savekey.desktop.data.SaveState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import io.github.soloincode.savekey.desktop.data.MergeResult
import io.github.soloincode.savekey.desktop.data.findConflictCopies
import org.junit.Assert.assertFalse
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Executors

class DatabaseSaverTest {
    @get:Rule val tmp = TemporaryFolder()

    /** The saver's bookkeeping runs on one thread, as it does on the window's. */
    private val thread = Executors.newSingleThreadExecutor()
    private val main: ExecutorCoroutineDispatcher = thread.asCoroutineDispatcher()
    private val key = CompositeKey.of("secret", null)
    private val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))

    /** Linux and macOS: file permissions are kept and checked. */
    private val posix = "posix" in FileSystems.getDefault().supportedFileAttributeViews()

    @After
    fun close() = main.close()

    private lateinit var backups: File
    private lateinit var saver: DatabaseSaver

    /** Writes a new database, opens it as SaveKey does and starts the saver. */
    private fun open(writable: Boolean = true): Pair<File, Database> {
        val file = tmp.newFile("Home.kdbx")
        val created = Database.create("Home", fast)
        created.createEntry(created.root).apply { title = "Mail"; password = "m4il" }
        file.writeBytes(Kdbx.save(created, key))
        val bytes = file.readBytes()
        val db = Kdbx.open(bytes, key)
        backups = tmp.newFolder("backups")
        saver = DatabaseSaver(CoroutineScope(main), backups = backups)
        run { saver.start(file, db, key, DatabaseFile.sha256(bytes), writable) {} }
        return file to db
    }

    /** Runs [block] on the saver's thread, then waits until it has finished. */
    private fun run(block: () -> Unit) {
        thread.execute(block)
        val until = System.currentTimeMillis() + 20_000
        while (true) {
            var idle = false
            thread.submit { idle = !saver.isBusy }.get()
            if (idle) return
            check(System.currentTimeMillis() < until) { "The saver did not finish" }
            Thread.sleep(20)
        }
    }

    /** Another device saves the file: opened, changed and written with [with]. */
    private fun elsewhere(file: File, with: CompositeKey = key, change: (Database) -> Unit) {
        val other = Kdbx.open(file.readBytes(), key)
        change(other)
        file.writeBytes(Kdbx.save(other, with))
        file.setLastModified(file.lastModified() + 5000)
    }

    private fun titles(file: File, with: CompositeKey = key) = Kdbx.open(file.readBytes(), with).allEntries.map { it.title }.sorted()

    @Test
    fun savesAndKeepsTheVersionBefore() {
        val (file, db) = open()
        val before = file.readBytes()
        if (posix) Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
        db.createEntry(db.root).title = "Bank"
        run { saver.save() }

        assertEquals(SaveState.Idle, saver.state)
        assertEquals(listOf("Bank", "Mail"), titles(file))
        val backup = backups.listFiles()!!.single()
        assertArrayEquals(before, backup.readBytes())
        if (posix) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(backup.toPath())))
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(backups.toPath())))
        }
        assertTrue("no temporary files are left", file.parentFile.listFiles()!!.none { it.name.endsWith(".savekey-tmp") })
    }

    @Test
    fun mergesAVersionSavedElsewhereBeforeWriting() {
        val (file, db) = open()
        elsewhere(file) { it.createEntry(it.root).title = "Phone" }
        db.createEntry(db.root).title = "Bank"
        run { saver.save() }

        assertEquals(SaveState.Idle, saver.state)
        assertEquals(listOf("Bank", "Mail", "Phone"), titles(file))
        assertEquals(listOf("Bank", "Mail", "Phone"), db.allEntries.map { it.title }.sorted())
        assertEquals(1, saver.mergedCount)
    }

    @Test
    fun followsChangesSavedElsewhere() {
        val (file, db) = open()
        run { saver.check() }
        assertEquals(0, saver.mergedCount)

        elsewhere(file) { it.createEntry(it.root).title = "Phone" }
        run { saver.check(paused = true) }
        assertEquals("an open editor holds changes back", listOf("Mail"), db.allEntries.map { it.title })
        run { saver.check() }
        assertEquals(listOf("Mail", "Phone"), db.allEntries.map { it.title }.sorted())
        assertEquals(1, saver.mergedCount)
        assertEquals("nothing new to write", 0, backups.listFiles()!!.size)
    }

    @Test
    fun aReadOnlyFileIsShownAsItIs() {
        val (file, db) = open(writable = false)
        elsewhere(file) { o -> o.allEntries.single().title = "Mail (work)" }
        run { saver.check() }
        assertEquals(listOf("Mail (work)"), db.allEntries.map { it.title })
        assertEquals(0, backups.listFiles()!!.size)
    }

    @Test
    fun aVersionWithAnotherKeyIsNotOverwrittenUnlessAsked() {
        val (file, db) = open()
        val otherKey = CompositeKey.of("changed", null)
        elsewhere(file, with = otherKey) { it.createEntry(it.root).title = "Phone" }
        val theirs = file.readBytes()
        db.createEntry(db.root).title = "Bank"
        run { saver.save() }

        assertEquals(SaveState.Conflict, saver.state)
        assertArrayEquals(theirs, file.readBytes())

        run { saver.save(force = true) }
        assertEquals(SaveState.Idle, saver.state)
        assertEquals(listOf("Bank", "Mail"), titles(file))
        assertNotNull("their version is kept as the backup", backups.listFiles()!!.singleOrNull { it.readBytes().contentEquals(theirs) })
    }

    /** Waits, on the saver's thread, until [done]. */
    private fun until(done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 20_000
        while (!thread.submit<Boolean> { done() }.get()) {
            check(System.currentTimeMillis() < limit) { "The saver did not finish" }
            Thread.sleep(20)
        }
    }

    /** A conflict copy next to [file]: the database as it was, plus [title], saved with [with]. */
    private fun conflictCopy(file: File, name: String, title: String, with: CompositeKey = key): File {
        val copy = Kdbx.open(file.readBytes(), key)
        copy.createEntry(copy.root).title = title
        return File(file.parentFile, name).apply { writeBytes(Kdbx.save(copy, with)) }
    }

    @Test
    fun recognisesConflictCopiesInTheFolder() {
        val (file, _) = open()
        val names = listOf(
            "Home.sync-conflict-20261214-101530-ABCDEFG.kdbx", // Syncthing
            "Home.kdbx.conflict1", // rclone bisync
            "Home (Alex's conflicted copy 2026-12-14).kdbx", // Dropbox
            "Home (conflict 1a2b3c4d 9f8e7d6c).kdbx", // InLines
        )
        names.forEachIndexed { i, n -> File(file.parentFile, n).apply { writeBytes(byteArrayOf(1)); setLastModified(1_000_000L * (i + 1)) } }
        File(file.parentFile, "Home old.kdbx").writeBytes(byteArrayOf(1))
        File(file.parentFile, "Work.kdbx").writeBytes(byteArrayOf(1))
        assertEquals("newest first, only copies of Home.kdbx", names.reversed(), findConflictCopies(file).map { it.file.name })
    }

    @Test
    fun mergesACopyThenDeletesIt() {
        val (file, db) = open()
        val copy = conflictCopy(file, "Home.sync-conflict-20261214-101530-ABCDEFG.kdbx", "Phone")
        run { saver.check() }
        assertEquals(listOf(copy), saver.conflictCopies.map { it.file })

        run { saver.merge(saver.conflictCopies.single()) }
        until { saver.merging == null && !saver.isBusy }
        assertEquals(MergeResult.Merged(copy.name, deleted = true), saver.mergeResult)
        assertEquals(listOf("Mail", "Phone"), titles(file))
        assertEquals(listOf("Mail", "Phone"), db.allEntries.map { it.title }.sorted())
        assertFalse("deleted once the merge is saved", copy.exists())
        assertTrue(saver.conflictCopies.isEmpty())
    }

    @Test
    fun aCopyWithAnotherKeyIsKept() {
        val (file, _) = open()
        val copy = conflictCopy(file, "Home (conflict 1a2b3c4d 9f8e7d6c).kdbx", "Phone", with = CompositeKey.of("other", null))
        run { saver.check() }
        run { saver.merge(saver.conflictCopies.single()) }
        until { saver.merging == null && !saver.isBusy }
        assertEquals(MergeResult.OtherKey(copy.name), saver.mergeResult)
        assertTrue(copy.exists())
        assertEquals(listOf("Mail"), titles(file))
    }

    @Test
    fun ignoredUntilLockedAndNotOfferedWhenReadOnly() {
        val (file, _) = open()
        conflictCopy(file, "Home.kdbx.conflict1", "Phone")
        run { saver.check() }
        run { saver.ignore(saver.conflictCopies.single()) }
        run { saver.check() }
        assertTrue(saver.conflictCopies.isEmpty())

        val bytes = file.readBytes()
        run { saver.start(file, Kdbx.open(bytes, key), key, DatabaseFile.sha256(bytes), writable = false) {} }
        run { saver.check() }
        assertTrue("a read-only database can't take a merge", saver.conflictCopies.isEmpty())
    }
}
