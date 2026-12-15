// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey
import io.github.soloincode.savekey.desktop.data.AutoTyper
import io.github.soloincode.savekey.desktop.data.X11AutoTyper
import io.github.soloincode.savekey.desktop.data.X11Connection
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * X11 auto-type against a real X server (Xvfb, with a real MIT-MAGIC-COOKIE-1), typing into xev,
 * which reports every key it gets. Skipped where Xvfb or xev isn't installed.
 */
class X11AutoTyperTest {
    @get:Rule val tmp = TemporaryFolder()
    private val display = ":77"
    private val processes = mutableListOf<Process>()
    private lateinit var authority: File
    private val pressed: MutableList<Int> = Collections.synchronizedList(mutableListOf())

    private fun exe(name: String) = listOf("/usr/bin/$name", "/bin/$name").map(::File).firstOrNull { it.canExecute() }

    @Before
    fun startX() {
        val xvfb = exe("Xvfb")
        val xev = exe("xev")
        val xauth = exe("xauth")
        assumeTrue("needs Xvfb, xev and xauth", xvfb != null && xev != null && xauth != null)
        authority = File(tmp.root, "Xauthority")
        val cookie = (1..16).joinToString("") { "%02x".format((it * 37) and 0xff) }
        ProcessBuilder(xauth!!.path, "-f", authority.path, "add", display, "MIT-MAGIC-COOKIE-1", cookie).start().waitFor(10, TimeUnit.SECONDS)
        processes += ProcessBuilder(xvfb!!.path, display, "-auth", authority.path, "-nolisten", "tcp", "-screen", "0", "800x600x24")
            .redirectErrorStream(true).redirectOutput(File(tmp.root, "xvfb.log")).start()
        // Ready when it answers, not when its socket appears (a busy computer can take a while).
        val until = System.currentTimeMillis() + 20_000
        var ready = false
        while (!ready && System.currentTimeMillis() < until) {
            ready = X11Connection.connect(display, authority)?.use { true } ?: false
            if (!ready) Thread.sleep(100)
        }
        assumeTrue("Xvfb didn't start", ready)
        // xev fills the screen, so it has the pointer and so the keyboard (no window manager).
        val xevProcess = ProcessBuilder(xev!!.path, "-display", display, "-geometry", "800x600+0+0", "-event", "keyboard")
            .apply { environment()["XAUTHORITY"] = authority.path }.redirectErrorStream(true).start()
        processes += xevProcess
        Thread {
            val keysym = Regex("KeyPress.*?keysym 0x([0-9a-f]+)", RegexOption.DOT_MATCHES_ALL)
            val block = StringBuilder()
            xevProcess.inputStream.bufferedReader().forEachLine { line ->
                if (line.isBlank()) {
                    keysym.find(block)?.let { pressed += it.groupValues[1].toInt(16) }
                    block.clear()
                } else {
                    block.append(line).append('\n')
                }
            }
        }.apply { isDaemon = true }.start()
        Thread.sleep(1500) // xev's window is up
    }

    @After
    fun stopX() {
        // Gone before the next test starts its own server on the same display.
        processes.reversed().forEach { it.destroy(); it.waitFor(10, TimeUnit.SECONDS) }
    }

    private fun typer() = X11AutoTyper(connect = { X11Connection.connect(display, authority) }, keyDelay = 5, sleep = { Thread.sleep(it) })

    @Test
    fun connectsWithTheCookie() {
        val c = X11Connection.connect(display, authority)
        assertNotNull("connects with the Xauthority cookie", c)
        c!!.use { assertTrue(it.hasXTest()) }
        assertEquals("refused without the cookie", null, X11Connection.connect(display, null))
    }

    @Test
    fun typesWhatTheLayoutHasAndWhatItDoesnt() {
        val typer = typer()
        assertTrue(typer.isAvailable())
        assertEquals(AutoTyper.Result.OK, typer.prepare())
        val before = X11Connection.connect(display, authority)!!.use { it.keyboardMapping() }
        typer.type(listOf(Action.Text("aB@é€"), Action.Key(SpecialKey.TAB), Action.Chord('c', setOf(Modifier.CTRL))))
        typer.close()
        val until = System.currentTimeMillis() + 5000
        while (pressed.size < 9 && System.currentTimeMillis() < until) Thread.sleep(50)
        // Shift (0xffe1) and Ctrl (0xffe3) are pressed by themselves too; é (Latin-1) and € (Unicode
        // keysym 0x10020ac) aren't on the US layout, so each borrows a spare key.
        assertEquals(
            listOf(0x61, 0xffe1, 0x42, 0xffe1, 0x40, 0xe9, 0x010020ac, 0xff09, 0xffe3, 0x63),
            pressed.toList(),
        )
        // The borrowed key is given back.
        val after = X11Connection.connect(display, authority)!!.use { it.keyboardMapping() }
        assertTrue(before.second.contentEquals(after.second))
    }
}
