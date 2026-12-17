// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey
import io.github.soloincode.savekey.desktop.data.AutoTyper
import io.github.soloincode.savekey.desktop.data.MacAutoTyper
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import io.github.soloincode.savekey.desktop.data.WindowsAutoTyper
import io.github.soloincode.savekey.desktop.data.WindowsQuickUnlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/** Auto-type on Windows (SendInput) and macOS (System Events): the scripts, and where possible the real thing. */
class AutoTypeWindowsMacTest {
    @get:Rule val tmp = TemporaryFolder()
    private val os = System.getProperty("os.name").lowercase()

    private val actions = listOf(
        Action.Text("aé\"\\\n"),
        Action.Key(SpecialKey.TAB),
        Action.Chord('a', setOf(Modifier.CTRL)),
        Action.Key(SpecialKey.LEFT, setOf(Modifier.SHIFT)),
        Action.Key(SpecialKey.F5),
        Action.Delay(250),
    )

    private class Recorder(val answer: Pair<Int, ByteArray>?) : QuickUnlock.Commands {
        val ran = mutableListOf<Pair<List<String>, String?>>()
        override fun run(command: List<String>, input: ByteArray?, interactive: Boolean): Pair<Int, ByteArray>? {
            ran += command to input?.toString(Charsets.UTF_8)
            return answer
        }
    }

    @Test
    fun windowsTypesCharactersAsUnicodeAndKeysAsVirtualKeys() {
        val script = WindowsAutoTyper(Recorder(null), keyDelay = 5).script(actions)
        assertEquals(1, script.trimEnd().lines().size)
        assertTrue(script.startsWith("Add-Type -TypeDefinition 'using System;"))
        for (part in listOf(
            "[SaveKeyInput]::Unit(97)", "[SaveKeyInput]::Unit(233)", "[SaveKeyInput]::Unit(34)", "[SaveKeyInput]::Unit(92)",
            "[SaveKeyInput]::Key(13, \$false, \$false)", // the line break: Enter
            "[SaveKeyInput]::Key(9, \$false, \$false)", "[SaveKeyInput]::Key(9, \$true, \$false)",
            "[SaveKeyInput]::Key(17, \$false, \$false)", "[SaveKeyInput]::Vk(97)", "[SaveKeyInput]::Key(17, \$true, \$false)",
            "[SaveKeyInput]::Key(16, \$false, \$false)", "[SaveKeyInput]::Key(37, \$false, \$true)", // Left is an extended key
            "[SaveKeyInput]::Key(116, \$false, \$false)", // F5
            "[System.Threading.Thread]::Sleep(250)", "[System.Threading.Thread]::Sleep(5)",
        )) assertTrue(part, part in script)
        // Shift goes up after Left.
        assertTrue(script.indexOf("Key(16, \$true") > script.indexOf("Key(37, \$true"))
    }

    @Test
    fun windowsSendsTheScriptOnStandardInput() {
        val ok = Recorder(0 to "ok\r\n".toByteArray())
        val typer = WindowsAutoTyper(ok, powershell = tmp.newFile("powershell.exe"))
        assertTrue(typer.isAvailable())
        assertEquals(AutoTyper.Result.OK, typer.prepare())
        assertEquals(AutoTyper.Result.OK, typer.type(listOf(Action.Text("secret"))))
        assertEquals(WindowsQuickUnlock.POWERSHELL, ok.ran.single().first)
        assertTrue(ok.ran.single().second!!.contains("Unit(115)"))
        assertEquals(AutoTyper.Result.UNAVAILABLE, WindowsAutoTyper(Recorder(0 to "failed".toByteArray()), powershell = tmp.root).type(emptyList()))
        assertFalse(WindowsAutoTyper(Recorder(null), powershell = File(tmp.root, "none.exe")).isAvailable())
    }

    @Test
    fun macTypesThroughSystemEvents() {
        val script = MacAutoTyper(Recorder(null), keyDelay = "0.01").script(actions)
        for (part in listOf(
            "tell application \"System Events\"",
            "keystroke \"a\"", "keystroke \"é\"", "keystroke \"\\\"\"", "keystroke \"\\\\\"",
            "key code 36", "key code 48", "keystroke \"a\" using {control down}",
            "key code 123 using {shift down}", "key code 96", "delay 0.25", "delay 0.01",
            "on error number n\nreturn \"error \" & n",
        )) assertTrue(part, part in script)
    }

    @Test
    fun macAnswers() {
        val mac = Recorder(0 to "ok\n".toByteArray())
        assertEquals(AutoTyper.Result.OK, MacAutoTyper(mac).type(listOf(Action.Text("secret"))))
        assertEquals(listOf("osascript", "-"), mac.ran.single().first)
        assertTrue(mac.ran.single().second!!.contains("keystroke \"s\""))
        assertEquals(AutoTyper.Result.NOT_ALLOWED, MacAutoTyper(Recorder(0 to "error 1002".toByteArray())).type(emptyList()))
        assertEquals(AutoTyper.Result.NOT_ALLOWED, MacAutoTyper(Recorder(0 to "error -1743".toByteArray())).type(emptyList()))
        assertEquals(AutoTyper.Result.UNAVAILABLE, MacAutoTyper(Recorder(null)).type(emptyList()))
        // Both permissions: pressing keys (Accessibility) and telling System Events to (Automation).
        val asked = Recorder(0 to "keys events\n".toByteArray())
        assertEquals(AutoTyper.Result.OK, MacAutoTyper(asked).prepare())
        assertTrue(asked.ran.single().first[4].contains("AXIsProcessTrustedWithOptions"))
        assertTrue(asked.ran.single().first[4].contains("Application('System Events').name()"))
        // Without Accessibility, SaveKey also asks macOS itself; not when it has it.
        var selfAsks = 0
        assertEquals(AutoTyper.Result.NOT_ALLOWED, MacAutoTyper(Recorder(0 to "no-keys events\n".toByteArray()), askAsSaveKey = { selfAsks++ }).prepare())
        assertEquals(1, selfAsks)
        assertEquals(AutoTyper.Result.NOT_ALLOWED, MacAutoTyper(Recorder(0 to "keys no-events\n".toByteArray()), askAsSaveKey = { selfAsks++ }).prepare())
        assertEquals(AutoTyper.Result.OK, MacAutoTyper(Recorder(0 to "keys events\n".toByteArray()), askAsSaveKey = { selfAsks++ }).prepare())
        assertEquals(1, selfAsks)
    }

    // The real systems, on CI.

    @Test
    fun realPowerShellCompilesTheHelper() {
        assumeTrue(os.startsWith("windows"))
        // No keys: only that PowerShell runs, compiles the C# helper and answers.
        assertEquals(AutoTyper.Result.OK, WindowsAutoTyper().type(listOf(Action.Delay(1))))
    }

    @Test
    fun realAppleScriptCompiles() {
        assumeTrue(os.startsWith("mac"))
        val source = File(tmp.root, "type.applescript").apply { writeText(MacAutoTyper().script(actions)) }
        val p = ProcessBuilder("osacompile", "-o", File(tmp.root, "type.scpt").path, source.path).redirectErrorStream(true).start()
        val output = p.inputStream.bufferedReader().readText()
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        assertEquals(output, 0, p.exitValue())
    }
}
