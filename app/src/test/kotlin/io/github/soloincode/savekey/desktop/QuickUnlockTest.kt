// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.DatabaseRef
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.LinuxQuickUnlock
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

/** Quick unlock on Linux: the commands SaveKey runs (secret-tool, pkaction, pkcheck), without a keyring. */
class QuickUnlockTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Pretend system: answers commands from [answers] (by their first two words), records them. */
    private class FakeCommands(val answers: Map<String, Pair<Int, ByteArray>?>) : LinuxQuickUnlock.Commands {
        val ran = mutableListOf<Pair<List<String>, String?>>()
        override fun run(command: List<String>, input: ByteArray?, interactive: Boolean): Pair<Int, ByteArray>? {
            ran += command to input?.toString(Charsets.US_ASCII)
            val key = command.take(2).joinToString(" ")
            return if (key in answers) answers[key] else answers[command.first()]
        }
    }

    private val ok = 0 to ByteArray(0)

    @Test
    fun availability() {
        assertEquals(QuickUnlock.Availability.Unsupported,
            LinuxQuickUnlock(FakeCommands(mapOf("secret-tool" to null)), null).availability())
        assertEquals(QuickUnlock.Availability.Ready,
            LinuxQuickUnlock(FakeCommands(mapOf("secret-tool" to (2 to ByteArray(0)), "pkaction" to ok)), null).availability())
        val policy = tmp.newFile("io.github.soloincode.SaveKey.policy")
        val needs = LinuxQuickUnlock(FakeCommands(mapOf("secret-tool" to (2 to ByteArray(0)), "pkaction" to (1 to ByteArray(0)))), policy)
            .availability()
        assertEquals(
            QuickUnlock.Availability.NeedsSetup("sudo install -Dm644 '${policy.absolutePath}' /usr/share/polkit-1/actions/io.github.soloincode.SaveKey.policy"),
            needs,
        )
    }

    @Test
    fun keepsTheKeyInTheKeyringByDatabase() {
        val raw = ByteArray(32) { it.toByte() }
        val stored = Base64.getEncoder().encodeToString(raw)
        val commands = FakeCommands(mapOf("secret-tool store" to ok, "secret-tool lookup" to (0 to "$stored\n".toByteArray()), "secret-tool clear" to ok))
        val quick = LinuxQuickUnlock(commands, null)
        val path = File(tmp.root, "Home.kdbx").absolutePath

        assertTrue(quick.store(path, raw))
        val (store, input) = commands.ran.last()
        assertEquals(listOf("secret-tool", "store", "--label", "SaveKey: Home.kdbx", "application", "io.github.soloincode.SaveKey", "database", path), store)
        assertEquals("the key goes in on standard input, never on the command line", stored, input)
        assertTrue(store.none { stored in it })

        assertArrayEquals(raw, quick.load(path))
        assertEquals(listOf("secret-tool", "lookup", "application", "io.github.soloincode.SaveKey", "database", path), commands.ran.last().first)
        quick.delete(path)
        assertEquals(listOf("secret-tool", "clear", "application", "io.github.soloincode.SaveKey", "database", path), commands.ran.last().first)
    }

    @Test
    fun nothingOrSomethingElseInTheKeyringIsNoKey() {
        assertNull(LinuxQuickUnlock(FakeCommands(mapOf("secret-tool lookup" to (1 to ByteArray(0)))), null).load("/a.kdbx"))
        assertNull(LinuxQuickUnlock(FakeCommands(mapOf("secret-tool lookup" to (0 to "not a key".toByteArray()))), null).load("/a.kdbx"))
        assertNull(LinuxQuickUnlock(FakeCommands(mapOf("secret-tool lookup" to null)), null).load("/a.kdbx"))
    }

    @Test
    fun asksPolkitForThisProcess() {
        fun answer(code: Int?) = LinuxQuickUnlock(FakeCommands(mapOf("pkcheck" to code?.let { it to ByteArray(0) })), null).authenticate()
        assertEquals(QuickUnlock.Result.OK, answer(0))
        assertEquals(QuickUnlock.Result.CANCELLED, answer(3))
        assertEquals(QuickUnlock.Result.FAILED, answer(1))
        assertEquals(QuickUnlock.Result.FAILED, answer(null))
        val commands = FakeCommands(mapOf("pkcheck" to ok))
        LinuxQuickUnlock(commands, null).authenticate()
        assertEquals(
            listOf("pkcheck", "--action-id", "io.github.soloincode.SaveKey.unlock", "--process", ProcessHandle.current().pid().toString(),
                "--allow-user-interaction"),
            commands.ran.single().first,
        )
    }

    @Test
    fun theFlagIsRememberedPerDatabase() {
        val dir = tmp.newFolder("config")
        val store = DatabaseStore(dir)
        val ref = DatabaseRef(File(tmp.root, "Home.kdbx").absolutePath)
        store.unlocked(ref, null, quickUnlock = true)
        assertTrue(DatabaseStore(dir).databases.single().quickUnlock)
        store.quickUnlockOff(store.databases.single())
        assertEquals(false, DatabaseStore(dir).databases.single().quickUnlock)
    }
}
