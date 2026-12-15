// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.MacQuickUnlock
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import io.github.soloincode.savekey.desktop.data.WindowsQuickUnlock
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/** Quick unlock on Windows (Windows Hello, DPAPI) and macOS (Touch ID, the keychain). */
class QuickUnlockWindowsMacTest {
    @get:Rule val tmp = TemporaryFolder()

    private val raw = ByteArray(32) { (it * 3).toByte() }
    private val b64 = Base64.getEncoder().encodeToString(raw)
    private val os = System.getProperty("os.name").lowercase()

    /** Pretend system: answers each command with [answer], records what ran. */
    private class FakeCommands(val answer: (List<String>, String?) -> Pair<Int, ByteArray>?) : QuickUnlock.Commands {
        val ran = mutableListOf<Pair<List<String>, String?>>()
        override fun run(command: List<String>, input: ByteArray?, interactive: Boolean): Pair<Int, ByteArray>? {
            val text = input?.toString(Charsets.UTF_8)
            ran += command to text
            return answer(command, text)
        }
    }

    private fun out(s: String) = 0 to (s + "\r\n").toByteArray()

    // Windows, with a pretend PowerShell.

    @Test
    fun windowsAsksWindowsHelloAndKeepsTheKeyEncryptedForTheUser() {
        val commands = FakeCommands { _, script ->
            when {
                script == null -> null
                "CheckAvailabilityAsync" in script -> out("Available")
                "RequestVerificationAsync" in script -> out(if ("Cancel me" in script) "Canceled" else "Verified")
                "::Protect(" in script -> out("PROTECTED+BLOB==")
                "::Unprotect(" in script && "'PROTECTED+BLOB=='" in script -> out(b64)
                else -> 1 to ByteArray(0)
            }
        }
        val dir = tmp.newFolder("qu")
        val quick = WindowsQuickUnlock(commands, dir)
        assertEquals(QuickUnlock.Availability.Ready, quick.availability())
        assertTrue(quick.store("C:\\Users\\ada\\Home.kdbx", raw))
        val file = dir.listFiles()!!.single()
        assertEquals("PROTECTED+BLOB==", file.readText())
        assertArrayEquals(raw, quick.load("c:\\users\\ada\\home.kdbx"))

        // The key and the scripts go on standard input; PowerShell's command line is always the same.
        assertTrue(commands.ran.all { it.first == WindowsQuickUnlock.POWERSHELL })
        assertTrue(commands.ran.none { (cmd, _) -> cmd.any { b64 in it } })
        assertTrue(commands.ran.any { it.second!!.contains("'CurrentUser'") })

        assertEquals(QuickUnlock.Result.OK, quick.authenticate("Unlock a SaveKey database"))
        assertTrue(commands.ran.last().second!!.contains("RequestVerificationAsync('Unlock a SaveKey database')"))
        assertEquals(QuickUnlock.Result.CANCELLED, quick.authenticate("Cancel me"))
        // Quotes can't end the script's string.
        quick.authenticate("it's")
        assertTrue(commands.ran.last().second!!.contains("RequestVerificationAsync('it''s')"))

        quick.delete("C:\\Users\\ada\\Home.kdbx")
        assertFalse(file.exists())
        assertNull(quick.load("C:\\Users\\ada\\Home.kdbx"))
    }

    @Test
    fun windowsWithoutHelloOrPowerShellHasNoQuickUnlock() {
        assertEquals(QuickUnlock.Availability.Unsupported, WindowsQuickUnlock(FakeCommands { _, _ -> out("DeviceNotPresent") }, tmp.root).availability())
        assertEquals(QuickUnlock.Availability.Unsupported, WindowsQuickUnlock(FakeCommands { _, _ -> null }, tmp.root).availability())
        assertEquals(QuickUnlock.Result.FAILED, WindowsQuickUnlock(FakeCommands { _, _ -> out("NotConfiguredForUser") }, tmp.root).authenticate("x"))
        assertFalse(WindowsQuickUnlock(FakeCommands { _, _ -> 1 to ByteArray(0) }, tmp.newFolder("none")).store("C:\\a.kdbx", raw))
    }

    // macOS, with a pretend osascript and security.

    @Test
    fun macAsksTouchIdAndKeepsTheKeyInTheKeychain() {
        var kept: String? = null
        val commands = FakeCommands { cmd, input ->
            when {
                cmd[0] == "osascript" && "canEvaluatePolicyError" in cmd[4] -> out("yes")
                cmd[0] == "osascript" && "evaluatePolicyLocalizedReasonReply" in cmd[4] -> out(if ("cancel me" in cmd[4]) "cancel" else "ok")
                cmd == listOf("security", "-i") -> { kept = Regex("-w (\\S+)").find(input!!)!!.groupValues[1]; out("") }
                cmd.take(2) == listOf("security", "find-generic-password") -> kept?.let { out(it) } ?: (44 to ByteArray(0))
                cmd.take(2) == listOf("security", "delete-generic-password") -> { kept = null; out("") }
                else -> null
            }
        }
        val quick = MacQuickUnlock(commands)
        assertEquals(QuickUnlock.Availability.Ready, quick.availability())
        assertTrue(quick.store("/Users/ada/Home.kdbx", raw))
        val (_, line) = commands.ran.first { it.first == listOf("security", "-i") }
        assertTrue(line!!.startsWith("add-generic-password -U -s \"io.github.soloincode.SaveKey quick unlock\" -a "))
        assertTrue(line.contains("-l \"SaveKey: Home.kdbx\" -w $b64\n"))
        // Never on a command line.
        assertTrue(commands.ran.none { (cmd, _) -> cmd.any { b64 in it } })
        assertArrayEquals(raw, quick.load("/Users/ada/Home.kdbx"))

        assertEquals(QuickUnlock.Result.OK, quick.authenticate("Unlock a SaveKey database"))
        // "osascript is trying to unlock a SaveKey database."
        assertTrue(commands.ran.last().first[4].contains("\"unlock a SaveKey database\""))
        assertEquals(QuickUnlock.Result.CANCELLED, quick.authenticate("Cancel me"))
        assertTrue(quick.authenticate("say \"hi\"\\").let { commands.ran.last().first[4].contains("\"say \\\"hi\\\"\\\\\"") })

        quick.delete("/Users/ada/Home.kdbx")
        assertNull(quick.load("/Users/ada/Home.kdbx"))
    }

    @Test
    fun macWithoutTouchIdOrPasswordHasNoQuickUnlock() {
        assertEquals(QuickUnlock.Availability.Unsupported, MacQuickUnlock(FakeCommands { _, _ -> out("no") }).availability())
        assertEquals(QuickUnlock.Availability.Unsupported, MacQuickUnlock(FakeCommands { _, _ -> null }).availability())
        // The keychain refused: store says so.
        assertFalse(MacQuickUnlock(FakeCommands { cmd, _ -> if (cmd[1] == "-i") out("") else 44 to ByteArray(0) }).store("/a.kdbx", raw))
    }

    // The real systems, on CI's Windows and macOS machines.

    @Test
    fun realDpapiOnWindows() {
        assumeTrue(os.startsWith("windows"))
        val quick = WindowsQuickUnlock(dir = tmp.newFolder("dpapi"))
        // Whatever this machine has, asking doesn't hang or fail.
        assertNotNull(quick.availability())
        val path = File(tmp.root, "Home.kdbx").absolutePath
        assertTrue(quick.store(path, raw))
        assertArrayEquals(raw, quick.load(path))
        quick.delete(path)
        assertNull(quick.load(path))
    }

    @Test
    fun realKeychainOnMac() {
        assumeTrue(os.startsWith("mac"))
        val keychain = File(tmp.root, "test.keychain-db").absolutePath
        fun security(vararg args: String) = ProcessBuilder(listOf("security") + args).redirectErrorStream(true).start().also {
            assertTrue(it.waitFor(30, TimeUnit.SECONDS))
        }
        assertEquals(0, security("create-keychain", "-p", "test", keychain).exitValue())
        try {
            security("unlock-keychain", "-p", "test", keychain)
            val quick = MacQuickUnlock(keychain = keychain)
            assertNotNull(quick.availability())
            val path = File(tmp.root, "Home.kdbx").absolutePath
            assertTrue(quick.store(path, raw))
            assertArrayEquals(raw, quick.load(path))
            // Storing again replaces the key.
            val other = ByteArray(32) { 9 }
            assertTrue(quick.store(path, other))
            assertArrayEquals(other, quick.load(path))
            quick.delete(path)
            assertNull(quick.load(path))
        } finally {
            security("delete-keychain", keychain)
        }
    }
}
