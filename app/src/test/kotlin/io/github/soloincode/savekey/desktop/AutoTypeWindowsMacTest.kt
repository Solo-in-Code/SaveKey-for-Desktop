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
import java.util.Base64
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

    private class Recorder(var answer: Pair<Int, ByteArray>?) : QuickUnlock.Commands {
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
    fun macTypesThroughSaveKeysHelper() {
        val script = MacAutoTyper(Recorder(null), helper = null).script(actions)
        val b64 = { t: String -> Base64.getEncoder().encodeToString(t.toByteArray()) }
        assertEquals(
            listOf(
                "text ${b64("aé\"\\\n")}", // characters as Unicode; the helper turns the line break into Return
                "key 48", // Tab
                "key 0 c", // Ctrl+A, by the A key's position
                "key 123 s", // Shift+Left
                "key 96", // F5
                "delay 250",
            ),
            script.trimEnd().lines(),
        )
        // A character with no known key: sent as itself, with the modifiers.
        assertEquals("char ${b64("é")} c\n", MacAutoTyper(Recorder(null), helper = null).script(listOf(Action.Chord('é', setOf(Modifier.CTRL)))))
    }

    @Test
    fun macRunsTheHelperWithTheScriptOnStandardInput() {
        val helper = tmp.newFile("savekey-type").apply { setExecutable(true) }
        val ok = Recorder(0 to "ok\n".toByteArray())
        val typer = MacAutoTyper(ok, helper, saveKey = 42)
        assertTrue(typer.isAvailable())
        assertTrue(typer.hidesSaveKey)
        assertEquals(AutoTyper.Result.OK, typer.prepare())
        assertEquals(AutoTyper.Result.OK, typer.type(listOf(Action.Text("secret"))))
        // First the permission check (nothing to type), then the typing: SaveKey (process 42) steps
        // aside first. Only the helper's path on its command line; what is typed goes on standard input.
        assertEquals(2, ok.ran.size)
        assertEquals(listOf(helper.path) to "", ok.ran.first())
        assertEquals(listOf(helper.path), ok.ran.last().first)
        assertEquals("away 42\ntext ${Base64.getEncoder().encodeToString("secret".toByteArray())}\n", ok.ran.last().second)
        assertEquals(AutoTyper.Result.UNAVAILABLE, MacAutoTyper(Recorder(1 to ByteArray(0)), helper).type(emptyList()))
        // Without the Mac's permission: nothing typed, and SaveKey says so before it steps aside.
        val refused = Recorder(3 to "noaccess\n".toByteArray())
        val refusing = MacAutoTyper(refused, helper)
        assertEquals(AutoTyper.Result.NOT_ALLOWED, refusing.prepare())
        assertEquals("", refused.ran.single().second)
        assertEquals(null, refusing.refusedApp)
        // macOS 27.3: allowed for chosen apps, not this one; the helper names it.
        val notThisApp = MacAutoTyper(Recorder(3 to "noaccess Safari Technology Preview\n".toByteArray()), helper)
        assertEquals(AutoTyper.Result.NOT_ALLOWED, notThisApp.type(listOf(Action.Text("secret"))))
        assertEquals("Safari Technology Preview", notThisApp.refusedApp)
        // The app being filled into left the front: the helper stopped.
        assertEquals(AutoTyper.Result.STOPPED, MacAutoTyper(Recorder(3 to "stopped\n".toByteArray()), helper).type(listOf(Action.Text("secret"))))
        // A later success forgets the refused app.
        val again = Recorder(3 to "noaccess Mail\n".toByteArray())
        val later = MacAutoTyper(again, helper)
        later.type(emptyList())
        assertEquals("Mail", later.refusedApp)
        again.answer = 0 to "ok\n".toByteArray()
        assertEquals(AutoTyper.Result.OK, later.type(emptyList()))
        assertEquals(null, later.refusedApp)
        // The packaged app's copy may not be marked runnable: SaveKey runs a copy of its own.
        // (Windows has no such mark: every file there counts as runnable.)
        if (!os.startsWith("windows")) {
            val packaged = tmp.newFile("packaged-savekey-type").apply { writeText("helper"); setExecutable(false) }
            val cache = File(tmp.root, "cache")
            val copied = Recorder(0 to "ok\n".toByteArray())
            assertEquals(AutoTyper.Result.OK, MacAutoTyper(copied, packaged, cache).type(emptyList()))
            val copy = File(cache, "packaged-savekey-type")
            assertEquals(listOf(copy.path), copied.ran.single().first)
            assertTrue(copy.canExecute())
            assertEquals("helper", copy.readText())
        }

        // Without the helper (a development build), no auto-type.
        val none = MacAutoTyper(Recorder(null), File(tmp.root, "missing"))
        assertFalse(none.isAvailable())
        assertEquals(AutoTyper.Result.UNAVAILABLE, none.prepare())
    }

    // The real systems, on CI.

    @Test
    fun realPowerShellCompilesTheHelper() {
        assumeTrue(os.startsWith("windows"))
        // No keys: only that PowerShell runs, compiles the C# helper and answers.
        assertEquals(AutoTyper.Result.OK, WindowsAutoTyper().type(listOf(Action.Delay(1))))
    }

    @Test
    fun realHelperBuildsAndRunsOnMac() {
        assumeTrue(os.startsWith("mac"))
        // Built as the Gradle build builds it, then run with no keys: it reads its commands and answers.
        val helper = File(tmp.root, "savekey-type")
        val source = File(System.getProperty("user.dir")).let { File(it, "tools/macos/savekey-type.swift").takeIf(File::isFile) ?: File(it, "../tools/macos/savekey-type.swift") }
        val build = ProcessBuilder("swiftc", "-O", "-o", helper.path, source.path).redirectErrorStream(true).start()
        val log = build.inputStream.bufferedReader().readText()
        assertTrue(build.waitFor(300, TimeUnit.SECONDS))
        assertEquals(log, 0, build.exitValue())
        // "ok", or "noaccess" on a Mac that hasn't let this test's process control it.
        assertTrue(MacAutoTyper(helper = helper).type(listOf(Action.Delay(1))) != AutoTyper.Result.UNAVAILABLE)
    }
}
