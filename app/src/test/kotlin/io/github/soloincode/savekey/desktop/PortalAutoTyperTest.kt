// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey
import io.github.soloincode.savekey.desktop.data.AutoTyper
import io.github.soloincode.savekey.desktop.data.DBusConnection
import io.github.soloincode.savekey.desktop.data.DBusConnection.ObjectPath
import io.github.soloincode.savekey.desktop.data.DBusConnection.Variant
import io.github.soloincode.savekey.desktop.data.PortalAutoTyper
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections

/**
 * The D-Bus client against a real dbus-daemon, and the Remote Desktop portal conversation with the
 * test playing the desktop's portal. Skipped where there is no dbus-daemon (Windows, macOS).
 */
class PortalAutoTyperTest {
    @get:Rule val tmp = TemporaryFolder()
    private var daemon: Process? = null
    private lateinit var address: String

    @Before
    fun startBus() {
        val exe = listOf("/usr/bin/dbus-daemon", "/bin/dbus-daemon").map(::File).firstOrNull { it.canExecute() }
        assumeTrue("needs dbus-daemon", exe != null && System.getProperty("os.name").lowercase().startsWith("linux"))
        val config = tmp.newFile("bus.conf").apply {
            writeText(
                """
                <!DOCTYPE busconfig PUBLIC "-//freedesktop//DTD D-Bus Bus Configuration 1.0//EN"
                 "http://www.freedesktop.org/standards/dbus/1.0/busconfig.dtd">
                <busconfig><type>session</type><listen>unix:path=${tmp.root}/bus</listen>
                <auth>EXTERNAL</auth>
                <policy context="default"><allow send_destination="*" eavesdrop="true"/><allow eavesdrop="true"/><allow own="*"/></policy>
                </busconfig>
                """.trimIndent(),
            )
        }
        daemon = ProcessBuilder(exe!!.path, "--config-file=${config.path}", "--nofork", "--print-address=1").start()
        address = daemon!!.inputStream.bufferedReader().readLine()
    }

    @After
    fun stopBus() {
        daemon?.destroy()
    }

    /** The desktop's portal, as the test plays it; [allow] = false says no to "Start". */
    private inner class FakePortal(val allow: Boolean = true) : AutoCloseable {
        val bus = DBusConnection.connect(address)!!
        val keys: MutableList<Pair<Int, Long>> = Collections.synchronizedList(mutableListOf())
        val selectOptions: MutableList<Map<*, *>> = Collections.synchronizedList(mutableListOf())
        var closedSessions = 0
        private val thread = Thread {
            while (true) {
                val m = try { bus.nextCall(200) } catch (_: InterruptedException) { return@Thread } ?: continue
                handle(m)
            }
        }.apply { isDaemon = true }

        init {
            bus.requestName(PortalAutoTyper.PORTAL)
            thread.start()
        }

        private fun respond(m: DBusConnection.Message, options: Map<*, *>, code: Long, results: Map<String, Variant>) {
            val path = "/org/freedesktop/portal/desktop/request/${m.sender!!.removePrefix(":").replace('.', '_')}/" +
                ((options["handle_token"] as Variant).value as String)
            bus.reply(m, "o", listOf(ObjectPath(path)))
            bus.emitSignal(path, "org.freedesktop.portal.Request", "Response", "ua{sv}", listOf(code, results))
        }

        private fun handle(m: DBusConnection.Message) {
            when (m.member) {
                "Get" -> bus.reply(m, "v", listOf(Variant("u", if (m.body[1] == "version") 2L else 7L)))
                "Register" -> bus.reply(m)
                "CreateSession" -> respond(m, m.body[0] as Map<*, *>, 0, mapOf("session_handle" to Variant("s", "/org/freedesktop/portal/desktop/session/1/s")))
                "SelectDevices" -> {
                    val options = m.body[1] as Map<*, *>
                    selectOptions += options
                    respond(m, options, 0, emptyMap())
                }
                "Start" -> respond(m, m.body[2] as Map<*, *>, if (allow) 0 else 1,
                    if (allow) mapOf("devices" to Variant("u", 1L), "restore_token" to Variant("s", "token-1")) else emptyMap())
                "NotifyKeyboardKeysym" -> {
                    keys += (m.body[2] as Int) to (m.body[3] as Long)
                    bus.reply(m)
                }
                "Close" -> { closedSessions++; bus.reply(m) }
                else -> bus.replyError(m, "org.freedesktop.DBus.Error.UnknownMethod", m.member ?: "")
            }
        }

        override fun close() {
            thread.interrupt()
            bus.close()
        }
    }

    private fun typer(token: File = File(tmp.root, "token")) =
        PortalAutoTyper(connect = { DBusConnection.connect(address) }, tokenFile = token, keyDelay = 0, sleep = {})

    @Test
    fun marshallingRoundTrip() {
        val w = DBusConnection.Writer()
        val values = listOf<Any?>(7.toByte(), "héllo", mapOf("a" to Variant("u", 3L), "b" to Variant("s", "x")), listOf(1, -2), ObjectPath("/x/y"), true)
        w.writeAll("ysa{sv}(ii)ob", values)
        val r = DBusConnection.Reader(ByteBuffer.wrap(w.bytes()).order(ByteOrder.LITTLE_ENDIAN))
        assertEquals(values, r.readAll("ysa{sv}(ii)ob"))
        assertEquals(listOf("s", "a{sv}", "(ii)", "a(yv)", "v"), DBusConnection.splitTypes("sa{sv}(ii)a(yv)v"))
    }

    @Test
    fun talksToARealBus() {
        val c = DBusConnection.connect(address)
        assertNotNull(c)
        c!!.use {
            assertTrue(it.uniqueName.startsWith(":"))
            val names = it.call("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "ListNames").body.first() as List<*>
            assertTrue(it.uniqueName in names)
        }
    }

    @Test
    fun asksOnceThenTypesKeysyms() {
        FakePortal().use { portal ->
            val typer = typer()
            assertTrue(typer.isAvailable())
            assertEquals(AutoTyper.Result.OK, typer.prepare())
            assertEquals("token-1", File(tmp.root, "token").readText())
            assertEquals(2L, (portal.selectOptions.single()["persist_mode"] as Variant).value)

            typer.type(listOf(Action.Text("aB"), Action.Key(SpecialKey.TAB), Action.Chord('c', setOf(Modifier.CTRL))))
            val shiftless = listOf(0x61 to 1L, 0x61 to 0L, 0x42 to 1L, 0x42 to 0L, 0xff09 to 1L, 0xff09 to 0L,
                0xffe3 to 1L, 0x63 to 1L, 0x63 to 0L, 0xffe3 to 0L)
            assertEquals(shiftless, portal.keys.toList())
            typer.close()

            // Next time: the desktop's remembered permission (restore token) goes along.
            assertEquals(AutoTyper.Result.OK, typer().prepare())
            assertEquals("token-1", (portal.selectOptions.last()["restore_token"] as Variant).value)
        }
    }

    @Test
    fun saidNo() {
        FakePortal(allow = false).use {
            assertEquals(AutoTyper.Result.NOT_ALLOWED, typer().prepare())
        }
    }

    @Test
    fun noPortal() {
        val typer = typer()
        assertEquals(false, typer.isAvailable())
        assertEquals(AutoTyper.Result.UNAVAILABLE, typer.prepare())
    }
}
