// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.browser

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The relay the browser starts, and SaveKey's end of the socket, as the browser uses them. */
class BrowserChannelTest {
    // Unix socket paths are short (108 bytes), so not in a test folder deep in build/.
    private val dir: Path = Files.createTempDirectory("sk")
    private val socket = dir.resolve("browser.sock")

    @After
    fun clean() {
        dir.toFile().deleteRecursively()
    }

    private fun frame(text: String) = ByteArrayOutputStream().also { BrowserChannel.writeFrame(it, text.toByteArray()) }.toByteArray()

    @Test
    fun framesAreLittleEndianLengthThenBody() {
        val bytes = frame("{}")
        assertArrayEquals(byteArrayOf(2, 0, 0, 0, '{'.code.toByte(), '}'.code.toByte()), bytes)
        val input = ByteArrayInputStream(bytes + frame("[1]"))
        assertEquals("{}", String(BrowserChannel.readFrame(input)!!))
        assertEquals("[1]", String(BrowserChannel.readFrame(input)!!))
        assertEquals(null, BrowserChannel.readFrame(input))
    }

    @Test
    fun relaysBothWaysAndSaysWhoStartedIt() {
        val origins = mutableListOf<String>()
        val server = BrowserChannel.Server(socket) { client, body ->
            synchronized(origins) { origins += client.origin }
            "reply to ${String(body)}".toByteArray()
        }
        assertTrue(server.start())
        // A second SaveKey can't take over the browsers.
        assertFalse(BrowserChannel.Server(socket) { _, _ -> null }.start())

        val toRelay = PipedOutputStream()
        val browserSide = PipedInputStream(toRelay)
        val fromRelay = PipedInputStream(1 shl 16)
        val relayOut = PipedOutputStream(fromRelay)
        var code = -1
        val relay = thread {
            code = BrowserChannel.relay(listOf("/home/u/.mozilla/x.json", "keepassxc-browser@keepassxc.org"), browserSide, relayOut, socket)
        }
        BrowserChannel.writeFrame(toRelay, "one".toByteArray())
        assertEquals("reply to one", String(BrowserChannel.readFrame(fromRelay)!!))
        BrowserChannel.writeFrame(toRelay, "two".toByteArray())
        assertEquals("reply to two", String(BrowserChannel.readFrame(fromRelay)!!))
        assertEquals(listOf("keepassxc-browser@keepassxc.org", "keepassxc-browser@keepassxc.org"), synchronized(origins) { origins.toList() })

        // SaveKey tells every browser when the database locks.
        server.broadcast("""{"action":"database-locked"}""".toByteArray())
        assertEquals("""{"action":"database-locked"}""", String(BrowserChannel.readFrame(fromRelay)!!))

        // The browser closes the port: the relay ends.
        toRelay.close()
        relay.join(TimeUnit.SECONDS.toMillis(5))
        assertFalse(relay.isAlive)
        assertEquals(0, code)

        server.stop()
        assertFalse(Files.exists(socket))
    }

    @Test
    fun theRelayEndsWhenSaveKeyCloses() {
        val server = BrowserChannel.Server(socket) { _, _ -> null }
        assertTrue(server.start())
        val toRelay = PipedOutputStream()
        val browserSide = PipedInputStream(toRelay)
        var closed = false
        val relay = thread {
            BrowserChannel.relay(listOf("chrome-extension://oboonakemofpalcgghocfoadofidjkkk/"), browserSide, ByteArrayOutputStream(), socket,
                onAppClosed = { closed = true; toRelay.close() })
        }
        Thread.sleep(300)
        server.stop()
        relay.join(TimeUnit.SECONDS.toMillis(5))
        assertTrue(closed)
        assertFalse(relay.isAlive)
    }

    @Test
    fun withoutSaveKeyTheRelayStopsAtOnce() {
        assertEquals(1, BrowserChannel.relay(emptyList(), ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), socket))
    }

    @Test
    fun aSocketLeftByACrashIsReplaced() {
        Files.createDirectories(dir)
        Files.writeString(socket, "")
        val server = BrowserChannel.Server(socket) { _, _ -> "ok".toByteArray() }
        assertTrue(server.start())
        server.stop()
    }
}
